package com.au12.mlm.core

import java.io.File
import java.util.Random
import kotlin.test.*

class ReaderTest {
    private fun ready(): MemoryBlocks = Practice.blank("fat32-1").also { Practice.fill(it, 10, 3, 100_000) }

    @Test fun reads() {
        val card = ready()
        val rd = Reader(FakeReader(card))
        assertTrue(rd.ready(0)); assertEquals("Fake    Reader", rd.name())
        val c = rd.card(0)
        assertEquals(card.sectors, c.sectors); assertFalse(c.locked)
        assertEquals(10, Checkup(Cache(c), Rig.five).photos)
        assertFalse(Reader(FakeReader(null)).ready(0))
        card.locked = true
        val l = Reader(FakeReader(card)).also { it.ready(0) }.card(0)
        assertTrue(l.locked); assertFailsWith<CardError> { l.write(9, 1, ByteArray(512)) }
    }

    /** A worn sector is an error for that sector, not for the reader. */
    @Test fun badSector() {
        val card = ready(); card.bad += 5000L
        val c = Reader(FakeReader(card)).also { it.ready(0) }.card(0)
        assertFailsWith<CardError> { c.read(5000) }
        c.read(5001); Cache(c).read(4999)
        assertFailsWith<CardError> { Cache(c).read(5000) }
    }

    /** A reader that stops, muddles and forgets every few commands still gives the right result. */
    @Test fun clumsyReader() {
        for (seed in 1..12L) {
            val card = ready(); val was = Rig.photos(card)
            val f = FakeReader(card, Random(seed), 40)
            val c = Reader(f).also { it.ready(0) }.card(0)
            val cache = Cache(c)
            val up = Checkup(cache, Rig.five)
            up.plan(File.createTempFile("journal", ""), "x").write(cache, { cache.drop() })
            assertEquals("", Rig.fsck(card)); assertEquals(was, Rig.photos(card)); assertTrue(Checkup(card, Rig.five).healthy)
            assertTrue(f.resets > 0)
        }
    }

    /** The cable is pulled in the middle of writing, at many moments. The next time, the rest is written, or all is undone. */
    @Test fun pulledCable() {
        val broken = ready().also { c ->
            val o = Overlay(c); val v = Opening(o).volume!!; v.drop(v.find("DCIM/100CANON")!!, false); v.tidy = false; Rig.apply(o, c); c.write(0, 1, ByteArray(512))
        }
        val whole = broken.copy()
        val up = Checkup(whole, Rig.five)
        val all = up.changes.sumOf { it.count }
        val r = Random(4)
        for (k in 0 until 60) {
            val card = broken.copy()
            val f = File.createTempFile("journal", "")
            val j = Checkup(card, Rig.five).plan(f, "x")
            card.pullAfter = 1 + r.nextInt(all - 1).toLong()
            val pipe = FakeReader(card)
            assertFailsWith<CardGone> { j.write(Reader(pipe).also { it.ready(0) }.card(0)) }
            card.pullAfter = -1
            val again = Journal.read(f)!!
            assertEquals(Journal.State.WRITING, again.state)
            assertTrue(again.match(card) != Journal.Match.OTHER)
            assertEquals(Journal.Match.OTHER, again.match(Practice.blank("fat32-1")))
            if (k % 2 == 0) { again.write(card); assertEquals("", Rig.fsck(card)); assertTrue(Checkup(card, Rig.five).healthy); assertEquals(10, Rig.photos(card).size) }
            else { again.undo(card); for (s in broken.used + card.used) assertContentEquals(broken.read(s), card.read(s)) }
        }
    }

    /** A card that takes no more writing says so, and is left as it was. */
    @Test fun wornOut() {
        val card = ready()
        val dead = object : Blocks by card { override fun write(lba: Long, count: Int, from: ByteArray, at: Int) { if (lba > 9000) card.write(lba, count, from, at) } }
        val was = card.copy()
        val e = assertFailsWith<CardError> { Checkup(dead, Rig.five).plan(File.createTempFile("journal", ""), "x").write(dead) }
        println(e.message)
        for (s in was.used + card.used) assertContentEquals(was.read(s), card.read(s))
    }

    /** A phone has made the card its own storage: the photos can still be found, one by one. */
    @Test fun rescue() {
        val card = Practice.blank("exfat-8"); Practice.fill(card, 40, 9, 150_000)
        val was = Rig.photos(card)
        // a new partition table of Android's, and new file systems over the old beginning
        val gpt = ByteArray(512); gpt.putText(0, "EFI PART"); gpt.p64(72, 2); card.write(1, 1, gpt)
        val e = ByteArray(512); e.p32(0, 1); "android_expand".forEachIndexed { i, ch -> e.p16(56 + i * 2, ch.code) }; card.write(2, 1, e)
        val m = ByteArray(512); m.p8(450, 0xEE); m.p32(454, 1); m.p16(510, 0xAA55); card.write(0, 1, m)
        for (s in 32768L until 33800L) card.write(s, 1, ByteArray(512) { 7 })
        val o = Opening(Overlay(card)); assertTrue(o.adopted); assertNull(o.volume)
        val hits = ArrayList<String>()
        val res = Rescue(card)
        res.search(found = { h -> val out = java.io.ByteArrayOutputStream(); var a = 0L; while (a < h.size) { val b = res.source(h.at).get(a, minOf(65536, (h.size - a).toInt())); out.write(b); a += b.size }; hits += Rig.hash(out.toByteArray()) })
        assertEquals(was.keys, hits.toSet())
        assertTrue(Opening(Overlay(MemoryBlocks(4_000_000))).empty)
    }
}
