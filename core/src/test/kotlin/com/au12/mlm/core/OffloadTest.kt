package com.au12.mlm.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.util.Random
import kotlin.test.*

/** Copying photos off a card, with everything that can go wrong on the way. */
class OffloadTest {
    /** A phone. [flip]: how many of the next copies it damages. */
    private class Phone(var room: Long = 1L shl 40, var flip: Int = 0) : Place {
        val files = LinkedHashMap<String, ByteArray>(); var open = 0
        override fun free() = room - files.values.sumOf { it.size.toLong() }
        override fun create(name: String, time: Long, size: Long, set: String?): Place.Copy { open++; return object : Place.Copy {
            var b = ByteArray(0)
            override fun write(): OutputStream = object : ByteArrayOutputStream() { override fun close() { b = toByteArray(); if (flip > 0 && b.isNotEmpty()) { flip--; b[b.size / 2] = (b[b.size / 2] + 1).toByte() } } }
            override fun read() = ByteArrayInputStream(b)
            override fun finish(damaged: Boolean): String { open--; val d = listOfNotNull(if (damaged) "damaged" else null, set).joinToString("/"); var n = "$d/$name"; while (n in files) n += "+"; files[n] = b; return n }
            override fun drop() { open-- }
        } }
        override fun like(name: String, size: Long) = files.filter { (k, v) -> !k.startsWith("damaged/") && k.substringAfterLast('/').trimEnd('+') == name && v.size.toLong() == size }.keys.toList()
        override fun open(id: String) = files[id]?.let { ByteArrayInputStream(it) }
    }
    /** Now and then it says something else. */
    private class Liar(private val b: Blocks) : Blocks by b { var lies = 0; var after = 0L; var from = 0L
        override fun read(lba: Long, count: Int, into: ByteArray, at: Int) { b.read(lba, count, into, at); if (lies > 0 && count > 8 && lba >= from && after-- <= 0) { lies--; into[at + 700] = (into[at + 700] + 1 + lies % 100).toByte() } } }

    private val card = Practice.blank("exfat-128").also { Practice.fill(it, 14, size = 500_000) }
    private val truth = Opening(Overlay(card)).volume!!.let { v -> v.list(v.find("DCIM")!!).nodes.flatMap { v.list(it).nodes }.associate { it.path to v.bytes(it) } }
    private inner class Rig2(c: Blocks = card, val phone: Phone = Phone()) {
        val watched = Watched(c, Trace()); val cache = Cache(watched); val v = Opening(Overlay(cache)).volume!!
        val lines = ArrayList<String>()
        val job = Offload(phone, Trace { lines += it.tag }, { p -> v.source(v.find(p)!!) }) { watched.forgive(); cache.drop() }
        fun items(vararg p: String) = p.map { v.find(it)!!.let { n -> Offload.Item(it, n.size, n.time) } }
        fun all() = items(*truth.keys.toTypedArray())
    }

    @Test fun everythingIsRight() {
        val r = Rig2(); val before = card.writes; val all = r.all(); r.job.begin(all.sumOf { it.size * 2 })
        for (i in all) assertTrue(r.job.copy(listOf(i)).single().let { it is Offload.End.Safe && it.twice && !it.had })
        assertEquals(truth.size, r.phone.files.size); assertEquals(0, r.phone.open); assertEquals(before, card.writes)
        for ((p, b) in truth) assertContentEquals(b, r.phone.files["/" + p.substringAfterLast('/')])
        // a second time, without a list of what was copied: nothing is there twice
        for (i in all) assertTrue(r.job.copy(listOf(i)).single().let { it is Offload.End.Safe && it.had })
        assertEquals(truth.size, r.phone.files.size)
    }

    @Test fun aBadPlaceIsNamedAndNeverCounted() {
        val p = truth.keys.first { it.endsWith("CR3") }; val r = Rig2(); val at = r.v.lba(r.v.chain(r.v.find(p)!!).clusters[1]) + 9
        card.bad += at; card.bad += at + 1
        val e = r.job.copy(r.items(p)).single()
        assertTrue(e is Offload.End.Damaged && e.id.startsWith("damaged/"), "$e"); assertTrue("2 places" in e.why, e.why)
        // all but the two places is there
        val got = r.phone.files.getValue(e.id); val real = truth.getValue(p); assertEquals(real.size, got.size); assertTrue(got.indices.count { got[it] != real[it] } <= 1024)
        // the reader finds them after all
        card.bad.clear(); assertTrue(r.job.copy(r.items(p)).single() is Offload.End.Safe)
    }

    /** Whatever was damaged at the first try is damaged at the second one, although the phone has the same already. */
    @Test fun damagedStaysDamaged() {
        val p = truth.keys.first { it.endsWith("CR3") }; val c = card.copy(); val at = Opening(Overlay(c)).volume!!.let { it.lba(it.find(p)!!.first) }
        val b = c.read(at); for (i in 0 until 64) b.p8(i, 0xAA); c.write(at, 1, b)
        val r = Rig2(c); for (i in 0..2) assertTrue(r.job.copy(r.items(p)).single() is Offload.End.Damaged)
        r.phone.files["/" + p.substringAfterLast('/')] = r.phone.files.values.first(); assertTrue(r.job.copy(r.items(p)).single() is Offload.End.Damaged)
    }

    /** Hundreds of bad places in one file: that one is damaged, and the others are copied all the same. */
    @Test fun oneRottenFile() {
        val c = card.copy(); val all = truth.keys.toList(); val v = Opening(Overlay(c)).volume!!
        for (x in v.chain(v.find(all[1])!!).clusters) for (s in 0 until v.clusterSectors) c.bad += v.lba(x) + s
        val r = Rig2(c); val e = all.map { r.job.copy(r.items(it)).single() }
        assertTrue(e[1] is Offload.End.Damaged, "${e[1]}"); assertEquals(all.size - 1, e.count { it is Offload.End.Safe }); assertEquals(0, r.phone.open)
    }

    @Test fun wrongDataOnceIsCaught() {
        for (lie in listOf(0L, 3L)) { val l = Liar(card); val r = Rig2(l); val p = truth.keys.first(); l.from = r.v.lba(r.v.find(p)!!.first); l.after = lie; l.lies = 1
            assertTrue(r.job.copy(r.items(p)).single() is Offload.End.Safe); assertContentEquals(truth[p], r.phone.files.values.single()); assertTrue("WARN" in r.lines, "$lie ${l.lies} ${r.lines}") }
        // a reader that never says the same
        val l = Liar(card); val r = Rig2(l); l.from = r.v.lba(r.v.find(truth.keys.first())!!.first); l.lies = 1000; assertTrue(r.job.copy(r.items(truth.keys.first())).single() is Offload.End.Damaged)
    }

    @Test fun aPhoneThatDoesntKeepIt() {
        val once = Rig2(phone = Phone(flip = 1)); assertTrue(once.job.copy(once.items(truth.keys.first())).single() is Offload.End.Safe); assertContentEquals(truth.values.first(), once.phone.files.values.single())
        val never = Rig2(phone = Phone(flip = 99)); assertTrue(never.job.copy(never.items(truth.keys.first())).single() is Offload.End.Failed); assertEquals(0, never.phone.files.size); assertEquals(0, never.phone.open)
    }

    @Test fun aFullPhone() {
        val r = Rig2(phone = Phone(room = Offload.RESERVE + truth.values.first().size - 1L))
        try { r.job.copy(r.items(truth.keys.first())); fail("") } catch (e: Offload.Full) { assertTrue("free" in e.message!!, e.message) }
        assertEquals(0, r.phone.files.size); assertEquals(0, r.phone.open)
    }

    /** The parts of a clip stay together, whatever is on the phone already, and count only if all of them are good. */
    @Test fun aClipIsWholeOrNothing() {
        val o = Overlay(card); val w = Opening(o).volume!!; val rnd = Random(5)
        for (e in listOf("MLV", "M00", "M01")) w.write("DCIM/100CANON/M30-1200.$e", "MLVI".toByteArray() + ByteArray(700_000).also { rnd.nextBytes(it) })
        w.finish(); Rig.apply(o, card)
        val names = arrayOf("DCIM/100CANON/M30-1200.MLV", "DCIM/100CANON/M30-1200.M00", "DCIM/100CANON/M30-1200.M01")
        assertEquals(listOf(names.toList()), Photos.shots(names.toList()).map { l -> names.filter { it in l } })
        val r = Rig2(); r.phone.files["/M30-1200.M00"] = ByteArray(5)
        val ok = r.job.copy(r.items(*names), "M30-1200"); assertTrue(ok.all { it is Offload.End.Safe }); assertEquals(3, r.phone.files.keys.count { it.startsWith("M30-1200/") && !it.endsWith("+") })
        // one part of it is damaged
        val s = Rig2(); card.bad += s.v.lba(s.v.find(names[1])!!.first) + 500
        val e = s.job.copy(s.items(*names), "M30-1200"); assertEquals(1, e.count { it is Offload.End.Damaged }); assertTrue(s.phone.files.keys.all { it.startsWith("damaged/M30-1200/") })
        card.bad.clear()
        // the cable comes out in the last part: nothing of it stays
        val t = Rig2(object : Blocks by card { override fun read(lba: Long, count: Int, into: ByteArray, at: Int) { if (t0 != 0L && lba >= t0) throw CardGone(); card.read(lba, count, into, at) } })
        t0 = t.v.lba(t.v.find(names[2])!!.first) + 600
        try { t.job.copy(t.items(*names), "M30-1200"); fail("") } catch (_: CardGone) {}
        assertEquals(0, t.phone.files.size); assertEquals(0, t.phone.open); t0 = 0
        val again = t.job.copy(t.items(*names), "M30-1200"); assertTrue(again.all { it is Offload.End.Safe }); assertEquals(3, t.phone.files.size)
    }
    private var t0 = 0L

    /** Photos whose place the camera or a phone has overwritten can be read, twice the same, and are lost all the same. */
    @Test fun whatIsntAPhoto() {
        val p = truth.keys.first { it.endsWith("CR3") }; val a = Rig2(); card.write(a.v.lba(a.v.find(p)!!.first), 8, ByteArray(4096))
        val r = Rig2(); val e = r.job.copy(r.items(p)).single(); assertTrue(e is Offload.End.Damaged && "begin" in e.why)
    }

    @Test fun theListKnowsWhatIsGone() {
        val f = File.createTempFile("copies", ".txt").also { it.delete() }; val r = Rig2(); val c = Copies(f)
        val all = r.all().take(4); for (i in all) c.add(r.job.copy(listOf(i), twice = i !== all[0]).single() as Offload.End.Safe)
        val now = r.phone.files.mapValues { it.value.size.toLong() }.toMutableMap()
        val d = Copies(f); assertEquals(all.map { it.key }.toSet(), d.there(now).keys); assertEquals(3, d.there(now).values.count { it.twice })
        now.remove(now.keys.first()); now[now.keys.first()] = 5; assertEquals(2, d.there(now).size); f.delete()
    }

    @Test fun counting() {
        val l = listOf("DCIM/100/IMG_1.CR3", "DCIM/100/IMG_1.JPG", "DCIM/100/IMG_2.CR3", "DCIM/101/IMG_1.CR3", "DCIM/100/M1.MLV", "DCIM/100/M1.M00")
        val s = Photos.shots(l); assertEquals(4, s.size); assertEquals(listOf("DCIM/100/IMG_1.JPG", "DCIM/100/IMG_1.CR3"), s[0]); assertEquals("DCIM/100/M1.MLV", s.last()[0])
    }
}
