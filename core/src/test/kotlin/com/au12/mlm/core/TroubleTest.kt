package com.au12.mlm.core

import java.io.File
import java.io.IOException
import java.util.Random
import kotlin.test.*

/** Readers that stop answering, cables that are pulled, somebody who presses Stop: at every moment, and never a wait without an end. */
class TroubleTest {
    /** A card with several things wrong, whose photos are known. */
    private val broken: MemoryBlocks by lazy {
        Practice.blank("fat32-1").also { c ->
            Practice.fill(c, 10, 3, 60_000)
            val o = Overlay(c); val v = Opening(o).volume!!; v.drop(v.find("DCIM/100CANON")!!, false); v.tidy = false; Rig.apply(o, c); c.write(0, 1, ByteArray(512))
        }
    }

    private class Run(val card: MemoryBlocks, val trace: Trace, val fake: FakeReader, val blocks: Watched, val clock: LongArray)
    private fun plug(card: MemoryBlocks, set: (FakeReader, Trace) -> Unit): Run {
        val clock = LongArray(1)
        val fake = FakeReader(card)
        val trace = Trace({ clock[0] })
        fake.waits = { clock[0] += it.toLong() }
        val b = Watched(Reader(fake).also { it.ready(0) }.card(0), trace)
        set(fake, trace)
        return Run(card, trace, fake, b, clock)
    }

    private fun commands(): Long { val r = plug(broken.copy()) { _, _ -> }; val at = r.fake.commands; Checkup(Cache(r.blocks), Rig.five, trace = r.trace); return r.fake.commands - at }

    /** The reader says nothing any more from some command on: the job ends within half a minute, and says so. */
    @Test fun deadReader() {
        val n = commands()
        for (k in 0 until n step maxOf(1, n / 60)) {
            val card = broken.copy(); val w = card.writes
            val r = plug(card) { f, _ -> f.deadAfter = f.commands + k }
            assertFailsWith<ReaderStuck>("after $k") { Checkup(Cache(r.blocks), Rig.five, trace = r.trace) }
            assertTrue(r.clock[0] < 30_000, "waited ${r.clock[0]} ms after $k commands")
            assertEquals(w, card.writes)
        }
    }

    /** The reader loses its way, and no reset helps: it is taken anew, and the check goes on as if nothing had been. */
    @Test fun sulkingReader() {
        val n = commands(); val good = Checkup(Cache(broken.copy()), Rig.five)
        for (k in 0 until n step maxOf(1, n / 60)) for (m in 0..2) {
            val card = broken.copy(); val w = card.writes
            val r = plug(card) { f, _ -> f.sulksAt = f.commands + k; f.mutters = m }
            val up = Checkup(Cache(r.blocks), Rig.five, trace = r.trace)
            assertEquals(good.photos, up.photos); assertEquals(good.findings.map { it.id }, up.findings.map { it.id }); assertEquals(1, r.fake.taken - (if (m > 0) m else 0), "after $k, $m")
            assertTrue(r.clock[0] + r.fake.rested < 30_000); assertEquals(w, card.writes)
        }
    }

    /** The same while the repair is being written: not one sector is wrong afterwards. */
    @Test fun sulkingWhileWriting() {
        for (k in 0 until 40) {
            val card = broken.copy(); val r = plug(card) { _, _ -> }
            val f = java.io.File.createTempFile("journal", ""); val j = Checkup(Cache(r.blocks), Rig.five).plan(f, "x")
            val same = java.io.File.createTempFile("journal", "").also { f.copyTo(it, true) }; val whole = broken.copy(); Journal.read(same)!!.write(whole)
            r.fake.sulksAt = r.fake.commands + k; r.fake.mutters = k % 3
            j.write(r.blocks); assertTrue(k > 20 || r.fake.taken > 0)
            for (s in whole.used + card.used) assertContentEquals(whole.read(s), card.read(s), "sector $s after $k")
        }
    }

    @Test fun pulledReader() {
        val n = commands()
        for (k in 0 until n step maxOf(1, n / 60)) {
            var left = k
            val r = plug(broken.copy()) { _, _ -> }
            val b = object : Blocks by r.blocks {
                override fun read(lba: Long, count: Int, into: ByteArray, at: Int) { if (left-- <= 0) r.fake.alive = false; r.blocks.read(lba, count, into, at) }
                override fun peek(lba: Long, count: Int, into: ByteArray, at: Int) = read(lba, count, into, at)
            }
            assertFailsWith<CardGone>("after $k") { Checkup(Cache(b), Rig.five, trace = r.trace) }
        }
    }

    @Test fun stopPressed() {
        val n = commands()
        for (k in 0 until n step maxOf(1, n / 60)) {
            var left = k
            val r = plug(broken.copy()) { _, _ -> }
            val b = object : Blocks by r.blocks {
                override fun read(lba: Long, count: Int, into: ByteArray, at: Int) { if (left-- <= 0) r.trace.stop(); r.blocks.read(lba, count, into, at) }
                override fun peek(lba: Long, count: Int, into: ByteArray, at: Int) = read(lba, count, into, at)
            }
            val before = r.fake.commands
            assertFailsWith<Stopped>("after $k") { Checkup(Cache(b), Rig.five, trace = r.trace) }
            assertTrue(r.fake.commands - before <= k + 1)
        }
    }

    /** A place in the card's lists can't be read, for once or for good: then nothing is changed. A photo's place doesn't matter. */
    @Test fun unreadPlaces() {
        for (blank in listOf("fat32-1", "exfat-8")) {
            val kit = if (blank == "fat32-1") Rig.five else Rig.eosr
            val card = Practice.blank(blank); Practice.fill(card, 12, 5, 60_000)
            run { val o = Overlay(card); val v = Opening(o).volume!!; kit.install(v); v.finish(); Rig.apply(o, card) }
            val v = Opening(Overlay(card)).volume!!
            val lists = HashSet<Long>()
            fun dirs(d: Node) { for (c in v.chain(d).clusters) for (s in 0 until minOf(3, v.clusterSectors)) lists += v.lba(c) + s; for (n in v.list(d).nodes) if (n.dir) dirs(n) }
            dirs(v.root)
            if (v is ExFat) { for (s in 0L until 4) { lists += v.lba(v.mapFirst) + s; lists += v.lba(v.capsFirst) + s }; for (s in 0L until 4) lists += v.start + card.read(v.start).u32(80) + s }
            lists += 0L; lists += v.start
            for (s in lists) {
                val c = card.copy(); c.bad += s
                val up = try { Checkup(c, kit) } catch (e: CardError) { throw AssertionError("$blank $s: " + e.stackTraceToString().lines().filter { "mlm" in it }.take(8)) }
                assertTrue(up.incomplete, "$blank, sector $s: ${up.findings.map { it.id }}"); assertTrue(up.overlay.isClean); assertFalse(up.healthy)
            }
            val photo = v.list(v.list(v.find("DCIM")!!).nodes.first { it.name != "CANONMSC" }).nodes.first()
            val c = card.copy(); c.bad += v.lba(photo.first) + 9
            val up = Checkup(c, kit); assertFalse(up.incomplete); assertEquals(listOf("flags"), up.findings.map { it.id })
        }
    }

    /** So many bad places that it makes no sense to go on. */
    @Test fun failingCard() {
        val card = broken.copy(); val v = Opening(Overlay(card)).volume!!
        for (s in v.start + 32 until v.start + 4000) card.bad += s
        assertFailsWith<Failing> { val t = Trace(); Checkup(Cache(Watched(card, t)), Rig.five, trace = t) }
    }

    /**
     * The map of used space is gone and so is the way to the photos. Whatever is chosen, and however little is searched,
     * nothing may be written over them.
     */
    @Test fun unknownPhotosStay() {
        val r = Random(11)
        val base = Practice.blank("exfat-128").also { Practice.fill(it, 60, 8, 150_000) }
        val v0 = Opening(Overlay(base)).volume as ExFat
        // some space that is used by nobody, but not blank, so that there is more to look at than a quick look takes
        val places = v0.list(v0.find("DCIM")!!).nodes.flatMap { v0.list(it).nodes }.filter { !it.dir }.associate { it.name to v0.chain(it).clusters }
        for (gone in listOf("map", "map+DCIM", "entry", "entry+DCIM", "map+DCIM+folders")) for (search in listOf(0L, 2_000_000_000L, Wish.ALL)) for (restore in listOf(true, false)) {
            if (search == Wish.ALL && gone != "map+DCIM") continue
            val card = base.copy()
            run {
                val o = Overlay(card); val v = Opening(o).volume as ExFat
                val dcim = v.find("DCIM")!!; val sub = v.list(dcim).nodes.map { it.first }
                if ("DCIM" in gone) v.drop(dcim, false)
                if ("folders" in gone) for (f in sub) o.write(v.lba(f), v.clusterSectors, ByteArray(v.clusterBytes))
                o.write(v.lba(v.mapFirst), v.clusterSectors, ByteArray(v.clusterBytes))
                if ("entry" in gone) { val s = v.lba(v.root.first); val b = o.read(s); for (i in 0 until 16) if (b.u8(i * 32) == 0x81) b.p8(i * 32, 1); o.write(s, 1, b) }
                Rig.apply(o, card)
            }
            val was = places.mapValues { (_, c) -> c.map { Rig.hash(card.read(v0.lba(it), v0.clusterSectors)) } }
            val up = Checkup(card, Rig.eosr, Wish(search = search, restore = restore))
            val name = "$gone, search $search, restore $restore: ${up.findings.map { it.id }}"
            if (search == 0L) assertTrue(up.needsSearch && up.overlay.isClean, name)
            else {
                assertFalse(up.needsSearch, name)
                Rig.apply(up.overlay, card)
                assertEquals("", Rig.fsck(card), name)
                assertEquals(Flags.State.START, Flags.read(Opening(Overlay(card)).volume!!), name)
                val v = Opening(Overlay(card)).volume!!
                for ((n, c) in places) for (x in c) assertTrue(v.used(x), "$name: $n's place is free")
                if (restore) assertEquals(60, Rig.photos(card).size, name)
            }
            for ((n, c) in places) assertEquals(was[n], c.map { Rig.hash(card.read(v0.lba(it), v0.clusterSectors)) }, "$name: $n was written over")
        }
    }

    /** Ten thousand photos without a folder. */
    @Test fun manyLost() {
        val card = Practice.blank("exfat-128")
        run {
            val o = Overlay(card); val v = Opening(o).volume!!
            val one = Practice.raw(Practice.picture("cat"), 3000, Random(1))
            for (k in 0 until 10_100) { val c = v.allocate(v.clustersFor(one.size.toLong())); v.dev.write(v.lba(c[0]), (one.size + 511) / 512, one.copyOf((one.size + 511) / 512 * 512)) }
            Rig.apply(o, card)
        }
        val quick = Checkup(card, null as Kit?)
        assertTrue(quick.unseen > 0); assertEquals(0, quick.photos)
        val all = Checkup(card, null as Kit?, Wish(search = Wish.ALL), quick.seen)
        assertEquals(10_100, all.photos); assertEquals(0, all.unseen)
        Rig.apply(all.overlay, card); assertEquals("", Rig.fsck(card))
    }
}
