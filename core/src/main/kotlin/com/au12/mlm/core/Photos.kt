package com.au12.mlm.core

/** What a photo's first bytes say about it. */
object Photos {
    /** Reads bytes of a file or of the card: from where, how many. Less than asked for at its end. */
    fun interface Source { fun get(at: Long, n: Int): ByteArray }

    val ENDINGS = setOf("cr3", "cr2", "crw", "jpg", "jpeg", "heif", "hif", "mp4", "mov", "mlv", "raw", "dng", "wav", "crm", "lrv", "thm")
    /** Magic Lantern's clips go on after 4 GB in .M00, .M01 and so on, its old raws in .R00. */
    private val SPAN = Regex("[mr]\\d\\d")
    fun isPhoto(name: String) = name.substringAfterLast('.', "").lowercase().let { it in ENDINGS || SPAN.matches(it) }

    /** The files out of [all] that [path] is nothing without, and itself: the parts of a clip, in order. */
    fun family(path: String, all: Collection<String>): List<String> {
        val base = path.substringBeforeLast('.'); val end = path.substringAfterLast('.', "").lowercase()
        val first = when { end == "mlv" || end.matches(Regex("m\\d\\d")) -> "mlv"; end == "raw" || end.matches(Regex("r\\d\\d")) -> "raw"; else -> return listOf(path) }
        return all.filter { it.substringBeforeLast('.').equals(base, true) && it.substringAfterLast('.', "").lowercase().let { e -> e == first || e.matches(Regex("${first[0]}\\d\\d")) } }
            .sortedBy { it.substringAfterLast('.').lowercase().let { e -> if (e == first) "" else e } }.ifEmpty { listOf(path) }
    }

    /** Files that somebody counts as one: a raw and its JPG, or all parts of a clip. In each, the one to show comes first. */
    fun shots(all: Collection<String>): List<List<String>> = all.groupBy { it.substringBeforeLast('.').lowercase() }.values.map { l -> l.sortedBy { p ->
        when (val e = p.substringAfterLast('.', "").lowercase()) { "jpg", "jpeg" -> "0"; "mlv", "raw", "mov", "mp4", "crm" -> "1"; "cr3", "cr2", "crw", "hif", "heif", "dng" -> "2"; else -> "3$e" } } }

    /** May be gigabytes long. */
    fun isClip(name: String) = name.substringAfterLast('.', "").lowercase().let { it in setOf("mp4", "mov", "mlv", "raw", "crm", "lrv") || SPAN.matches(it) }
    private fun isTiff(h: ByteArray) = h.text(0, 4) == "II*\u0000" || h.text(0, 4) == "MM\u0000*"

    /** A photo or a clip begins at [o] in [h]. */
    fun starts(h: ByteArray, o: Int = 0) = h.size >= o + 32 && (h.text(o + 4, 4) == "ftyp" || h.be32(o) ushr 8 == 0xFFD8FFL || h.text(o, 4).let { it == "II*\u0000" || it == "MM\u0000*" || it == "MLVI" })

    class Found(val ending: String, val size: Long)

    /** Is there a photo or a clip at the beginning of [s], and how long is it? */
    fun measure(s: Source, max: Long): Found? {
        val h = s.get(0, 32)
        if (h.size < 32) return null
        if (h.text(4, 4) == "ftyp") return boxes(s, h, max)
        if (h.be32(0) ushr 8 == 0xFFD8FFL) return jpeg(s, max)?.let { Found("JPG", it) }
        if (h.text(0, 4) == "II*\u0000" && h.text(8, 2) == "CR") return cr2(s, max)?.let { Found("CR2", it) }
        if (isTiff(h)) return dng(s, max)?.let { Found("DNG", it) }
        if (h.text(0, 4) == "MLVI") return mlv(s, h, max)
        return null
    }

    private fun boxes(s: Source, h: ByteArray, max: Long): Found? {
        val brand = h.text(8, 4)
        var at = 0L; var data = false; var moov = false; var n0 = 0
        while (at + 8 <= max && n0++ < 4096) {
            val b = s.get(at, 16)
            if (b.size < 16) break
            val type = b.text(4, 4)
            var n = b.be32(0)
            if (n == 1L) n = b.be64(8)
            if (type !in BOXES || n < 8 || at + n > max) break
            if (type == "mdat") data = true
            if (type == "moov") moov = true
            at += n
        }
        if (!data || at == 0L) return null
        return Found(when { brand == "crx " -> "CR3"; brand == "qt  " -> "MOV"; brand.startsWith("hei") || brand == "mif1" -> "HIF"; else -> "MP4" }, at).takeIf { moov || brand.startsWith("hei") || brand == "mif1" }
    }
    private val BOXES = setOf("ftyp", "moov", "mdat", "uuid", "free", "skip", "meta", "udat", "wide", "moof", "mfra", "sidx")

    private fun jpeg(s: Source, room: Long): Long? {
        // no camera makes a larger one, and what only begins like a photo must not send us through the whole card
        val max = minOf(room, 64L shl 20)
        var at = 2L; var marks = 0; var same = 0
        while (at + 2 <= max && marks++ < 65536) {
            val m = s.get(at, 4)
            if (m.size < 2 || m.u8(0) != 0xFF) return null
            val t = m.u8(1)
            if (t == 0xFF) { at++; continue }
            if (t == 0xD9) return at + 2
            if (t in 0xD0..0xD8 || t == 1) { at += 2; continue }
            if (t < 0xC0 || m.size < 4) return null
            at += 2 + m.be16(2)
            if (t != 0xDA) continue
            // the picture itself: up to the next mark that isn't part of it
            val step = 65536
            scan@ while (at < max) {
                val b = s.get(at, minOf(step.toLong(), max - at).toInt())
                if (b.size < 2) return null
                if (b.all { it == b[0] }) { if (++same >= 16) return null } else same = 0
                for (i in 0 until b.size - 1) if (b.u8(i) == 0xFF) {
                    val x = b.u8(i + 1)
                    if (x != 0 && x != 0xFF && x !in 0xD0..0xD7) { at += i; break@scan }
                }
                at += b.size - 1
            }
        }
        return null
    }

    /** Magic Lantern's clips are pieces with a name and a length, up to where no such piece follows. */
    private fun mlv(s: Source, h: ByteArray, max: Long): Found? {
        var at = 0L; var n = 0; var data = false
        while (at + 16 <= max && n++ < 500_000) {
            val b = if (n == 1) h else s.get(at, 16)
            if (b.size < 16) break
            val type = b.text(0, 4); val k = b.u32(4)
            if (type !in PIECES || (type == "MLVI") != (n == 1) || k < 16 || at + k > max) break
            if (type == "VIDF" || type == "AUDF") data = true
            at += k
        }
        val part = h.u16(24)
        return if (data) Found(if (part == 0) "MLV" else "M%02d".format((part - 1) % 100), at) else null
    }
    private val PIECES = setOf("MLVI", "VIDF", "AUDF", "RAWI", "RAWC", "WAVI", "EXPO", "LENS", "ELNS", "RTCI", "IDNT", "XREF", "INFO", "DISO", "MARK", "STYL", "ELVL", "WBAL", "VERS", "DARK", "DEBG", "NULL", "BKUP")

    /** It is as long as the last thing that one of its lists points at. */
    private fun dng(s: Source, max: Long): Long? {
        val t = Tiff(s, 0)
        val todo = ArrayDeque(listOf(t.first)); val seen = HashSet<Long>()
        var end = 0L; var data = false
        while (todo.isNotEmpty() && seen.size < 32) {
            val d = todo.removeFirst()
            if (d < 8 || d >= max || !seen.add(d)) continue
            val e = t.dir(d) ?: return null
            if (seen.size == 1 && 0xC612 !in e.tags) return null // a TIFF, but not a DNG
            end = maxOf(end, e.end)
            for ((o, n) in listOf(0x111 to 0x117, 0x144 to 0x145, 0x201 to 0x202)) {
                val a = t.numbers(e.tags[o] ?: continue) ?: return null; val c = t.numbers(e.tags[n] ?: continue) ?: return null
                if (a.size != c.size) return null
                for (i in a.indices) { end = maxOf(end, a[i] + c[i]); data = true }
            }
            for (x in listOf(0x14A, 0x8769, 0x8825)) e.tags[x]?.let { t.numbers(it) }?.let { todo += it.toList() }
            todo += e.next
        }
        return end.takeIf { data && it in 1..max }
    }

    private fun cr2(s: Source, max: Long): Long? {
        val t = Tiff(s, 0)
        var end = 0L
        var d = t.first
        for (k in 0 until 6) {
            if (d == 0L || d >= max) break
            val e = t.dir(d) ?: return null
            for ((o, n) in listOf(0x111 to 0x117, 0x201 to 0x202)) {
                val a = e.tags[o]?.let { t.numbers(it) }; val c = e.tags[n]?.let { t.numbers(it) }
                if (a != null && c != null && a.size == c.size) for (i in a.indices) end = maxOf(end, a[i] + c[i])
            }
            d = e.next
        }
        return end.takeIf { it in 1..max }
    }

    /** The first bytes fit the ending of the file's name. */
    fun headFits(name: String, h: ByteArray): Boolean = when (name.substringAfterLast('.', "").lowercase()) {
        "cr3", "mp4", "mov", "heif", "hif", "crm", "lrv" -> h.size >= 8 && h.text(4, 4) in setOf("ftyp", "wide", "moov", "mdat", "free")
        "cr2", "dng" -> h.size >= 4 && (h.text(0, 2) == "II" || h.text(0, 2) == "MM")
        "jpg", "jpeg", "thm" -> h.size >= 3 && h.be16(0) == 0xFFD8
        "mlv" -> h.size >= 4 && h.text(0, 4) == "MLVI"
        else -> !name.substringAfterLast('.', "").lowercase().matches(Regex("m\\d\\d")) || (h.size >= 4 && h.text(0, 4) == "MLVI")
    }

    class About(val model: String?, val firmware: String?, val thumb: ByteArray?)

    /** The camera that took it, and the small picture inside of it. */
    fun about(s: Source, max: Long): About? = try {
        val h = s.get(0, 32)
        when {
            h.size < 32 -> null
            h.text(4, 4) == "ftyp" && h.text(8, 4) == "crx " -> cr3About(s)
            h.be16(0) == 0xFFD8 -> jpegAbout(s)
            h.text(0, 4) == "II*\u0000" -> tiffAbout(s, 0)
            else -> null
        }
    } catch (e: IndexOutOfBoundsException) { null } catch (e: NegativeArraySizeException) { null }

    private fun cr3About(s: Source): About {
        val at = s.get(0, 4).be32(0)
        val m = s.get(at, minOf(s.get(at, 4).be32(0), 131072L).toInt()) // moov
        var model: String? = null; var firmware: String? = null; var thumb: ByteArray? = null
        fun walk(from: Int, to: Int) {
            var o = from
            while (o + 8 <= to) {
                val n = m.be32(o).toInt()
                if (n < 8 || o + n > to) return
                when (m.text(o + 4, 4)) {
                    "uuid" -> if (n > 24 && m.u8(o + 8) == 0x85 && m.u8(o + 9) == 0xC0) walk(o + 24, o + n)
                    "CMT1" -> model = tiffAbout(cut(m, o + 8, n - 8), 0)?.model
                    "CMT3" -> { val t = Tiff(cut(m, o + 8, n - 8), 0); firmware = version(t, t.first) }
                    "THMB" -> { // version 0 and 1 differ by where the picture begins
                        for (k in o + 8 until minOf(o + n - 2, o + 48)) if (m.be16(k) == 0xFFD8) { thumb = m.copyOfRange(k, o + n); break }
                    }
                }
                o += n
            }
        }
        walk(8, m.size)
        return About(model, firmware, thumb)
    }

    private fun cut(b: ByteArray, from: Int, n: Int) = Source { at, k ->
        val a = (from + at).coerceIn(from.toLong(), (from + n).toLong()).toInt(); b.copyOfRange(a, minOf(a + k, from + n)) }

    private fun jpegAbout(s: Source): About? {
        var at = 2L
        for (k in 0 until 10) {
            val m = s.get(at, 10)
            if (m.size < 10 || m.u8(0) != 0xFF) return null
            if (m.u8(1) == 0xE1 && m.text(4, 4) == "Exif") return tiffAbout(s, at + 10)
            if (m.u8(1) == 0xDA) return null
            at += 2 + m.be16(2)
        }
        return null
    }

    /** Canon's own notes, which begin at [at]: the camera's firmware, as in 1.1.6. */
    private fun version(t: Tiff, at: Long): String? = t.dir(at)?.tags?.get(7)?.let { t.string(it) }?.let { Regex("\\b\\d\\.\\d{1,2}\\.\\d{1,2}\\b").find(it)?.value }

    private fun tiffAbout(s: Source, base: Long): About? {
        val t = Tiff(s, base)
        val d = t.dir(t.first) ?: return null
        val model = d.tags[0x110]?.let { t.string(it) }
        val small = if (d.next != 0L) t.dir(d.next) else null
        val a = small?.tags?.get(0x201)?.let { t.numbers(it)?.firstOrNull() }; val n = small?.tags?.get(0x202)?.let { t.numbers(it)?.firstOrNull() }
        val thumb = if (a != null && n != null && n in 1..200_000) s.get(base + a, n.toInt()).takeIf { it.size > 2 && it.be16(0) == 0xFFD8 } else null
        // other makers use the same number for something else
        val notes = if (d.tags[0x10F]?.let { t.string(it) }?.startsWith("Canon", true) == true) d.tags[0x8769]?.let { t.numbers(it)?.firstOrNull() }?.let { t.dir(it) }?.tags?.get(0x927C) else null
        return About(model, notes?.takeIf { it.count > 16 }?.let { version(t, it.at) }, thumb)
    }

    /** The few words of TIFF that a photo's notes are written in. */
    private class Tiff(val s: Source, val base: Long) {
        class Tag(val type: Int, val count: Long, val at: Long)
        class Dir(val tags: Map<Int, Tag>, val next: Long, /** Behind the last thing that it points at. */ val end: Long)
        private val head = s.get(base, 8)
        private val little = head.size == 8 && head.u8(0) == 'I'.code
        val first = if (head.size == 8) l(head, 4) else 0L
        private fun w(b: ByteArray, o: Int) = if (little) b.u16(o) else b.be16(o)
        private fun l(b: ByteArray, o: Int) = if (little) b.u32(o) else b.be32(o)
        fun dir(at: Long): Dir? {
            val c = s.get(base + at, 2); if (c.size < 2) return null
            val n = w(c, 0); if (n == 0 || n > 512) return null
            val b = s.get(base + at + 2, n * 12 + 4); if (b.size < n * 12) return null
            val tags = HashMap<Int, Tag>(); var end = at + 2 + n * 12 + 4
            for (i in 0 until n) {
                val o = i * 12; val type = w(b, o + 2); val count = l(b, o + 4)
                val size = count * (SIZES.getOrNull(type) ?: 1)
                tags[w(b, o)] = Tag(type, count, if (size <= 4) at + 2 + o + 8 else l(b, o + 8))
                if (size > 4) end = maxOf(end, l(b, o + 8) + size)
            }
            return Dir(tags, if (b.size >= n * 12 + 4) l(b, n * 12) else 0, end)
        }
        fun numbers(t: Tag): LongArray? {
            if (t.count > 4096 || t.type !in listOf(3, 4, 13)) return null
            val b = s.get(base + t.at, (t.count * SIZES[t.type]).toInt())
            if (b.size < t.count * SIZES[t.type]) return null
            return LongArray(t.count.toInt()) { if (t.type == 3) w(b, it * 2).toLong() else l(b, it * 4) }
        }
        fun string(t: Tag): String? = if (t.type != 2 || t.count > 200) null else s.get(base + t.at, t.count.toInt()).let { it.text(0, it.size) }.trim('\u0000', ' ')
        companion object { val SIZES = intArrayOf(1, 1, 1, 2, 4, 8, 1, 1, 2, 4, 8, 4, 8, 4) }
    }
}

/** The content of a file on the card, for looking into it. */
fun Volume.source(n: Node, chain: IntArray = chain(n).clusters) = Photos.Source { at, k -> bytes(n, at, k, chain) }
