package com.au12.mlm.core

/** FAT32, as on cards of 4 to 32 GB. [use]: which of the two tables to believe. */
class Fat32(dev: Overlay, start: Long, val use: Int = 0) : Volume(dev, start) {
    private val boot = dev.read(start)
    override val kind = "FAT32"
    override val clusterSectors = boot.u8(13)
    private val fatAt = start + boot.u16(14)
    private val fats = boot.u8(16)
    private val fatLen = boot.u32(36)
    override val heap = fatAt + fats * fatLen
    override val last = minOf(((boot.u32(32) - (heap - start)) / clusterSectors + 1), fatLen * 128 - 1).toInt()
    override val serial = boot.u32(67)
    override val root = Node("", true, boot.u32(44).toInt(), 0, 0, false, null, 0, 0)
    private val infoAt = boot.u16(48)
    override val table: IntArray

    init {
        val raw = ByteArray(((last + 1) * 4 + SECTOR - 1) / SECTOR * SECTOR)
        val total = raw.size / SECTOR
        var s = 0
        while (s < total) {
            val k = minOf(256, total - s)
            try { dev.read(fatAt + use * fatLen + s, k, raw, s * SECTOR) } catch (e: CardError) {
                for (i in 0 until k) try { dev.read(fatAt + use * fatLen + s + i, 1, raw, (s + i) * SECTOR) } catch (e: CardError) {
                    // the other table has it too
                    if ((0 until fats).none { f -> f != use && try { dev.read(fatAt + f * fatLen + s + i, 1, raw, (s + i) * SECTOR); true } catch (e: CardError) { false } }) unread += fatAt + s + i
                }
            }
            s += k
        }
        table = IntArray(last + 1) { val v = raw.u32(it * 4) and 0x0FFFFFFF; if (v >= 0x0FFFFFF8) END else if (v == 0x0FFFFFF7L) BAD else if (v > last || v == 1L) TORN else v.toInt() }
    }

    /** In how many sectors do the two tables differ? */
    fun tablesDiffer(): Int {
        if (fats < 2) return 0
        var n = 0; var s = 0L
        while (s < fatLen) {
            val k = minOf(256L, fatLen - s).toInt()
            val a = try { dev.read(fatAt + s, k) } catch (e: CardError) { s += k; n++; continue }
            val b = try { dev.read(fatAt + fatLen + s, k) } catch (e: CardError) { s += k; n++; continue }
            if (!a.contentEquals(b)) for (i in 0 until k) if (!(i * SECTOR until (i + 1) * SECTOR).all { a[it] == b[it] }) n++
            s += k
        }
        return n
    }

    /** Makes both tables what this one is. */
    fun levelTables() {
        for (f in 0 until fats) if (f != use) {
            var s = 0L
            while (s < fatLen) {
                val a = try { dev.read(fatAt + use * fatLen + s) } catch (e: CardError) { s++; continue }
                val b = try { dev.read(fatAt + f * fatLen + s) } catch (e: CardError) { null }
                if (b == null || !a.contentEquals(b)) dev.write(fatAt + f * fatLen + s, 1, a)
                s++
            }
        }
    }

    override fun link(c: Int, to: Int) {
        table[c] = to
        for (f in 0 until fats) {
            val s = fatAt + f * fatLen + c / 128
            val b = dev.read(s)
            val o = c % 128 * 4
            val v = when (to) { END, TORN -> 0x0FFFFFFFL; BAD -> 0x0FFFFFF7L; else -> to.toLong() }
            b.p32(o, (b.u32(o) and 0xF0000000L) or v)
            dev.write(s, 1, b)
        }
    }

    override fun used(c: Int) = table[c] != 0
    override fun mark(c: Int, used: Boolean) { if (!used) link(c, 0) else if (table[c] == 0) link(c, END) }

    // ---- folders

    override fun list(dir: Node): Listing {
        val b = bytes(dir)
        val n = b.size / 32
        val nodes = ArrayList<Node>(); val troubles = ArrayList<EntryTrouble>()
        var i = 0; var long = -1
        while (i < n) {
            val o = i * 32
            val t = b.u8(o); val attr = b.u8(o + 11)
            if (t == 0) {
                var j = i
                while (j < n && b.u8(j * 32) == 0) j++
                // something real behind the end?
                if (j >= n || j % 16 != 0 || !(0 until 3).all { j + it >= n || sane(b, (j + it) * 32) } || (j until n).none { sane(b, it * 32) && b.u8(it * 32) != 0xE5 && b.u8(it * 32) != 0 }) {
                    // rubbish behind the end, which not everybody stops at
                    val r = (i until n).firstOrNull { !sane(b, it * 32) }
                    if (r != null) troubles += EntryTrouble.Broken(i, r / 16 * 16 + 16 - i, null)
                    break
                }
                troubles += EntryTrouble.Gap(i, j - i)
                i = j; long = -1
                continue
            }
            if (t == 0xE5) { long = -1; i++; continue }
            if (attr == 0x0F) { if (t and 0x40 != 0 || long < 0) long = i; i++; continue }
            if (attr and 0x08 != 0 && attr and 0xD0 == 0 && dir.parent == null && b.u16(o + 26) == 0 && b.u32(o + 28) == 0L) { long = -1; i++; continue } // the card's name
            val short = b.copyOfRange(o, o + 11)
            if (short.text(0, 11).trimEnd(' ') in listOf(".", "..")) { long = -1; i++; continue }
            val sound = sane(b, o)
            val from = if (long >= 0) longName(b, long, i) else null
            val name = from ?: shortName(short, b.u8(o + 12))
            val at = if (from != null) long else i
            val first = b.u16(o + 20) shl 16 or b.u16(o + 26)
            val folder = attr and 0x10 != 0
            val size = if (folder) 0 else b.u32(o + 28)
            val node = Node(name, folder, if (first > last || first < 0) -1 else first, size, size, false, dir, at, i - at + 1, attr,
                (b.u16(o + 24).toLong() shl 16) or b.u16(o + 22).toLong())
            if (!sound || size > bytes || (folder && !valid(node.first)) || (!folder && size > 0 && !valid(node.first))) troubles += EntryTrouble.Broken(at, i - at + 1, node)
            else nodes += node
            long = -1; i++
        }
        return Listing(nodes, troubles)
    }

    /** Could this be an entry at all? */
    private fun sane(b: ByteArray, o: Int): Boolean {
        val t = b.u8(o); val attr = b.u8(o + 11)
        if (t == 0 || t == 0xE5) return true
        if (attr == 0x0F) return b.u8(o + 12) == 0 && b.u16(o + 26) == 0 && (t and 0x3f) in 1..20
        if (attr and 0xC8 != 0) return false
        if (b.text(o, 11).trimEnd(' ') in listOf(".", "..")) return true
        for (i in 0 until 11) { val c = b.u8(o + i); if (c < 0x20 && !(i == 0 && c == 5) || c.toChar() in "\"*+,./:;<=>?[\\]|") return false }
        return t != 0x20
    }

    private fun shortName(s: ByteArray, case: Int): String {
        var a = s.text(0, 8).trimEnd(' '); var e = s.text(8, 3).trimEnd(' ')
        if (s.u8(0) == 5) a = "\u00e5" + a.substring(1)
        if (case and 8 != 0) a = a.lowercase()
        if (case and 16 != 0) e = e.lowercase()
        return if (e.isEmpty()) a else "$a.$e"
    }

    private fun shortSum(s: ByteArray): Int { var x = 0; for (i in 0 until 11) x = ((x and 1 shl 7) + (x shr 1) + s.u8(i)) and 0xff; return x }

    private fun longName(b: ByteArray, from: Int, at: Int): String? {
        val sum = shortSum(b.copyOfRange(at * 32, at * 32 + 11))
        val n = at - from
        val sb = StringBuilder()
        for (k in 1..n) {
            val o = (at - k) * 32
            if (b.u8(o) and 0x3f != k || b.u8(o + 13) != sum || (b.u8(o) and 0x40 != 0) != (k == n)) return null
            for (p in LONG) { val c = b.u16(o + p); if (c == 0) return sb.toString().ifEmpty { null }; sb.append(c.toChar()) }
        }
        return sb.toString()
    }

    override fun looksLikeFolder(sector: ByteArray): Boolean =
        sector.text(0, 11) == ".          " && sector.text(32, 11) == "..         " && sector.u8(11) and 0x10 != 0 && sector.u8(43) and 0x10 != 0

    private fun room(dir: Node, count: Int): Pair<Int, IntArray> {
        var chain = chain(dir).clusters
        val b = bytes(dir, chain = chain)
        val n = b.size / 32
        var run = 0; var ended = false
        clearBehind(chain, b)
        for (i in 0 until n) {
            if (b.u8(i * 32) == 0) ended = true
            if (ended || b.u8(i * 32) == 0xE5) { if (++run == count) return i - count + 1 to chain } else run = 0
        }
        val c = allocate(1)[0]
        wipe(c)
        link(chain.last(), c)
        chain += c
        return n - run to chain
    }

    private fun shortFor(dir: Node, name: String): ByteArray {
        val dot = name.lastIndexOf('.')
        val base = (if (dot > 0) name.substring(0, dot) else name).uppercase(); val ext = (if (dot > 0) name.substring(dot + 1) else "").uppercase()
        val ok = { c: Char -> c in 'A'..'Z' || c in '0'..'9' || c in "_-~!#$%&'()@^`{}" }
        fun make(a: String, e: String) = ByteArray(11) { 0x20 }.also { it.putText(0, a); it.putText(8, e) }
        if (base.length in 1..8 && ext.length <= 3 && base.all(ok) && ext.all(ok)) return make(base, ext)
        val b = bytes(dir)
        val have = HashSet<String>()
        for (i in 0 until b.size / 32) if (b.u8(i * 32) != 0xE5 && b.u8(i * 32 + 11) != 0x0F) have += b.text(i * 32, 11)
        val a = base.filter(ok).ifEmpty { "FILE" }; val e = ext.filter(ok).take(3)
        for (k in 1..99999) { val s = make(a.take(7 - k.toString().length) + "~$k", e); if (s.text(0, 11) !in have) return s }
        throw CardError("No room for $name")
    }

    private fun entries(dir: Node, name: String, folder: Boolean, first: Int, size: Long): ByteArray {
        val short = shortFor(dir, name)
        val plain = shortName(short, 0) == name
        val longs = if (plain) 0 else (name.length + 12) / 13
        val b = ByteArray((longs + 1) * 32)
        val sum = shortSum(short)
        for (k in 1..longs) {
            val o = (longs - k) * 32
            b.p8(o, k or if (k == longs) 0x40 else 0); b.p8(o + 11, 0x0F); b.p8(o + 13, sum)
            LONG.forEachIndexed { i, p ->
                val x = (k - 1) * 13 + i
                b.p16(o + p, if (x < name.length) name[x].code else if (x == name.length) 0 else 0xFFFF)
            }
        }
        short.copyInto(b, longs * 32)
        stamp(b, longs * 32, folder, first, size)
        return b
    }

    private fun stamp(b: ByteArray, o: Int, folder: Boolean, first: Int, size: Long) {
        val t = dosTime()
        b.p8(o + 11, if (folder) 0x10 else 0x20)
        b.p16(o + 14, (t and 0xffff).toInt()); b.p16(o + 16, (t shr 16).toInt()); b.p16(o + 18, (t shr 16).toInt())
        b.p16(o + 22, (t and 0xffff).toInt()); b.p16(o + 24, (t shr 16).toInt())
        b.p16(o + 20, first shr 16); b.p16(o + 26, first and 0xffff); b.p32(o + 28, if (folder) 0 else size)
    }

    private fun enter(dir: Node, name: String, folder: Boolean, first: Int, size: Long): Node {
        val e = entries(dir, name, folder, first, size)
        val (at, chain) = room(dir, e.size / 32)
        patch(chain, at * 32, e)
        return Node(name, folder, first, if (folder) 0 else size, size, false, dir, at, e.size / 32, if (folder) 0x10 else 0x20)
    }

    override fun put(dir: Node, name: String, content: ByteArray): Node {
        val old = list(dir).nodes.firstOrNull { it.name.equals(name, true) }
        if (old != null && old.dir) throw CardError("$name is a folder")
        val c = allocate(clustersFor(content.size.toLong()))
        store(c, content)
        val first = if (c.isEmpty()) 0 else c[0]
        if (old == null) return enter(dir, name, false, first, content.size.toLong())
        val had = chain(old).clusters
        old.first = first; old.size = content.size.toLong(); old.valid = old.size
        update(old, dosTime())
        for (x in had) mark(x, false)
        return old
    }

    private fun dots(dir: Node, self: Int): ByteArray {
        val b = ByteArray(64)
        b.putText(0, ".          "); b.putText(32, "..         ")
        stamp(b, 0, true, self, 0); stamp(b, 32, true, if (dir.parent == null) 0 else dir.first, 0)
        return b
    }

    override fun mkdir(dir: Node, name: String): Node {
        val c = allocate(1)[0]
        wipe(c)
        patch(intArrayOf(c), 0, dots(dir, c))
        return enter(dir, name, true, c, 0)
    }

    override fun attach(dir: Node, name: String, folder: Boolean, clusters: IntArray, size: Long): Node {
        chainUp(clusters)
        if (folder) { // its "..": where it lives now
            val s = dev.read(lba(clusters[0]))
            val up = if (dir.parent == null) 0 else dir.first
            s.p16(32 + 20, up shr 16); s.p16(32 + 26, up and 0xffff); s.p16(20, clusters[0] shr 16); s.p16(26, clusters[0] and 0xffff)
            dev.write(lba(clusters[0]), 1, s)
        }
        return enter(dir, name, folder, clusters.firstOrNull() ?: 0, size)
    }

    override fun drop(node: Node, free: Boolean) {
        val c = if (free) chain(node).clusters else IntArray(0)
        blank(node.parent!!, node.slot, node.slots)
        for (x in c) mark(x, false)
    }

    override fun blank(dir: Node, at: Int, count: Int) {
        val chain = chain(dir).clusters
        for (i in 0 until count) patch(chain, (at + i) * 32, byteArrayOf(0xE5.toByte()))
    }

    override fun fillGap(dir: Node, at: Int, count: Int) = blank(dir, at, count)

    override fun update(node: Node) = update(node, null)

    override fun turn(node: Node, dir: Boolean) {
        val chain = chain(node.parent!!).clusters
        val o = (node.slot + node.slots - 1) * 32
        val b = bytes(node.parent, o.toLong(), 32, chain)
        b.p8(11, if (dir) b.u8(11) or 0x10 else b.u8(11) and 0xEF)
        patch(chain, o, b)
    }

    private fun update(node: Node, time: Long?) {
        val chain = chain(node.parent!!).clusters
        val o = (node.slot + node.slots - 1) * 32
        val b = bytes(node.parent, o.toLong(), 32, chain)
        b.p16(20, node.first shr 16); b.p16(26, node.first and 0xffff); if (!node.dir) b.p32(28, node.size)
        if (time != null) { b.p16(22, (time and 0xffff).toInt()); b.p16(24, (time shr 16).toInt()) }
        patch(chain, o, b)
    }

    override fun mendSum(dir: Node, t: EntryTrouble.Sum) {}

    // ---- on the side

    override var tidy: Boolean
        get() { val e = dev.read(fatAt + use * fatLen).u32(4); return e and 0x0C000000L == 0x0C000000L && dev.read(start).u8(65) and 3 == 0 }
        set(v) {
            for (f in 0 until fats) {
                val b = dev.read(fatAt + f * fatLen)
                b.p32(4, if (v) b.u32(4) or 0x0C000000L else b.u32(4) and 0x08000000L.inv())
                dev.write(fatAt + f * fatLen, 1, b)
            }
            val b = dev.read(start); b.p8(65, if (v) b.u8(65) and 3.inv() else b.u8(65) or 1); dev.write(start, 1, b)
        }

    fun infoGood(): Boolean {
        val b = dev.read(start + infoAt)
        return infoAt == 0 || infoAt == 0xffff || b.u32(0) == 0x41615252L && b.u32(484) == 0x61417272L && b.u32(508) == 0xAA550000L
    }

    override fun finish() {
        if (!tidy) tidy = true
        if (infoAt in 1 until boot.u16(14)) {
            val free = freeClusters()
            val b = if (infoGood()) dev.read(start + infoAt) else ByteArray(SECTOR)
            b.p32(0, 0x41615252); b.p32(484, 0x61417272); b.p32(508, 0xAA550000L)
            b.p32(488, free.toLong())
            if (b.u32(492) !in 2L..last) b.p32(492, 0xffffffffL)
            dev.write(start + infoAt, 1, b)
        }
    }

    companion object {
        private val LONG = intArrayOf(1, 3, 5, 7, 9, 14, 16, 18, 20, 22, 24, 28, 30)

        fun faults(b: ByteArray, sectorsLeft: Long): String? {
            if (b.u16(510) != 0xAA55) return "no end mark"
            if (b.u16(11) != SECTOR) return "sector size"
            val spc = b.u8(13)
            if (spc == 0 || spc and (spc - 1) != 0) return "cluster size"
            if (b.u16(17) != 0 || b.u16(22) != 0 || b.u32(36) == 0L) return "not FAT32"
            if (b.u8(16) !in 1..2 || b.u16(14) == 0) return "layout"
            val heap = b.u16(14) + b.u8(16) * b.u32(36)
            if (b.u32(32) <= heap || b.u32(32) > sectorsLeft) return "size"
            val n = (b.u32(32) - heap) / spc
            if (n < 4000 || n + 2 > b.u32(36) * 128 + 128) return "clusters"
            if (b.u32(44) !in 2..n + 1) return "root"
            return null
        }
    }
}
