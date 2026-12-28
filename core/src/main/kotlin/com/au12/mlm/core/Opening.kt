package com.au12.mlm.core

/** How much a finding matters to the camera. */
enum class Weight { STOPS, HARMS, SMALL }

/** One thing that was found, in words for the person holding the card. */
class Finding(val id: String, val weight: Weight, val what: String, val fix: String, val fixed: Boolean = true, val detail: String = "")

/** The way to a card's files: the partition table and the first sectors of the file system, repaired where they have to be. */
class Opening(val dev: Overlay) {
    var volume: Volume? = null; private set
    val findings = ArrayList<Finding>()
    /** A phone made this card its own storage. What was on it before can only be searched for. */
    var adopted = false; private set
    var empty = false; private set
    /** On an adopted card: where the camera's own file system was. */
    var oldStart = 0L; private set

    private fun soft(lba: Long, n: Int): ByteArray = try { dev.read(lba, n) } catch (e: CardError) {
        ByteArray(n * SECTOR).also { b -> for (i in 0 until n) try { dev.read(lba + i, 1, b, i * SECTOR) } catch (e: CardError) {} }
    }

    init { open() }

    private fun open() {
        val first = soft(0, 1)
        val parts = (0 until 4).map { 446 + it * 16 }.filter { first.u16(510) == 0xAA55 && first.u8(it + 4) != 0 }
        if (parts.any { first.u8(it + 4) == 0xEE }) gpt()
        // a card without a partition table at all
        if (boot(0)) return
        for (p in parts) {
            val at = first.u32(p + 8)
            if (at in 1 until dev.sectors - 32 && boot(at)) {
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
        // The table leads nowhere. The beginning of the file system says itself where it is
        val at = search()
        if (adopted) { oldStart = at; return }
        if (at > 0 && boot(at)) {
            table(ByteArray(SECTOR), 446, if (volume is ExFat) 0x07 else 0x0C, at)
            findings.add(0, Finding("table", Weight.STOPS, "The card has lost its table of contents, so the camera sees no files at all", "Write the table again. Your files are still where they were"))
            return
        }
        if (!adopted) empty = (0L until 64).all { k -> soft(k * 512, 8).all { it == 0.toByte() } }
    }

    private fun gpt() {
        val h = soft(1, 1)
        if (h.text(0, 8) != "EFI PART") return
        val e = soft(h.u64(72).coerceIn(2, 64), 32)
        for (i in 0 until 128) {
            if (e.u32(i * 128) == 0L && e.u32(i * 128 + 4) == 0L) continue
            val name = StringBuilder()
            for (k in 0 until 36) { val c = e.u16(i * 128 + 56 + k * 2); if (c == 0) break; name.append(c.toChar()) }
            if (name.startsWith("android_")) adopted = true
        }
    }

    private fun table(b: ByteArray, p: Int, type: Int, at: Long) {
        for (i in 0 until 16) b.p8(p + i, 0)
        b.p8(p + 1, 0xFE); b.p8(p + 2, 0xFF); b.p8(p + 3, 0xFF); b.p8(p + 4, type); b.p8(p + 5, 0xFE); b.p8(p + 6, 0xFF); b.p8(p + 7, 0xFF)
        val len = dev.read(at).let { if (type == 7) it.u64(72) else it.u32(32) }
        b.p32(p + 8, at); b.p32(p + 12, len)
        b.p16(510, 0xAA55)
        dev.write(0, 1, b)
    }

    /** Looks through the first 64 MB for the beginning of a file system. */
    private fun search(): Long {
        val end = minOf(131072L, dev.sectors - 24)
        var s = 1L
        while (s < end) {
            val n = minOf(256L, end - s).toInt()
            val b = soft(s, n)
            for (i in 0 until n) {
                val o = i * SECTOR
                if (b.u16(o + 510) != 0xAA55) continue
                val at = s + i
                val sec = b.copyOfRange(o, o + SECTOR)
                if (sec.text(3, 8) == "EXFAT   ") {
                    val said = sec.u64(64)
                    for (c in listOf(said, at, at - 12)) if (c > 0 && c < dev.sectors - 24 && bootable(c)) return c
                } else if (sec.text(82, 5) == "FAT32" || Fat32.faults(sec, dev.sectors - at) == null) {
                    for (c in listOf(sec.u32(28), at, at - 6)) if (c > 0 && c < dev.sectors - 24 && bootable(c)) return c
                }
            }
            s += n
        }
        return 0
    }

    private fun bootable(at: Long): Boolean {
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
}
