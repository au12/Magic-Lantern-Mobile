package com.au12.mlm.core

/** exFAT, as on every card of more than 32 GB. */
class ExFat(dev: Overlay, start: Long) : Volume(dev, start) {
    private val boot = dev.read(start)
    override val kind = "exFAT"
    override val clusterSectors = 1 shl boot.u8(109)
    private val fatAt = start + boot.u32(80)
    override val heap = start + boot.u32(88)
    override val last = boot.u32(92).toInt() + 1
    override val serial = boot.u32(100)
    override val table: IntArray
    override var root = Node("", true, boot.u32(96).toInt(), 0, 0, false, null, 0, 0)

    /** Where the map of used clusters is, and the table of capital letters. 0: not found. */
    var mapFirst = 0; private set
    var mapSize = 0L; private set
    var capsFirst = 0; private set
    var capsSize = 0L; private set
    private var capsSum = 0L
    private var map = ByteArray(0)
    private var mapClusters = IntArray(0)
    val mapGood get() = map.isNotEmpty()
    /** Was the map there, where its entry said? */
    var mapFound = false; private set

    init {
        val n = last + 1
        val raw = ByteArray(((n * 4L + SECTOR - 1) / SECTOR * SECTOR).toInt())
        var s = 0; val total = raw.size / SECTOR
        while (s < total) { val k = minOf(256, total - s); tableRead(fatAt + s, k, raw, s * SECTOR); s += k }
        table = IntArray(n) { val v = raw.u32(it * 4); if (v >= 0xFFFFFFF8L) END else if (v == 0xFFFFFFF7L) BAD else if (v > last || v == 1L) TORN else v.toInt() }
        var c = root.first; var k = 0
        while (valid(c) && k < 4096) { k++; c = table[c] }
        findSystem()
    }

    private fun findSystem() {
        val b = try { soft = true; bytes(root) } finally { soft = false }
        for (i in 0 until b.size / 32) when (b.u8(i * 32)) {
            0x81 -> if (b.u8(i * 32 + 1) and 1 == 0 && !(mapFirst != 0 && loadMap())) { mapFirst = b.u32(i * 32 + 20).toInt(); mapSize = b.u64(i * 32 + 24) }
            0x82 -> { capsSum = b.u32(i * 32 + 4); capsFirst = b.u32(i * 32 + 20).toInt(); capsSize = b.u64(i * 32 + 24) }
        }
        if (loadMap()) { mapFound = true; return }
        // Its entry is gone. Cameras put it at the very beginning
        mapFirst = 2; mapSize = (last - 1 + 7) / 8L
        val k = clustersFor(mapSize)
        if (loadMap() && (0 until k).all { map.u8(it shr 3) shr (it and 7) and 1 == 1 } && used(root.first)) mapGuessed = true
        else { map = ByteArray(0); mapClusters = IntArray(0); mapFirst = 0 }
    }
    var mapGuessed = false; private set
    fun enterMap() {
        chainUp(mapClusters)
        systemEntry(0x81, ByteArray(32).also { it.p8(0, 0x81); it.p32(20, mapFirst.toLong()); it.p64(24, mapSize) })
        mapGuessed = false
    }

    private fun loadMap(): Boolean {
        val need = (last - 1 + 7) / 8
        if (!valid(mapFirst) || mapSize < need || mapSize > need + clusterBytes) return false
        val c = system(mapFirst, mapSize) ?: return false
        mapClusters = c
        map = ByteArray(c.size * clusterBytes)
        c.forEachIndexed { i, x -> tableRead(lba(x), clusterSectors, map, i * clusterBytes) }
        return true
    }

    /** The clusters of the map or the capitals: chained, or simply in a row when the chain is broken. */
    private fun system(first: Int, size: Long): IntArray? {
        val n = Node("", false, first, size, size, false, root, 0, 0)
        val c = chain(n)
        if (c.whole) return c.clusters
        val k = clustersFor(size)
        return if (first + k - 1 <= last) IntArray(k) { first + it } else null
    }
    fun mapOwn(): IntArray = mapClusters
    fun capsOwn(): IntArray = if (valid(capsFirst) && capsSize in 1..200_000) system(capsFirst, capsSize) ?: IntArray(0) else IntArray(0)
    /** Do the chains of the two in the table say what they should? */
    fun systemChained(): Boolean = listOf(mapFirst to mapSize, capsFirst to capsSize).all { (f, s) ->
        !valid(f) || s !in 1..(1L shl 30) || chain(Node("", false, f, s, s, false, root, 0, 0)).let { it.whole && !it.longer } }

    fun capsGood(): Boolean {
        val c = capsOwn(); if (c.isEmpty()) return false
        val was = soft; soft = false
        val b = try { bytes(Node("", false, capsFirst, capsSize, capsSize, false, root, 0, 0), chain = c) } catch (e: CardError) { unread += e.lba; return false } finally { soft = was }
        return b.size.toLong() == capsSize && sum32(b, 0, b.size, 0) == capsSum
    }

    override fun link(c: Int, to: Int) {
        table[c] = to
        val s = fatAt + c / 128
        val b = dev.read(s)
        b.p32(c % 128 * 4, when (to) { END, TORN -> 0xFFFFFFFFL; BAD -> 0xFFFFFFF7L; else -> to.toLong() })
        dev.write(s, 1, b)
    }

    override fun used(c: Int): Boolean { val i = c - 2; return map.isEmpty() || map[i shr 3].toInt() shr (i and 7) and 1 == 1 }

    override fun mark(c: Int, used: Boolean) {
        if (map.isEmpty()) return // there is no map yet
        val i = c - 2; val o = i shr 3
        val v = if (used) map.u8(o) or (1 shl (i and 7)) else map.u8(o) and (1 shl (i and 7)).inv()
        if (v == map.u8(o)) return
        map.p8(o, v)
        val s = o / SECTOR
        dev.write(lba(mapClusters[s / clusterSectors]) + s % clusterSectors, 1, map, s * SECTOR)
    }

    /** Writes the whole map anew: the numbers in [taken] are used, all others are free. */
    fun setMap(taken: java.util.BitSet) {
        val b = ByteArray(map.size)
        var c = taken.nextSetBit(2)
        while (c in 2..last) { val i = c - 2; b.p8(i shr 3, b.u8(i shr 3) or (1 shl (i and 7))); c = taken.nextSetBit(c + 1) }
        mapClusters.forEachIndexed { i, x ->
            for (s in 0 until clusterSectors) {
                val o = i * clusterBytes + s * SECTOR
                if (!java.util.Arrays.equals(b, o, o + SECTOR, map, o, o + SECTOR)) dev.write(lba(x) + s, 1, b, o)
            }
        }
        map = b
    }

    /** A place for a new map of used clusters, where [fits] says that nothing else can be. After it come [setMap] and [enterMap]. */
    fun newMap(fits: (Int) -> Boolean) {
        val need = (last - 1 + 7) / 8L
        val k = clustersFor(need)
        var at = 0
        // where cameras put it, and where the old one most likely was
        search@ for (c in 2..last - k + 1) { for (i in 0 until k) if (!fits(c + i)) continue@search; at = c; break }
        if (at == 0) throw CardFull()
        mapFirst = at; mapSize = need
        mapClusters = IntArray(k) { at + it }
        map = ByteArray(k * clusterBytes)
        mapClusters.forEachIndexed { i, c -> dev.write(lba(c), clusterSectors, map, i * clusterBytes) }
    }

    /** The standard table of capital letters. */
    fun newCaps() {
        val std = standardCaps
        var c = capsOwn()
        if (c.size != clustersFor(std.size.toLong()) ) c = allocate(clustersFor(std.size.toLong())) else { for (y in c) mark(y, true); chainUp(c) }
        store(c, std)
        capsFirst = c[0]; capsSize = std.size.toLong(); capsSum = sum32(std, 0, std.size, 0)
        systemEntry(0x82, ByteArray(32).also { it.p8(0, 0x82); it.p32(4, capsSum); it.p32(20, capsFirst.toLong()); it.p64(24, capsSize) })
    }

    private fun systemEntry(type: Int, e: ByteArray) {
        val chain = chain(root).clusters
        val b = bytes(root, chain = chain)
        val all = (0 until b.size / 32).filter { b.u8(it * 32) == type }
        for (i in all.drop(1)) patch(chain, i * 32, byteArrayOf((type and 0x7f).toByte())) // there is only one of each
        if (all.isNotEmpty()) { patch(chain, all[0] * 32, e); return }
        val (at, c) = room(root, 1)
        patch(c, at * 32, e)
    }

    // ---- folders

    override fun list(dir: Node): Listing {
        val b = bytes(dir)
        val n = b.size / 32
        val nodes = ArrayList<Node>(); val troubles = ArrayList<EntryTrouble>()
        var i = 0
        while (i < n) {
            val t = b.u8(i * 32)
            if (t == 0) {
                // The end. Unless a piece of the folder was wiped and files follow
                var j = i
                while (j < n && b.u8(j * 32) == 0) j++
                var k = j
                while (k < n && !(b.u8(k * 32) == 0x85 && set(b, k, n, dir) is Entry.Good)) k++
                if (k >= n) break
                troubles += EntryTrouble.Gap(i, k - i)
                i = k
                continue
            }
            if (t and 0x80 == 0) { i++; continue }
            if (t == 0x85) {
                when (val e = set(b, i, n, dir)) {
                    is Entry.Good -> { nodes += e.node; i += e.node.slots }
                    is Entry.Sum -> { nodes += e.node; troubles += EntryTrouble.Sum(i, e.node.slots, e.node); i += e.node.slots }
                    is Entry.Bad -> { troubles += EntryTrouble.Broken(i, e.count, e.node); i += e.count }
                }
                continue
            }
            val fine = dir.parent == null && (t == 0x81 || t == 0x82 || t == 0x83 || t == 0xA0)
            // 0xA0 and above, but for parts of a file: allowed to be ignored
            if (!fine && !(t in 0xA0..0xBF)) {
                var k = i + 1
                while (k < n && b.u8(k * 32) in 0xC0..0xFF) k++
                troubles += EntryTrouble.Broken(i, k - i, if (t == 0xC0) stream(b, i, "", false, dir, i, k - i) else null)
                i = k
            } else i++
        }
        return Listing(nodes, troubles)
    }

    private sealed class Entry {
        class Good(val node: Node) : Entry()
        class Sum(val node: Node) : Entry()
        class Bad(val count: Int, val node: Node?) : Entry()
    }

    private fun stream(b: ByteArray, i: Int, name: String, dir: Boolean, parent: Node, at: Int, count: Int, attr: Int = 0, time: Long = 0): Node =
        Node(name, dir, b.u32(i * 32 + 20).let { if (it > last) -1 else it.toInt() }, b.u64(i * 32 + 24), b.u64(i * 32 + 8),
            b.u8(i * 32 + 1) and 2 != 0, parent, at, count, attr, time)

    private fun set(b: ByteArray, i: Int, n: Int, dir: Node): Entry {
        val second = b.u8(i * 32 + 1)
        // how far the parts of this file go, whatever it says itself
        var k = i + 1
        while (k < n && k < i + 19 && b.u8(k * 32) in 0xC0..0xFF) k++
        val have = k - i - 1
        if (have < 1 || b.u8((i + 1) * 32) != 0xC0) return Entry.Bad(have + 1, null)
        val len = b.u8((i + 1) * 32 + 3)
        val attr = b.u16(i * 32 + 4)
        val sb = StringBuilder()
        // the name says itself how long it is
        for (x in 0 until (have - 1) * 15) { val c = b.u16((i + 2 + x / 15) * 32 + 2 + x % 15 * 2); if (c == 0) break; sb.append(c.toChar()) }
        val name = sb.toString()
        val node = stream(b, i + 1, name, attr and 0x10 != 0, dir, i, have + 1, attr, b.u32(i * 32 + 12))
        val names = (name.length + 14) / 15
        val sound = second == have && name.isNotEmpty() && names == have - 1 && (0 until names).all { b.u8((i + 2 + it) * 32) == 0xC1 } &&
            name.none { it < ' ' || it in "\"*/:<>?\\|" } && node.size >= 0 && node.valid in 0..node.size &&
            node.size <= bytes && (node.size == 0L || valid(node.first))
        if (!sound) return Entry.Bad(have + 1, node)
        return if (len == name.length && sum16(b, i * 32, (second + 1) * 32) == b.u16(i * 32 + 2)) Entry.Good(node) else Entry.Sum(node)
    }

    override fun looksLikeFolder(sector: ByteArray): Boolean {
        // the first entry in use is a file's, and everything in this sector looks like entries
        var files = 0
        for (i in 0 until 16) {
            val t = sector.u8(i * 32)
            if (t == 0) return files > 0 && (i * 32 until SECTOR).all { sector[it] == 0.toByte() }
            if (t and 0x7f !in listOf(0x05, 0x40, 0x41)) return false
            if (t and 0x7f == 0x05) files++
            if (i == 0 && t and 0x7f != 0x05) return false
        }
        return files > 0
    }

    /** Room for [count] entries in a row. The folder grows if it has to. */
    private fun room(dir: Node, count: Int): Pair<Int, IntArray> {
        var chain = chain(dir).clusters
        val b = bytes(dir, chain = chain)
        val n = b.size / 32
        var run = 0
        clearBehind(chain, b)
        for (i in 0 until n) { if (b.u8(i * 32) and 0x80 == 0) { if (++run == count) return i - count + 1 to chain } else run = 0 }
        // It grows by one cluster
        if (dir.parent != null && dir.contiguous) { chainUp(chain); dir.contiguous = false }
        val c = allocate(1)[0]
        wipe(c)
        if (chain.isNotEmpty()) link(chain.last(), c)
        chain += c
        if (dir.parent != null) { dir.size = chain.size.toLong() * clusterBytes; dir.valid = dir.size; if (dir.first == 0) dir.first = c; update(dir) }
        return n - run to chain
    }

    private fun entries(name: String, folder: Boolean, first: Int, size: Long, contiguous: Boolean, time: Long): ByteArray {
        val names = (name.length + 14) / 15
        val b = ByteArray((2 + names) * 32)
        b.p8(0, 0x85); b.p8(1, 1 + names); b.p16(4, if (folder) 0x10 else 0x20)
        for (o in intArrayOf(8, 12, 16)) b.p32(o, time)
        b.p8(32, 0xC0); b.p8(33, if (first == 0) 1 else if (contiguous) 3 else 1); b.p8(35, name.length); b.p16(36, hash(name))
        b.p64(40, size); b.p32(52, first.toLong()); b.p64(56, size)
        for (i in 0 until names) b.p8((2 + i) * 32, 0xC1)
        name.forEachIndexed { i, ch -> b.p16((2 + i / 15) * 32 + 2 + i % 15 * 2, ch.code) }
        b.p16(2, sum16(b, 0, b.size))
        return b
    }

    private fun enter(dir: Node, name: String, folder: Boolean, first: Int, size: Long, contiguous: Boolean): Node {
        val e = entries(name, folder, first, size, contiguous, dosTime())
        val (at, chain) = room(dir, e.size / 32)
        patch(chain, at * 32, e)
        return Node(name, folder, first, size, size, contiguous, dir, at, e.size / 32, if (folder) 0x10 else 0x20)
    }

    override fun put(dir: Node, name: String, content: ByteArray): Node {
        val old = list(dir).nodes.firstOrNull { it.name.equals(name, true) }
        if (old != null && old.dir) throw CardError("$name is a folder")
        val c = allocate(clustersFor(content.size.toLong()))
        store(c, content)
        val first = if (c.isEmpty()) 0 else c[0]
        if (old == null) return enter(dir, name, false, first, content.size.toLong(), false)
        val had = chain(old).clusters
        old.first = first; old.size = content.size.toLong(); old.valid = old.size; old.contiguous = false
        update(old, dosTime())
        for (x in had) mark(x, false)
        return old
    }

    override fun mkdir(dir: Node, name: String): Node {
        val c = allocate(1)[0]
        wipe(c)
        return enter(dir, name, true, c, clusterBytes.toLong(), false)
    }

    override fun attach(dir: Node, name: String, folder: Boolean, clusters: IntArray, size: Long): Node {
        for (c in clusters) mark(c, true)
        chainUp(clusters)
        return enter(dir, name, folder, clusters.firstOrNull() ?: 0, if (folder) clusters.size.toLong() * clusterBytes else size, false)
    }

    override fun drop(node: Node, free: Boolean) {
        val c = if (free) chain(node).clusters else IntArray(0)
        blank(node.parent!!, node.slot, node.slots)
        for (x in c) mark(x, false)
    }

    override fun blank(dir: Node, at: Int, count: Int) {
        val chain = chain(dir).clusters
        val b = bytes(dir, at * 32L, count * 32, chain)
        for (i in 0 until b.size / 32) b.p8(i * 32, (b.u8(i * 32) and 0x7f).let { if (it == 0) 0x05 else it })
        patch(chain, at * 32, b)
    }

    override fun fillGap(dir: Node, at: Int, count: Int) = blank(dir, at, count)

    override fun update(node: Node) = update(node, null)

    override fun turn(node: Node, dir: Boolean) {
        val chain = chain(node.parent!!).clusters
        val b = bytes(node.parent, node.slot * 32L, node.slots * 32, chain)
        b.p8(4, if (dir) b.u8(4) or 0x10 else b.u8(4) and 0xEF)
        b.p16(2, sum16(b, 0, b.size))
        patch(chain, node.slot * 32, b)
    }

    private fun update(node: Node, time: Long?) {
        val dir = node.parent!!
        if (node.dir) latest[node.first] = node.size to node.contiguous
        val chain = chain(dir).clusters
        val b = bytes(dir, node.slot * 32L, node.slots * 32, chain)
        if (time != null) b.p32(12, time)
        b.p8(33, if (node.contiguous && node.first != 0) 3 else 1)
        b.p64(40, node.valid); b.p32(52, node.first.toLong()); b.p64(56, node.size)
        b.p16(2, sum16(b, 0, b.size))
        patch(chain, node.slot * 32, b)
    }

    override fun mendSum(dir: Node, t: EntryTrouble.Sum) {
        val chain = chain(dir).clusters
        val b = bytes(dir, t.at * 32L, t.count * 32, chain)
        b.p8(35, t.node.name.length); b.p16(36, hash(t.node.name))
        b.p16(2, sum16(b, 0, b.size))
        patch(chain, t.at * 32, b)
    }

    private fun hash(name: String): Int {
        var h = 0
        for (ch in name) {
            val u = capital(ch.code)
            for (v in intArrayOf(u and 0xff, u shr 8)) h = ((h shl 15 and 0xffff) or (h shr 1)) + v and 0xffff
        }
        return h
    }

    private val caps: IntArray by lazy { expand(standardCaps) }
    private fun capital(c: Int) = if (c < caps.size) caps[c] else c

    // ---- the first sectors

    override var tidy: Boolean
        get() = dev.read(start).u16(106) and 2 == 0
        set(v) { val b = dev.read(start); b.p16(106, if (v) b.u16(106) and 2.inv() else b.u16(106) or 2); dev.write(start, 1, b) }

    override fun finish() {
        val b = dev.read(start)
        val total = last - 1
        val pct = ((total - freeClusters()) * 100L / total).toInt()
        b.p8(112, pct)
        b.p16(106, b.u16(106) and 2.inv())
        dev.write(start, 1, b)
    }

    companion object {
        /** Are these the first 12 sectors of an exFAT card? Null if so, or what is wrong. */
        fun faults(b: ByteArray, sectorsLeft: Long): String? {
            if (b.text(3, 8) != "EXFAT   ") return "no name"
            if (b.u16(510) != 0xAA55) return "no end mark"
            if (b.u8(108) != 9) return "sector size"
            val spc = b.u8(109)
            if (spc > 16) return "cluster size"
            val len = b.u64(72); val fatAt = b.u32(80); val fatLen = b.u32(84); val heap = b.u32(88); val n = b.u32(92); val root = b.u32(96)
            if (fatAt < 24 || fatLen == 0L || heap < fatAt + fatLen || n == 0L || n > 0x7FFFFFFL) return "layout"
            if (heap + (n shl spc) > len || len > sectorsLeft) return "size"
            if ((n + 2) * 4 > fatLen * SECTOR) return "table"
            if (root < 2 || root > n + 1) return "root"
            if (b.u8(110) !in 1..2) return "tables"
            return null
        }

        fun sum(b: ByteArray): Long {
            var s = 0L
            for (i in 0 until 11 * SECTOR) if (i != 106 && i != 107 && i != 112) s = ((s shr 1) or (s shl 31 and 0xffffffffL)) + b.u8(i) and 0xffffffffL
            return s
        }

        fun sumGood(b: ByteArray): Boolean { val s = sum(b); return (0 until 128).all { b.u32(11 * SECTOR + it * 4) == s } }
        fun putSum(b: ByteArray) { val s = sum(b); for (i in 0 until 128) b.p32(11 * SECTOR + i * 4, s) }

        fun sum16(b: ByteArray, from: Int, n: Int): Int {
            var s = 0
            for (i in 0 until n) if (i != 2 && i != 3) s = ((s shr 1) or (s shl 15 and 0xffff)) + b.u8(from + i) and 0xffff
            return s
        }

        fun sum32(b: ByteArray, from: Int, n: Int, start: Long): Long {
            var s = start
            for (i in 0 until n) s = ((s shr 1) or (s shl 31 and 0xffffffffL)) + b.u8(from + i) and 0xffffffffL
            return s
        }

        /** The table of capital letters that every exFAT card gets when it is formatted. */
        val standardCaps: ByteArray by lazy { ExFat::class.java.getResourceAsStream("/upcase.bin")!!.use { it.readBytes() } }

        private fun expand(b: ByteArray): IntArray {
            val out = IntArray(65536) { it }
            var i = 0; var c = 0
            while (i + 1 < b.size && c < 65536) {
                val v = b.u16(i); i += 2
                if (v == 0xFFFF && i + 1 < b.size) { c += b.u16(i); i += 2 } else out[c++] = v
            }
            return out
        }
    }
}
