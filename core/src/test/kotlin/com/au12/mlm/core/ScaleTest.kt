package com.au12.mlm.core

import org.junit.jupiter.api.parallel.Isolated
import kotlin.test.*

/** A card as large and as full as a real one, behind a reader as slow as a real one. The time is counted, not waited for. */
@Isolated // it needs most of the memory
class ScaleTest {
    class Slow(val base: Blocks) : Blocks {
        override val sectors get() = base.sectors; override val locked get() = base.locked
        var commands = 0L; var moved = 0L
        /** 1.5 ms for each command, 25 MB/s: a plain reader on a phone. */
        val seconds get() = commands * 0.0015 + moved * 512 / 25e6
        override fun read(lba: Long, count: Int, into: ByteArray, at: Int) { commands += (count + 127) / 128; moved += count; base.read(lba, count, into, at) }
        override fun write(lba: Long, count: Int, from: ByteArray, at: Int) { commands += (count + 127) / 128; moved += count; base.write(lba, count, from, at) }
        override fun flush() {}
    }
    @Test fun times() {
        val base = Practice.blank("exfat-128")
        val o0 = Overlay(base); val v0 = Opening(o0).volume as ExFat
        // 1500 raws of 30 MB, only their first and last sectors written
        val one = Practice.raw(Practice.picture("cat"), 300_000, java.util.Random(1))
        val big = one.copyOf()
        val head = v0.clusterBytes
        for (i in 0 until 1500) {
            val dir = v0.mkdirs("DCIM/%dCANON".format(100 + i / 500))
            val c = v0.allocate(230)
            // the last box, the picture itself, reaches to the end
            val b = big.copyOf(head * 3)
            var at = 0; while (b.text(at + 4, 4) != "mdat") { at += b.be32(at).toInt() }
            val size = 230L * v0.clusterBytes - 4000
            val n = size - at; for (k in 0..3) b.p8(at + k, (n shr (24 - 8 * k)).toInt() and 255)
            for (k in 0 until 3) o0.write(v0.lba(c[k]), v0.clusterSectors, b.copyOfRange(k * head, (k + 1) * head), 0)
            v0.attach(dir, "IMG_%04d.CR3".format(i), false, c, size)
        }
        Rig.eosr.install(v0); Flags.write(v0, Flags.State.START); v0.finish(); Rig.apply(o0, base)
        class R(val seconds: Double, val commands: Long, val up: Checkup)
        fun case(name: String, wish: Wish = Wish(), seen: Searched = Searched(), harm: (ExFat, Overlay) -> Unit): R {
            val card = Overlay(base); harm(Opening(card).volume as ExFat, card) // no copy: it is large
            val s = Slow(card); val t = System.nanoTime(); val log = ArrayList<String>()
            val trace = Trace({ (s.seconds * 1000).toLong() }) { l -> if (l.tag != "FOUND") log += "${Trace.stamp(l.ms)} ${l.tag} ${l.text} | ${l.tech}" }
            val c = Checkup(Cache(Watched(s, trace)), Rig.eosr, wish, seen, trace)
            println("%-28s %6.0f s on a reader, %5.1f s of thinking, %d commands, %d photos, unseen %s, spare %s, free %s, %s".format(name, s.seconds, (System.nanoTime() - t) / 1e9, s.commands, c.photos, Trace.size(c.unseen), Trace.size(c.spare), Trace.size(c.free), c.findings.map { it.id }))
            for (l in log.filter { "SCAN" !in it }.take(30)) println("      $l")
            log.filter { "SCAN" in it }.let { l -> if (l.isNotEmpty()) println("      ${l.size} times SCAN: ${l.first()} ... ${l.last()}") }
            return R(s.seconds, s.commands, c)
        }
        case("fine") { _, _ -> }.let { assertTrue(it.up.healthy); assertTrue(it.seconds < 10) }
        case("one folder's entry gone") { v, _ -> v.drop(v.find("DCIM/101CANON")!!, false) }.let { assertEquals(1500, it.up.photos); assertTrue(it.seconds < 30) }
        case("DCIM's entry gone") { v, _ -> v.drop(v.find("DCIM")!!, false) }.let { assertEquals(1500, it.up.photos); assertTrue(it.seconds < 40) }
        case("DCIM's entries wiped") { v, o -> for (d in v.list(v.find("DCIM")!!).nodes) o.write(v.lba(d.first), 256, ByteArray(256 * 512), 0) }.let { assertEquals(1500, it.up.photos); assertTrue(it.seconds < 60) }
        // what fsck.exfat -y leaves of a card whose table was damaged
        val cut = { v: ExFat, _: Overlay -> for (d in v.list(v.find("DCIM")!!).nodes) for (n in v.list(d).nodes) { val c = v.chain(n).clusters; for (x in c.drop(1)) v.mark(x, false); n.size = v.clusterBytes.toLong(); n.valid = n.size; v.link(c[0], END); v.update(n) }; v.finish() }
        case("Android cut every photo", harm = cut).let { assertFalse(it.up.needsSearch); assertTrue(it.up.findings.any { f -> f.id == "cut-photo" }); assertTrue(it.seconds < 60); val v = it.up.volume!!; assertTrue(v.list(v.find("DCIM/100CANON")!!).nodes.all { n -> v.chain(n).clusters.size == 230 }) }
        val bare = { v: ExFat, _: Overlay -> for (d in v.list(v.find("DCIM")!!).nodes) { for (n in v.list(d).nodes) v.drop(n); v.drop(d) }; v.finish() }
        case("formatted", harm = bare).let { assertEquals(0, it.up.photos); assertTrue(it.up.older > 100, "${it.up.older}"); assertTrue(it.seconds < 60) }
        case("formatted, and put back", Wish(search = Wish.ALL, deleted = true), harm = bare).let { assertEquals(1500, it.up.photos) }
        val wiped = { v: ExFat, o: Overlay -> o.write(v.lba(v.mapFirst), 240, ByteArray(240 * 512), 0) }
        case("the map wiped", harm = wiped).let { assertTrue(it.up.needsSearch); assertTrue(it.up.overlay.isClean); assertEquals(1500, it.up.photos); assertTrue(it.seconds < 40) }
        val seen = Searched()
        case("the map wiped, 10 GB", Wish(search = 10_000_000_000), seen, wiped).let { assertFalse(it.up.needsSearch); assertTrue(it.up.free in 9_500_000_000..12_000_000_000, "${it.up.free}"); assertTrue(it.seconds < 180) }
        case("the same again, all of it", Wish(search = Wish.ALL), seen, wiped).let { assertEquals(0, it.up.unseen); assertTrue(it.up.free > 80_000_000_000) }
        case("all of it seen before", Wish(search = Wish.ALL), seen, wiped).let { assertTrue(it.seconds < 40) }
        val full = { v: ExFat, o: Overlay -> o.write(v.lba(v.mapFirst), 240, ByteArray(240 * 512) { -1 }, 0) }
        case("the map full", harm = full).let { assertTrue(it.up.unseen > 80_000_000_000); assertTrue(it.seconds < 40) }
        val seen2 = Searched()
        case("the map full, searched", Wish(search = Wish.ALL), seen2, full).let { assertTrue(it.up.spare > 80_000_000_000) }
        case("the map full, freed", Wish(search = Wish.ALL, release = true), seen2, full).let { assertTrue(it.up.free > 80_000_000_000) }
    }
}
