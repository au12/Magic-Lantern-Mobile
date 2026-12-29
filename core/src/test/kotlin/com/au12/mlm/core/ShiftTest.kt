package com.au12.mlm.core

import java.io.File
import java.io.RandomAccessFile
import kotlin.test.*

/** Adam's card of 2026-12-28: 32 GB, FAT32 from 8192, with a copy of its first sector in the wrong place. */
class ShiftTest {
    private val heap = 24576L
    private fun card(photos: Int): MemoryBlocks {
        val f = File.createTempFile("card", ".img"); val card = MemoryBlocks(62333952)
        try {
            RandomAccessFile(f, "rw").use { it.setLength(62325760L * SECTOR) }
            val p = ProcessBuilder("mkfs.fat", "-a", "-F", "32", "-s", "64", "-R", "1170", "-h", "8192", "-n", "EOS_DIGITAL", f.path).redirectErrorStream(true).start(); val out = p.inputStream.bufferedReader().readText(); assertEquals(0, p.waitFor(), out)
            RandomAccessFile(f, "r").use { r -> val b = ByteArray(SECTOR); for (s in 0L until 20000) { r.seek(s * SECTOR); r.readFully(b); if (b.any { it != 0.toByte() }) card.write(8192 + s, 1, b) } }
        } finally { f.delete() }
        val t = ByteArray(SECTOR); t.p8(450, 0x0C); t.p32(454, 8192); t.p32(458, 62325760); t.p16(510, 0xAA55); card.write(0, 1, t)
        assertEquals(heap, Opening(Overlay(card)).volume!!.heap)
        Practice.fill(card, photos, 5, 3_000_000)
        return card
    }

    @Test fun moved() {
        val card = card(30); val was = Rig.photos(card)
        val b = card.read(8192); val r = java.util.Random(1); val junk = { ByteArray(SECTOR).also { r.nextBytes(it) } }
        card.write(8193, 1, b); card.write(8192, 1, junk()); card.write(8198, 1, junk()); card.write(0, 1, junk())
        val up = Checkup(card, Rig.eosr, trace = Trace { l -> println("${l.tag} ${l.text} | ${l.tech}") })
        println("start ${up.volume?.start}, heap ${up.volume?.heap}, photos ${up.photos} of ${was.size}")
        System.getProperty("mlm.dump")?.let { to -> // for tools/test-rescue.sh: the card as the app 0.2.0 left it
            File("$to.txt").writeText(was.map { "${it.key} ${it.value.substringAfterLast('/')}" }.sorted().joinToString("\n", postfix = "\n"))
            val j = File.createTempFile("journal", ""); up.plan(j, "x").write(card)
            RandomAccessFile(to, "rw").use { f -> f.setLength(card.sectors * SECTOR); for (s in card.used) { f.seek(s * SECTOR); f.write(card.read(s)) } }
        }
        assertEquals(8192, up.volume?.start); assertEquals(was.size, up.photos)
    }

    /** The first sector lies about where the tables are. Everything would be read a little beside itself. */
    @Test fun strange() {
        val card = card(30)
        for (at in listOf(8192L, 8198L)) { val b = card.read(at); b.p16(14, 1165); card.write(at, 1, b) }
        val up = Checkup(card, Rig.eosr)
        assertTrue(up.strange || up.photos == 30, "photos ${up.photos}, ${up.findings.map { it.id }}")
        if (up.strange) { assertTrue(up.overlay.isClean); assertFalse(up.healthy); assertEquals(listOf("strange"), up.findings.map { it.id }.filter { it == "strange" }) }
    }

    /** The app 0.2.0 took the copy for the first sector's copy, and put its things on the card five sectors beside. */
    @Test fun mendedWrongly() {
        val card = card(30); val was = Rig.photos(card)
        val b = card.read(8192); val r = java.util.Random(2); val junk = { ByteArray(SECTOR).also { r.nextBytes(it) } }
        card.write(8192, 1, junk()); card.write(8198, 1, junk())
        card.write(8187, 1, b); card.write(8193, 1, b)
        val t = card.read(0); t.p32(454, 8187); card.write(0, 1, t)
        val o = Overlay(card); val v = Opening(o).volume!!; assertEquals(8187, v.start)
        for (n in 0 until 8) if (n < 2) o.write(v.lba(v.root.first) + n, 1, ByteArray(SECTOR))
        Rig.eosr.install(v); Flags.write(v, Flags.State.START); v.finish(); Rig.apply(o, card)
        val damaged = card.copy()
        // a photo taken since then: both can't be right
        val both = card.copy(); val o2 = Overlay(both); val v2 = Opening(o2).volume!!; v2.write("DCIM/100CANON/IMG_9999.JPG", ByteArray(9000) { if (it < 3) byteArrayOf(-1, -40, -1)[it] else 1 }); v2.finish(); Rig.apply(o2, both)
        val two = Checkup(both, Rig.eosr); assertEquals(8187, two.volume?.start); assertTrue(two.findings.any { it.id == "two" && !it.fixed }); assertFalse(two.healthy)
        val up = Checkup(card, Rig.eosr)
        assertEquals(8192, up.volume?.start); assertTrue(up.findings.any { it.id == "beside" }); assertEquals(was.size, up.photos)
        val f = File.createTempFile("journal", ""); up.plan(f, "x").write(card)
        assertEquals("", Rig.fsck(card))
        assertEquals(was.keys, Rig.photos(card).keys)
        val again = Checkup(card, Rig.eosr); assertTrue(again.healthy, again.findings.map { it.id }.toString())
        Journal.read(f)!!.undo(card); f.delete()
        for (s in damaged.used + card.used) assertContentEquals(damaged.read(s), card.read(s))
    }

    /** An empty card with something old on it stays as it is. */
    @Test fun emptyCard() {
        val card = card(0)
        val up = Checkup(card, Rig.eosr); assertEquals(8192, up.volume?.start); assertTrue(up.findings.none { it.id == "beside" || it.id == "strange" })
    }
}
