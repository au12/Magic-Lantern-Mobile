package com.au12.mlm.core

/** How much a finding matters to the camera. */
enum class Weight { STOPS, HARMS, SMALL }

/** One thing that was found, in words for the person holding the card. */
class Finding(val id: String, val weight: Weight, val what: String, val fix: String, val fixed: Boolean = true, val detail: String = "") {
    /** The same for somebody who knows file systems, with where it is. */
    val tech get() = listOfNotNull(NAMES[id] ?: id, detail.ifEmpty { null }).joinToString(": ")

    private companion object {
        val NAMES = mapOf(
            "table" to "partition table (MBR) entry missing or of the wrong type", "start" to "boot sector damaged, backup is good", "start-sum" to "boot region checksum (sector 11) wrong",
            "start-copy" to "backup boot region differs", "tables" to "FAT 1 and FAT 2 differ", "root" to "root directory chain has no end", "map" to "allocation bitmap or FAT doesn't match the files",
            "untidy" to "volume dirty flag set", "info" to "FSInfo sector wrong", "caps" to "up-case table damaged", "system-chain" to "FAT chain of bitmap or up-case table broken",
            "unmarked" to "clusters in use but free in the bitmap", "release" to "clusters marked as used, without an owner", "nothing" to "empty file with a start cluster", "sum" to "directory entry set checksum wrong",
            "gap" to "end-of-directory marker inside a directory", "entry" to "invalid directory entries", "chain" to "cluster chain broken", "cut-folder" to "directory truncated, probably by fsck", "cut-photo" to "file truncated at a cluster boundary, probably by fsck", "empty" to "photo entries of size 0", "cut" to "file size longer than its chain", "folder" to "directory entry with a bad start cluster",
            "squatter" to "entry points into another file's clusters", "kind" to "directory attribute wrong", "twice" to "two entries for the same clusters", "crossed" to "cross-linked clusters", "crossed-many" to "cross-linked clusters",
            "lost" to "orphaned clusters with photos", "lost-folder" to "orphaned directory", "phone-photos" to "photos under LOST.DIR or FOUND.000", "phone" to "empty LOST.DIR, Android and the like", "names" to "duplicate file name",
            "flags" to "EOS_DEVELOP and BOOTDISK not set", "autoexec" to "autoexec.bin", "full" to "not enough free clusters", "unread" to "file system sectors unreadable", "strange" to "used clusters, none of them recognized", "beside" to "volume start shifted against its FAT and data", "two" to "second set of directories at another data offset", "other" to "not a camera's layout", "ml-own" to "autoexec.bin of another build")
    }
}

/** The way to a card's files: the partition table and the first sectors of the file system, repaired where they have to be. */
class Opening(val dev: Overlay, private val trace: Trace = Trace()) {
    /** Sectors at the beginning of the card or of its file system that couldn't be read. */
    val unread = java.util.TreeSet<Long>()
    var volume: Volume? = null; private set
    val findings = ArrayList<Finding>()
    /** A phone made this card its own storage. What was on it before can only be searched for. */
    var adopted = false; private set
    var empty = false; private set
    /** On an adopted card: where the camera's own file system was. */
    var oldStart = 0L; private set
    /** This isn't a camera's card, but a whole one of another kind: its name. It is only read, if there is anything to read. */
    var other: String? = null; private set

    private fun soft(lba: Long, n: Int): ByteArray = try { dev.read(lba, n) } catch (e: CardError) {
        ByteArray(n * SECTOR).also { b -> for (i in 0 until n) try { dev.read(lba + i, 1, b, i * SECTOR) } catch (e: CardError) { missed += lba + i } }
    }

    private val missed = java.util.TreeSet<Long>()

    init {
        open()
        val at = volume?.start
        if (at != null) unread += missed.filter { it == 0L || it in at until at + 24 }
    }

    private fun open() {
        val first = soft(0, 1)
        val parts = (0 until 4).map { 446 + it * 16 }.filter { first.u16(510) == 0xAA55 && first.u8(it + 4) != 0 }
        if (gpt(parts.any { first.u8(it + 4) == 0xEE })) return
        // a card without a partition table at all
        if (first.text(3, 8) == "NTFS    " || small(first, 0)) foreign(0)?.let { return stays(it) }
        if (boot(0)) return
        for (p in parts) {
            val at = first.u32(p + 8)
            if (at !in 1 until dev.sectors - 32) continue
            foreign(at)?.let { return stays(it) }
            if (boot(at)) {
                val want = if (volume is ExFat) 0x07 else 0x0C
                val type = first.u8(p + 4)
                val length = first.u32(p + 12)
                if ((volume is ExFat && type != 0x07) || (volume is Fat32 && type !in listOf(0x0B, 0x0C)) || length == 0L || at + length > dev.sectors) {
                    table(first, p, want, at)
                    findings += Finding("table", Weight.STOPS, "The card's table of contents describes it wrongly", "Write down again what kind of card it is")
                }
                return
            }
        }
        if (parts.isEmpty()) foreign(0)?.let { return stays(it) }
        // The table leads nowhere. The beginning of the file system says itself where it is
        trace.step("Searching for the beginning of the file system")
        val at = search()
        if (other != null) return
        if (!adopted) stray?.let { place(at, it) }
        if (adopted) { oldStart = at; return }
        if (at > 0 && boot(at)) {
            newTable(at)
            findings.add(0, Finding("table", Weight.STOPS, "The card has lost its table of contents, so the camera sees no files at all", "Write the table again. Your files are still where they were"))
            return
        }
        if (!adopted) empty = (0L until 64).all { k -> soft(k * 512, 8).all { it == 0.toByte() } }
    }

    /**
     * The newer kind of table, which cameras don't know. If it has one part only, the card gets the old kind. With more
     * of them it is a computer's disk, and the first part is often not the one with the files. True: that's all there is to it.
     */
    private fun gpt(said: Boolean): Boolean {
        val h = soft(1, 1).takeIf { it.text(0, 8) == "EFI PART" } ?: (if (said) soft(dev.sectors - 1, 1).takeIf { it.text(0, 8) == "EFI PART" } else null) ?: return false
        // a camera that formats such a card leaves the new table where it was
        if (!said && soft(0, 1).let { b -> b.u16(510) == 0xAA55 && (0 until 4).any { b.u8(450 + it * 16) != 0 } }) return false
        val e = soft(h.u64(72).coerceIn(2, dev.sectors - 33), 32)
        val all = ArrayList<LongRange>(); var system = false
        for (i in 0 until 128) {
            if (e.u32(i * 128) == 0L && e.u32(i * 128 + 4) == 0L) continue
            // the part that a computer starts from
            if (e.u32(i * 128) == 0xC12A7328L) system = true else all += e.u64(i * 128 + 32)..e.u64(i * 128 + 40)
            val name = StringBuilder()
            for (k in 0 until 36) { val c = e.u16(i * 128 + 56 + k * 2); if (c == 0) break; name.append(c.toChar()) }
            if (name.startsWith("android_")) adopted = true
        }
        if (adopted || all.isEmpty()) return false
        if (all.size == 1 && !system) { stays(foreign(all[0].first) ?: return false); return true }
        stays("GPT, ${all.size + if (system) 1 else 0} partitions")
        // so that its photos can be copied
        all.sortedByDescending { it.last - it.first }.firstOrNull { it.first in 1 until dev.sectors - 32 && foreign(it.first) == null && boot(it.first) }
        return true
    }

    private fun stays(what: String) {
        other = what; findings.clear()
        findings += if (what == FAT16) Finding("other", Weight.STOPS, "This is a small card with FAT16. The app can't work on those, so nothing will be changed on it", "Take a card of 4 GB or more. The photos on this one can be copied with a search", false, what)
            else Finding("other", Weight.STOPS, "This was formatted by a computer ($what), and cameras don't read that. Nothing will be changed on it", "Copy what is on it, then format it in the camera", false, what)
    }

    /** Another file system that begins at [at], and is whole. It must never be "repaired" from what an older one has left inside. */
    private fun foreign(at: Long): String? {
        val b = soft(at, 3); val left = dev.sectors - at
        if (ExFat.faults(b, left) == null || Fat32.faults(b, left) == null) return null
        if (b.text(3, 8) == "NTFS    ") return "NTFS"
        if (b.text(32, 4) == "NXSB") return "APFS"
        if (small(b, at)) return FAT16
        if (bootable(at)) return null
        return when { b.text(1024, 2) == "H+" || b.text(1024, 2) == "HX" -> "Mac OS Extended"; b.u16(1024 + 56) == 0xEF53 && b.u32(1024) != 0L -> "Linux"; else -> null }
    }

    /** FAT12 or FAT16, as on cards of up to 2 GB. */
    private fun small(b: ByteArray, at: Long): Boolean {
        val spc = b.u8(13)
        if (b.u16(510) != 0xAA55 || b.u16(11) != SECTOR || spc == 0 || spc and (spc - 1) != 0 || b.u8(16) !in 1..2 || b.u16(14) == 0 || b.u16(17) == 0 || b.u16(22) == 0 || b.u8(21) < 0xF0) return false
        return at + b.u16(14) < dev.sectors && soft(at + b.u16(14), 1).let { it.u8(0) == b.u8(21) && it.u8(1) == 0xFF }
    }

    private fun table(b: ByteArray, p: Int, type: Int, at: Long) {
        for (i in 0 until 16) b.p8(p + i, 0)
        b.p8(p + 1, 0xFE); b.p8(p + 2, 0xFF); b.p8(p + 3, 0xFF); b.p8(p + 4, type); b.p8(p + 5, 0xFE); b.p8(p + 6, 0xFF); b.p8(p + 7, 0xFF)
        val len = dev.read(at).let { if (type == 7) it.u64(72) else it.u32(32) }
        b.p32(p + 8, at); b.p32(p + 12, len)
        b.p16(510, 0xAA55)
        dev.write(0, 1, b)
    }

    /** A new table that begins with the part at [at]. Others that it doesn't lie in stay behind it. */
    private fun newTable(at: Long) {
        val old = soft(0, 1); val b = ByteArray(SECTOR)
        table(b, 446, if (volume is ExFat) 0x07 else 0x0C, at)
        val end = at + b.u32(458); var n = 1
        if (old.u16(510) == 0xAA55) for (p in 446 until 510 step 16) {
            val s = old.u32(p + 8); val e = s + old.u32(p + 12); val type = old.u8(p + 4)
            if (n == 4 || type == 0 || type == 0xEE || old.u8(p) and 0x7f != 0 || s < 1 || e <= s || e > dev.sectors || (s < end && e > at)) continue
            old.copyInto(b, 446 + 16 * n++, p, p + 16)
        }
        dev.write(0, 1, b)
    }

    /** Do the first sector, the table and the main folder say the same? One of them at least has to bear out the first. */
    fun agrees(): Boolean {
        val v = volume ?: return false
        val sec = soft(v.start, 1)
        return proven(sec, v.start) || v.start == 0L && proven0(sec) || rooted(sec, v.start)
    }

    /** A first sector that doesn't lie where it belongs. */
    private var stray: ByteArray? = null

    /** Puts it where it belongs, and its copy too. The rest of an exFAT's first sectors follows from it. */
    private fun place(at: Long, sec: ByteArray) {
        if (sec.text(3, 8) == "EXFAT   ") {
            val b = sec.copyOf(12 * SECTOR)
            for (i in 1..8) b.p32(i * SECTOR + 508, 0xAA550000L)
            ExFat.putSum(b); dev.write(at, 12, b); dev.write(at + 12, 12, b)
        } else {
            val copy = sec.copyOf()
            dev.write(at, 1, sec); dev.write(at + 6, 1, copy)
        }
        findings += Finding("start", Weight.STOPS, "The first sectors of the card are damaged", "Bring them back from a copy that lies in the wrong place")
    }

    /**
     * Does the file system that [sec] describes begin at [c]? Its table lies at a certain distance, and always begins
     * with the same number. A copy in the wrong place would send us past every file, and new ones over old ones.
     */
    private fun proven(sec: ByteArray, c: Long): Boolean {
        if (c <= 0 || c >= dev.sectors - 24) return false
        val ex = sec.text(3, 8) == "EXFAT   "
        if ((if (ex) ExFat.faults(sec, dev.sectors - c) else Fat32.faults(sec, dev.sectors - c)) != null) return false
        return tabled(sec, c, ex)
    }
    private fun proven0(sec: ByteArray) = tabled(sec, 0, sec.text(3, 8) == "EXFAT   ")
    private fun tabled(sec: ByteArray, c: Long, ex: Boolean): Boolean {
        val one = c + if (ex) sec.u32(80) else sec.u16(14).toLong()
        val two = one + if (ex) 0 else sec.u32(36)
        return listOf(one, two).any { t -> t < dev.sectors && soft(t, 1).let { b -> if (ex) b.u32(0) == 0xFFFFFFF8L && b.u32(4) >= 0xFFFFFFF8L else b.u32(0) and 0x0FFFFF00 == 0x0FFFFF00L && b.u8(0) >= 0xF0 && b.u32(4) and 0x03FFFFF8 == 0x03FFFFF8L } }
    }

    /**
     * Is the card a few sectors beside itself? The app 0.2.0 has written one like that. The folders from before say
     * themselves in which cluster they lie, and with it where the file system began. 0: it lies where it should.
     */
    fun shift(): Long {
        val v = volume ?: return 0
        val sec = soft(v.start, 1)
        val shifts = (-64L..64L).filter { it != 0L && it != (if (v is ExFat) 12L else 6L) && proven(sec, v.start + it) }
        if (shifts.isEmpty()) return 0
        trace.step("Checking whether the file system begins elsewhere", shifts.joinToString { "lba ${v.start + it}" })
        return shifts.firstOrNull { d -> if (v is ExFat) rooted(sec, v.start + d) else folderAt(v, d) } ?: 0
    }

    /** Moves the beginning by [d] sectors, to where the photos are. */
    fun moveBy(d: Long): Boolean {
        val v = volume ?: return false
        val sec = soft(v.start, 1)
        dev.forget(); findings.clear()
        val at = v.start + d
        place(at, sec.also { if (v is ExFat) { it.p32(64, at); it.p32(68, 0) } else it.p32(28, at) })
        findings.clear()
        findings += Finding("beside", Weight.STOPS, "The card is read $d sectors beside the place where its files are, so none of the photos can be seen", "Correct where the file system begins")
        // the wrong list's first sectors lie before the right one's, where nothing belongs
        if (v is Fat32) { val one = v.start + sec.u16(14); for (s in one until one + d) dev.write(s, 1, ByteArray(SECTOR)) }
        if (!boot(at)) { dev.forget(); findings.clear(); return false }
        newTable(at)
        return true
    }

    /** Are there a folder and a photo that fit in if everything lies [d] sectors further on? */
    private fun folderAt(v: Volume, d: Long): Boolean {
        val end = minOf(v.lba(v.last), v.heap + 262144)
        var s = v.heap + d; var folder = false; var photo = false
        while (s + v.clusterSectors <= end) {
            trace.beat(s - v.heap, end - v.heap)
            val n = minOf(512L / v.clusterSectors, (end - s) / v.clusterSectors).toInt().coerceAtLeast(1)
            val b = soft(s, n * v.clusterSectors)
            for (i in 0 until n) {
                val o = i * v.clusterSectors * SECTOR
                if (Photos.starts(b, o)) { photo = true; if (folder) return true; continue }
                if (b.text(o, 11) != ".          " || b.text(o + 32, 11) != "..         " || b.u8(o + 11) and 0x10 == 0) continue
                if ((b.u16(o + 20).toLong() shl 16) + b.u16(o + 26) != (s + i * v.clusterSectors - v.heap - d) / v.clusterSectors + 2) continue
                folder = true; if (photo) return true
            }
            s += n * v.clusterSectors
        }
        return false
    }

    /** exFAT has only one table. Its main folder tells it too: it knows where the map and the capitals are. */
    private fun rooted(sec: ByteArray, c: Long): Boolean {
        if (sec.text(3, 8) != "EXFAT   " || c <= 0 || c >= dev.sectors - 24 || ExFat.faults(sec, dev.sectors - c) != null) return false
        val s = c + sec.u32(88) + ((sec.u32(96) - 2) shl sec.u8(109))
        return s < dev.sectors && soft(s, 1).let { b -> val t = (0 until 16).map { b.u8(it * 32) }; 0x81 in t && 0x82 in t }
    }

    /** Looks through the first 64 MB for the beginning of a file system. */
    private fun search(): Long {
        val end = minOf(131072L, dev.sectors - 24)
        var s = 1L
        while (s < end) {
            trace.beat(s, end)
            val n = minOf(256L, end - s).toInt()
            val b = soft(s, n)
            for (i in 0 until n) {
                val o = i * SECTOR
                if (b.u16(o + 510) != 0xAA55) continue
                val at = s + i
                val sec = b.copyOfRange(o, o + SECTOR)
                if (small(sec, at)) { stays(FAT16); return 0 }
                if (sec.text(3, 8) == "EXFAT   ") {
                    val said = sec.u64(64)
                    begins(sec, at, said, 12)?.let { return it }
                } else if (sec.text(82, 5) == "FAT32" || Fat32.faults(sec, dev.sectors - at) == null) {
                    begins(sec, at, sec.u32(28), 6)?.let { return it }
                }
            }
            s += n
        }
        return 0
    }

    /** Where the file system begins, of which [sec] at [at] is the first sector or its copy, [gap] further on. */
    private fun begins(sec: ByteArray, at: Long, said: Long, gap: Int): Long? {
        val near = listOf(said, at, at - gap)
        near.firstOrNull { proven(sec, it) && bootable(it) }?.let { return it }
        ((at - 64)..(at + 64)).let { near + it }.let { l -> l.firstOrNull { proven(sec, it) } ?: l.firstOrNull { rooted(sec, it) } }?.let { if (bootable(it)) return it; stray = sec; return it }
        // the table's own beginning is damaged as well: then two others have to agree
        fun like(s: Long) = s > 0 && s < dev.sectors && soft(s, 1).let { b -> b.u16(510) == 0xAA55 && (3 until 11).all { b[it] == sec[it] } && (if (gap == 12) 64 until 104 else 11 until 48).all { b[it] == sec[it] } }
        if (bootable(at) && (said == at || like(at + gap))) return at
        if (bootable(at - gap) && said == at - gap) return at - gap
        return null
    }

    private fun bootable(at: Long): Boolean {
        if (at <= 0 || at >= dev.sectors - 24) return false
        val b = soft(at, 24); val left = dev.sectors - at
        return ExFat.faults(b, left) == null || ExFat.faults(b.copyOfRange(12 * SECTOR, 24 * SECTOR), left) == null ||
            Fat32.faults(b, left) == null || Fat32.faults(b.copyOfRange(6 * SECTOR, 7 * SECTOR), left) == null
    }

    private fun boot(at: Long): Boolean {
        if (at + 24 > dev.sectors) return false
        val b = soft(at, 24); val left = dev.sectors - at
        val main = b.copyOfRange(0, 12 * SECTOR); val copy = b.copyOfRange(12 * SECTOR, 24 * SECTOR)
        val m = ExFat.faults(main, left); val c = ExFat.faults(copy, left)
        if (m == null || c == null) {
            val mGood = m == null && ExFat.sumGood(main); val cGood = c == null && ExFat.sumGood(copy)
            val same = m == null && c == null && (64 until 106).all { main[it] == copy[it] } && (108..111).all { main[it] == copy[it] }
            val use = if (mGood || (m == null && (!cGood || same))) main else copy
            if (!mGood) {
                findings += if (use === copy || m != null) Finding("start", Weight.STOPS, "The first sectors of the card are damaged", "Bring them back from the copy that the card keeps")
                else Finding("start-sum", Weight.STOPS, "Something changed the beginning of the card without its check number, so a camera can refuse it", "Work the number out again")
            }
            for (i in 1..8) use.p32(i * SECTOR + 508, 0xAA550000L)
            val kept = main.u16(106).takeIf { m == null } ?: 0
            use.p16(106, kept)
            ExFat.putSum(use)
            if (!use.contentEquals(b.copyOfRange(0, 12 * SECTOR))) dev.write(at, 12, use)
            // the copy: its flags for "in use" don't count
            val a = use.copyOf(); val z = copy.copyOf()
            for (o in listOf(106, 107, 112)) { a[o] = 0; z[o] = 0 }
            if (!a.contentEquals(z)) {
                dev.write(at + 12, 12, use)
                if (mGood) findings += Finding("start-copy", Weight.SMALL, "The spare copy of the first sectors is out of date", "Copy them again")
            }
            volume = ExFat(dev, at)
            return true
        }
        val fm = Fat32.faults(main, left)
        val spare = b.copyOfRange(6 * SECTOR, 7 * SECTOR)
        if (fm == null) { volume = fat(at); return true }
        if (Fat32.faults(spare, left) == null) {
            dev.write(at, 1, spare)
            findings += Finding("start", Weight.STOPS, "The first sector of the card is damaged", "Bring it back from the copy that the card keeps")
            volume = fat(at)
            return true
        }
        return false
    }

    /** FAT32 has two tables. Where they differ, the sector that makes more sense goes into both. */
    private fun fat(at: Long): Fat32 {
        val b = dev.read(at)
        val len = b.u32(36); val one = at + b.u16(14); val two = one + len
        // it can say that only one of them is kept up to date
        val only = if (b.u16(40) and 0x80 != 0) b.u16(40) and 15 else -1
        if (b.u8(16) == 2 && only in 0..1) return Fat32(dev, at, only)
        if (b.u8(16) == 2) {
            var n = 0; var s = 0L
            while (s < len) {
                val k = minOf(128L, len - s).toInt()
                val x = soft(one + s, k); val y = soft(two + s, k)
                if (!x.contentEquals(y)) for (i in 0 until k) {
                    val o = i * SECTOR
                    val p = x.copyOfRange(o, o + SECTOR); val q = y.copyOfRange(o, o + SECTOR)
                    if (p.contentEquals(q)) continue
                    n++
                    val best = if (nonsense(q, s + i, len) < nonsense(p, s + i, len)) q else p
                    dev.write(one + s + i, 1, best); dev.write(two + s + i, 1, best)
                }
                s += k
            }
            if (n > 0) findings += Finding("tables", Weight.HARMS, "The card's two lists of what lies where don't agree", "Use the better one for both", detail = "$n sectors")
        }
        return Fat32(dev, at)
    }

    private fun nonsense(b: ByteArray, sector: Long, len: Long): Int {
        if (b.all { it == 0.toByte() }) return 100
        var n = 0
        for (i in 0 until 128) {
            val c = sector * 128 + i; val v = b.u32(i * 4) and 0x0FFFFFFF
            if (v == 0L || v == c + 1 || v >= 0x0FFFFFF7) continue
            n += if (v >= len * 128 || v == 1L) 10 else 1
        }
        return n
    }

    private companion object { const val FAT16 = "FAT16" }
}
