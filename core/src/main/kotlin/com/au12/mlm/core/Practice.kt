package com.au12.mlm.core

import java.io.DataInputStream
import java.io.EOFException
import java.util.Random
import java.util.zip.GZIPInputStream

/** Cards that exist only in memory: the app's practice card, and what the tests damage. */
object Practice {
    val PICTURES = listOf("cat", "owl", "hall", "valley", "aurora", "coffee", "flowers", "bridge", "dunes", "rocket")

    /** A freshly formatted card, as a camera makes it. [name]: exfat-128, exfat-8, fat32-32, fat32-1. */
    fun blank(name: String): MemoryBlocks {
        DataInputStream(GZIPInputStream(Practice::class.java.getResourceAsStream("/blank-$name.gz")!!).buffered()).use { f ->
            val card = MemoryBlocks(f.readLong())
            val b = ByteArray(SECTOR)
            while (true) {
                val at = try { f.readLong() } catch (e: EOFException) { return card }
                f.readFully(b); card.write(at, 1, b)
            }
        }
    }

    fun picture(name: String): ByteArray = Practice::class.java.getResourceAsStream("/practice/$name.jpg")!!.use { it.readBytes() }

    private fun box(type: String, vararg parts: ByteArray): ByteArray {
        val n = 8 + parts.sumOf { it.size }
        val b = ByteArray(n)
        b[0] = (n ushr 24).toByte(); b[1] = (n ushr 16).toByte(); b[2] = (n ushr 8).toByte(); b[3] = n.toByte()
        b.putText(4, type)
        var o = 8; for (p in parts) { p.copyInto(b, o); o += p.size }
        return b
    }

    private fun words(tag: Int, text: String): ByteArray { // a small TIFF with one line of text
        val b = ByteArray(8 + 2 + 12 + 4 + text.length + 1)
        b.putText(0, "II"); b.p16(2, 42); b.p32(4, 8); b.p16(8, 1)
        b.p16(10, tag); b.p16(12, 2); b.p32(14, text.length + 1L); b.p32(18, 26)
        b.putText(26, text)
        return b
    }

    /** Looks like a raw from an EOS R from the outside: the same boxes, a small picture, and noise where the photo would be. */
    fun raw(thumb: ByteArray, size: Int, r: Random, model: String = "Canon EOS R"): ByteArray {
        val id = ByteArray(16).also { it[0] = 0x85.toByte(); it[1] = 0xC0.toByte() }
        val small = ByteArray(16).also { it[4] = 1; it[5] = 0x40; it[6] = 0; it[7] = 0xD5.toByte(); it[10] = (thumb.size shr 8).toByte(); it[11] = thumb.size.toByte(); it[13] = 1 } + thumb
        val head = box("ftyp", "crx ".toByteArray(), ByteArray(4) { if (it == 3) 1 else 0 }, "crx isom".toByteArray()) +
            box("moov", box("uuid", id, box("CMT1", words(0x110, model)), box("CMT3", words(7, "Firmware Version 1.8.0")), box("THMB", small)))
        return head + box("mdat", ByteArray((size - head.size - 8).coerceAtLeast(16)).also { r.nextBytes(it) })
    }

    /** A module that asks for [wants] and has [has], as a compiler makes it, but without any program in it. */
    fun module(vararg wants: String, has: String? = null): ByteArray {
        val names = StringBuilder("\u0000"); val at = (wants.toList() + listOfNotNull(has)).map { n -> names.length.also { names.append(n).append('\u0000') } }
        val b = ByteArray(52 + 3 * 40 + (at.size + 1) * 16 + names.length)
        b.p8(0, 0x7F); b.putText(1, "ELF"); b.p8(4, 1); b.p8(5, 1); b.p16(16, 1); b.p16(18, 40); b.p32(32, 52); b.p16(46, 40); b.p16(48, 3)
        val syms = 52 + 120; val text = syms + (at.size + 1) * 16
        b.p32(92 + 4, 2); b.p32(92 + 16, syms.toLong()); b.p32(92 + 20, (at.size + 1) * 16L); b.p32(92 + 24, 2)
        b.p32(132 + 4, 3); b.p32(132 + 16, text.toLong()); b.p32(132 + 20, names.length.toLong())
        at.forEachIndexed { i, n -> val o = syms + (i + 1) * 16; b.p32(o, n.toLong()); b.p8(o + 12, 0x10); b.p16(o + 14, if (i < wants.size) 0 else 1) }
        b.putText(text, names.toString()); return b
    }

    /** What the practice card has in place of Magic Lantern: files of the same names, with nothing in them that a camera could run. */
    fun build(): ByteArray {
        val o = java.io.ByteArrayOutputStream(); val r = Random(7)
        java.util.zip.ZipOutputStream(o).use { z ->
            fun put(p: String, b: ByteArray) { z.putNextEntry(java.util.zip.ZipEntry(p)); z.write(b); z.closeEntry() }
            put("autoexec.bin", "This is for the practice card of Magic Lantern Mobile. It isn't Magic Lantern, and no camera can run it.\n".toByteArray() + ByteArray(180_000).also { r.nextBytes(it) })
            put("ML/README", "The files on the practice card are only there to try the app with.\n".toByteArray())
            put("ML/fonts/practice.rbf", ByteArray(4_000) { 7 })
            put("ML/modules/practice.sym", "00001000 printf\n00001010 msleep\n".toByteArray())
            for (m in listOf("adv_int", "arkanoid", "bench", "deflick", "doom", "dual_iso", "ettr", "file_man", "lua", "mlv_lite", "mlv_play", "mlv_snd", "silent")) put("ML/modules/$m.mo", module("printf", has = if (m == "mlv_lite") "mlv_start" else null) + ByteArray(20_000 + r.nextInt(60_000)))
            for (i in 1..40) put("ML/data/PART%02d.BIN".format(i), ByteArray(4000 + r.nextInt(9000)).also { r.nextBytes(it) })
        }
        return o.toByteArray()
    }

    /** The photos of [card], in folders like a camera's. */
    fun fill(card: Blocks, count: Int, seed: Long = 1, size: Int = 400_000, model: String = "Canon EOS R") {
        val r = Random(seed)
        val o = Overlay(card)
        val v = Opening(o).volume!!
        val pics = PICTURES.map { picture(it) }
        v.mkdirs("DCIM/100CANON"); v.mkdirs("DCIM/CANONMSC"); v.mkdirs("MISC")
        for (i in 0 until count) {
            val name = if (i % 7 == 6) "IMG_%04d.JPG" else "IMG_%04d.CR3"
            v.write("DCIM/${100 + i / 60}CANON/" + name.format(1700 + i), if (i % 7 == 6) jpeg(pics[i % pics.size], size / 3 + r.nextInt(size / 3), r) else raw(pics[i % pics.size], size / 2 + r.nextInt(size), r, model))
        }
        v.finish()
        for (c in o.changes()) card.write(c.lba, c.count, c.data)
    }

    /** A JPEG that is [size] long, with noise in a part that no one looks at. */
    private fun jpeg(pic: ByteArray, size: Int, r: Random): ByteArray {
        var out = pic.copyOf(2)
        while (out.size + pic.size + 60010 < size) out += byteArrayOf(-1, 0xEF.toByte(), 0xEA.toByte(), 0x62) + ByteArray(60000).also { r.nextBytes(it) }
        return out + pic.copyOfRange(2, pic.size)
    }

    /** The app's practice card: Magic Lantern on it, and the troubles that a phone can cause. */
    fun card(kit: Kit, broken: Boolean, model: String = "Canon EOS R"): MemoryBlocks {
        val card = blank("exfat-128")
        fill(card, 24, size = 300_000, model = model)
        val o = Overlay(card)
        val v = Opening(o).volume as ExFat
        kit.install(v)
        Flags.write(v, Flags.State.START)
        if (model != "Canon EOS R") { // something to look at
            v.write("ML/LOGS/PRACTICE.LOG", "This log isn't real. A module could write one like it.\n\n   120 ms  loaded, 6 modules found\n   384 ms  waiting for a button\n  2140 ms  button 0x55, value -1\n  2141 ms  exposure -0.3 set\n  9800 ms  error: no answer from the lens, trying again\n 10020 ms  lens answers\n".toByteArray())
            v.write("ML/LOGS/CRASH00.LOG", "ASSERT: FALSE\nat ./practice.c:12, task practice\n\nThis crash never happened. A real one looks much the same.\n".toByteArray())
        }
        v.finish()
        if (broken) {
            v.mkdirs("Android/data"); v.mkdirs("LOST.DIR")
            v.write("ML/modules/${if ("filmback" in kit.modules) "filmback" else "lua"}.mo", ByteArray(4096))
            val dir = v.find("DCIM/100CANON")!!
            val lost = v.list(dir).nodes.takeLast(3)
            for (n in lost) v.drop(n, free = false)
            // the card was never put away. For the tests the sum over the first sectors is wrong, too: with that the app changes nothing before a repair, and whoever practices would meet it at the first switch
            val b = v.dev.read(v.start, 12); if (model == "Canon EOS R") b.p8(11 * SECTOR + 40, 1); b.p16(106, 2); v.dev.write(v.start, 12, b)
        }
        for (c in o.changes()) card.write(c.lba, c.count, c.data)
        return card
    }
}
