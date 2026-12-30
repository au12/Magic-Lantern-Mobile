package com.au12.mlm.core

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files as Disk
import java.util.Random
import kotlin.test.*

/** What came with 1.2: one module for another, the search for a bad one, logs side by side, a test of the card, and films. */
class ToolsTest {
    private val quiet = Wish(restore = false, phone = false, install = false, flags = false)
    private fun vol(c: Blocks) = Opening(Overlay(c)).volume!!
    private fun raw(card: MemoryBlocks, what: (Volume) -> Unit) { val o = Overlay(card); val v = Opening(o).volume!!; what(v); v.finish(); Rig.apply(o, card) }
    private fun change(card: MemoryBlocks, what: (Volume) -> Unit) { val up = Checkup(card, null as Kit?, quiet, change = what); assertTrue(up.changed, up.findings.map { it.id }.toString()); Rig.apply(up.overlay, card); assertEquals("", Rig.fsck(card)) }
    private fun card(blank: String, k: Kit?): MemoryBlocks { val c = Practice.blank(blank); Practice.fill(c, 4, 4, 50_000); if (k != null) Rig.apply(Checkup(c, k).overlay, c); return c }
    private fun on(v: Volume) = Modules(v).list().filter { it.on }.map { it.name }.toSet()
    private fun dir() = Disk.createTempDirectory("tools").toFile()

    @Test fun notes() {
        for ((p, b) in Rig.eosr.files) if (p.endsWith(".mo")) {
            val n = Notes.of(b); assertNotNull(n.name, p); if (p.endsWith("filmback.mo")) assertEquals("0.1.0", n.line) else assertTrue(Regex("\\d{4}-\\d\\d-\\d\\d.*").matches(n.built!!), "$p: ${n.built}"); assertTrue(n.line.isNotEmpty())
            for (r in 1..40) { val x = b.copyOf(); val rnd = Random(r.toLong()); repeat(30) { x.p8(52 + rnd.nextInt(x.size - 52), rnd.nextInt(256)) }; repeat(6) { x.p8(rnd.nextInt(52), rnd.nextInt(256)) }; Notes.of(x); Notes.of(b.copyOf(rnd.nextInt(b.size))) }
        }
        assertEquals("", Notes.of(LibraryTest.module("a")).line); assertEquals("", Notes.of(ByteArray(3)).line)
        val k = Kept(dir()); for (i in 1..8) k.keep("lua", ByteArray(100) { i.toByte() }, 1000L + i); k.keep("lua", ByteArray(100) { 5 }, 2000)
        assertEquals(listOf(2000L, 1008L, 1007L, 1006L, 1004L), k.list("lua").map { it.time }); assertEquals(5, k.list().size); assertEquals(5, k.find(k.list("lua")[0].id)!!.file.readBytes()[0]); k.keep("../x", ByteArray(3), 5); assertEquals(5, k.list().size)
    }

    /** Another version of a module that belongs to the build stays, whatever is repaired later. */
    @Test fun swapped() {
        for ((blank, hand) in listOf("exfat-128" to false, "exfat-8" to true, "fat32-32" to false, "fat32-1" to true)) {
            val k = Rig.eosr; val c = card(blank, if (hand) null else k)
            if (hand) raw(c) { v -> k.install(v); Flags.write(v, Flags.State.START); v.drop(v.find("ML/modules/bench.mo")!!) }
            val was = Rig.photos(c); val old = vol(c).let { v -> v.bytes(v.find("ML/modules/lua.mo")!!) }; val state = on(vol(c)); val new = LibraryTest.module("printf") + ByteArray(5000)
            change(c) { OnCard.swap(it, "lua", new, k) }; assertEquals(state, on(vol(c)))
            fun now() = vol(c).let { v -> v.bytes(v.find("ML/modules/lua.mo")!!) }
            assertContentEquals(new, now()); assertNotNull(OnCard.installed(vol(c)))
            // the check leaves it alone, and still puts back what is missing or damaged
            raw(c) { v -> v.write("ML/modules/adv_int.mo", ByteArray(700)); v.find("ML/fonts")!!.let { d -> v.drop(v.list(d).nodes.first { it.name.endsWith("rbf", true) }) } }
            val up = Checkup(c, k); assertTrue(up.issues.any { it.id == "ml-other" } && up.issues.any { it.id == "ml-missing" }); assertFalse("lua" in up.issues.joinToString { it.detail }); Rig.apply(up.overlay, c)
            assertContentEquals(new, now()); assertTrue(Checkup(c, k).healthy, Checkup(c, k).findings.joinToString { it.what }); assertEquals("", Rig.fsck(c))
            // back to the one of the build: it is looked after again
            change(c) { OnCard.swap(it, "lua", old, k) }; raw(c) { v -> v.write("ML/modules/lua.mo", ByteArray(700)) }
            Rig.apply(Checkup(c, k).overlay, c); assertContentEquals(old, now()); assertEquals(was, Rig.photos(c))
            // and chosen anew, all of it is the build's
            change(c) { OnCard.swap(it, "lua", new, k) }; Rig.apply(Checkup(c, k, Wish(replace = true)).overlay, c); assertContentEquals(old, now())
        }
    }

    /** Whoever is at fault is found, in few starts, with any modules that need each other. */
    @Test fun hunt() {
        for (seed in 1L..4000L) {
            val r = Random(seed); val n = 1 + r.nextInt(18); val all = (0 until n).map { "m%02d".format(it) }.shuffled(r)
            val needs = all.withIndex().associate { (i, m) -> m to all.take(i).filter { r.nextInt(9) == 0 }.toSet() }
            val bad = all.shuffled(r).take(if (r.nextInt(6) == 0) 2 else 1).toSet()
            var h = Hunt.begin(all, needs); assertEquals(all.toSet(), h.was.toSet()); var k = 0; val first = h.left
            while (!h.over) {
                assertTrue(h.on.all { m -> needs.getValue(m).all { it in h.on } }, "seed $seed: something is on without what it needs: ${h.on}")
                h = Hunt.read(h.text())!!; val on = h.on; h = h.said(on.any { it in bad }); if (++k > 40) fail("seed $seed: no end")
            }
            // with modules that lean on each other, the one that needs the bad one can be named with it
            assertEquals(Hunt.Phase.FOUND, h.phase, "seed $seed"); assertTrue(bad.all { it in h.needers(h.guilty) }, "seed $seed: $bad, found ${h.guilty}"); assertFalse(h.on.any { it in bad })
            if (bad.size == 1 && needs.values.all { it.isEmpty() }) { assertEquals(bad.toList(), h.guilty); assertTrue(k <= first, "seed $seed: $k starts, said $first") }
        }
        assertEquals(Hunt.Phase.NO_MODULE, Hunt.begin(listOf("a", "b"), emptyMap()).said(true).phase)
        // two that only quarrel with each other: one of them goes
        var h = Hunt.begin((1..9).map { "m$it" }, emptyMap()); while (!h.over) h = h.said("m2" in h.on && "m8" in h.on); assertEquals(Hunt.Phase.FOUND, h.phase); assertTrue(h.guilty.any { it == "m2" || it == "m8" })
        assertNull(Hunt.read("")); assertNull(Hunt.read("hunt 1\nNONE")); assertNull(Hunt.read("x\n\n\n"))
    }

    @Test fun huntOnACard() {
        val c = card("exfat-8", Rig.eosr); raw(c) { v -> v.write("ML/modules/gives.mo", LibraryTest.module(has = "own_thing")); v.write("ML/modules/wants.mo", LibraryTest.module("own_thing")); val m = Modules(v); for (x in listOf("gives", "wants", "lua", "bench")) m.switch(x, true) }
        val was = on(vol(c)); var h = Hunt.begin(vol(c))!!; assertEquals(was, h.was.toSet()); assertEquals(setOf("gives"), h.needs["wants"]); assertTrue(h.was.indexOf("gives") < h.was.indexOf("wants"))
        while (!h.over) { raw(c) { v -> v.write("ML/modules/LOADING.LCK", ByteArray(0)) }; val s = h; change(c) { Hunt.set(it, s.was, s.on) }; assertEquals(h.on, on(vol(c))); assertNull(vol(c).find("ML/modules/LOADING.LCK")); h = h.said("gives" in h.on) }
        assertEquals(listOf("gives"), h.guilty); assertEquals(was - "gives" - "wants", h.on)
    }

    @Test fun compared() {
        val c = card("exfat-8", Rig.eosr)
        raw(c) { v -> v.write("ML/LOGS/CRASH00.LOG", "old\n".toByteArray()); v.write("ML/LOGS/RUN.LOG", "  12 ms: start at 0x80001000\nloading lua\ncard 1234567\nready\n".toByteArray()); v.write("ML/SETTINGS/magic.cfg", "# x\nfocus.peaking = 1\nzebra = 0\n".toByteArray()); v.write("ML/LOGS/GONE.LOG", "x\n".toByteArray()) }
        val zip = File.createTempFile("set", ".zip"); vol(c).let { v -> zip.outputStream().use { Files.packLogs(v, Files.logs(v), "about", false, it) } }
        val a = LogSet.read(zip, "good"); assertEquals(LogSet.of(vol(c), "x", 0).let { listOf(it.modules, it.settings, it.logs.mapValues { x -> String(x.value) }) }, a.let { listOf(it.modules, it.settings, it.logs.mapValues { x -> String(x.value) }) })
        assertTrue(Compare(a, a, false).let { it.modules.isEmpty() && it.settings.isEmpty() && it.logs.all { p -> p.same } })
        raw(c) { v -> v.drop(v.find("ML/LOGS/GONE.LOG")!!); v.drop(v.find("ML/LOGS/CRASH00.LOG")!!); v.write("ML/LOGS/CRASH07.LOG", "new\n".toByteArray()); v.write("ML/LOGS/RUN.LOG", "  15 ms: start at 0x80002000\nloading lua\nloading mfnec\ncard 7654321\nerror\n".toByteArray()); v.write("ML/SETTINGS/magic.cfg", "zebra = 1\nfocus.peaking = 1\nnew = 5\n".toByteArray()); Modules(v).switch("lua", "lua" !in on(v)); v.write("ML/modules/bench.mo", LibraryTest.module("a")) }
        val x = Compare(a, LogSet.of(vol(c), "bad", 0), true)
        assertEquals(listOf("bench", "lua"), x.modules.map { it.what }); assertTrue(x.modules[0].a.startsWith("version")); assertEquals(listOf("magic.cfg: new", "magic.cfg: zebra"), x.settings.map { it.what }); assertEquals("not set" to "5", x.settings[0].a to x.settings[0].b)
        val run = x.logs.first { it.name == "RUN.LOG" }; assertEquals(1 to 2, run.less to run.more); assertEquals("CRASH00.LOG", x.logs.first { it.name == "CRASH07.LOG" }.a!!.substringAfterLast('/')); assertNull(x.logs.first { it.name == "GONE.LOG" }.b)
        assertEquals(listOf("SAME", "SAME", "ONLY_B", "SAME", "ONLY_A", "ONLY_B"), x.lines(run.a!!, run.b!!).map { it.kind.name })
        assertEquals(3 to 4, Compare(a, x.b, false).logs.first { it.name == "RUN.LOG" }.let { it.less to it.more })
        // any two lists: what is said to be in one is that one
        for (s in 1L..600L) { val r = Random(s); val p = List(r.nextInt(30)) { "l${r.nextInt(8)}" }; val q = p.filter { r.nextInt(5) > 0 }.toMutableList().also { l -> repeat(r.nextInt(6)) { l.add(r.nextInt(l.size + 1), "n${r.nextInt(5)}") } }
            val d = Compare.diff(p, q); assertEquals(p, d.filter { it.kind != Compare.Kind.ONLY_B }.map { it.text }); assertEquals(q, d.filter { it.kind != Compare.Kind.ONLY_A }.map { it.text }); val sh = Compare.short(d); assertEquals(d.size, sh.sumOf { if (it.kind == Compare.Kind.SKIP) it.n else 1 }) }
        val many = Compare.diff(List(9000) { "a$it" }, List(9000) { if (it % 3 == 0) "b$it" else "a$it" }); assertEquals(3000, many.count { it.kind == Compare.Kind.ONLY_A }); assertEquals(3000, many.count { it.kind == Compare.Kind.ONLY_B })
    }

    /** A card with places that can't be read, one that is slow in a part, and one that is smaller than it says. */
    @Test fun tested() {
        class Odd(val c: MemoryBlocks, val bad: Set<Long>, val wrap: Long = 0, val t: LongArray) : Blocks by c {
            override fun read(lba: Long, count: Int, into: ByteArray, at: Int) {
                t[0] += count * SECTOR * 1_000_000_000L / 80_000_000 * (if (lba in 5_000_000L..5_100_000L) 9 else 1)
                if (bad.any { it >= lba && it < lba + count }) throw CardError("bad", bad.first { it >= lba && it < lba + count })
                if (wrap == 0L) c.read(lba, count, into, at) else for (i in 0 until count) c.read((lba + i) % wrap, 1, into, at + i * SECTOR)
            }
        }
        val c = card("exfat-8", Rig.eosr); val v = vol(c); val before = c.writes; val photo = v.list(v.find("DCIM/100CANON")!!).nodes[1]; val at = v.lba(photo.first)
        var t = LongArray(1); var told = 0
        val good = Probe(Odd(c, emptySet(), 0, t), v, false) { t[0] }.run({ l, _, _ -> told++; assertEquals(100, l.size) })
        assertTrue(good.good); assertEquals(100, good.cells.count { it.done }); assertTrue(good.speed in 79_000_000..81_000_000, "${good.speed}"); assertTrue(told >= 100); assertTrue(good.read < 300_000_000)
        t = LongArray(1); val full = Probe(Odd(c, setOf(at + 3, 9_000_001L), 0, t), v, true) { t[0] }.run()
        assertEquals(16, full.bad); assertEquals(listOf(photo.path), full.hurt); assertEquals(c.sectors * SECTOR, full.read); assertTrue(full.slow in 1..3, "${full.slow}"); assertFalse(full.good); assertTrue(full.slowest < full.speed / 4)
        t = LongArray(1); val fake = Probe(Odd(card("exfat-128", null).let { it }, emptySet(), 16L * (1 shl 21), t), null, false) { t[0] }; val f = Practice.blank("exfat-128").let { b -> Probe(Odd(b, emptySet(), 16L * (1 shl 21), t), vol(b), false) { t[0] }.run() }; assertEquals(16L shl 30, f.real); assertNotNull(fake)
        var n = 0; val s = Probe(c, v, true).run({ _, _, _ -> n++ }, { n > 5 }); assertTrue(s.stopped); assertEquals(before, c.writes)
    }

    @Test fun newerFilms() {
        assertEquals(930766865L, Films.cksum("123456789".toByteArray())); assertEquals(4294967295L, Films.cksum(ByteArray(0)))
        val lab = java.io.File("../filmlab/lab/films"); val known = Films.known(java.io.File(lab, "shipped.txt").readText()); assertTrue(known.size > 100)
        val now = lab.listFiles()!!.filter { Films.isFilm(it.name) }.map { Film.read(it.name, it.readBytes())!! }; assertEquals(35, now.size); assertTrue(now.all { Films.cksum(it.bytes) in known })
        // the films as Filmback for the EOS R once brought them
        val old = java.util.zip.ZipFile(File(Rig.root, "core/src/test/kits/films-0.4.0.zip")).use { z -> z.entries().asSequence().map { e -> Film.read(e.name, z.getInputStream(e).use { it.readBytes() })!! }.toList() }.filter { f -> now.any { it.file == f.file } }
        val better = Films.newer(old, now, known); assertTrue(better.size >= 17, "${better.size}"); assertTrue(better.all { it in now }); assertEquals(emptyList<Film>(), Films.newer(now, now, known))
        val mine = Film.read(old[0].file, old[0].bytes + "# mine\n".toByteArray())!!; assertEquals(emptyList<Film>(), Films.newer(listOf(mine), now, known))
    }

    @Test fun films() {
        for ((blank, k, hand) in listOf(Triple("exfat-128", Rig.eosr, false), Triple("fat32-1", Rig.five, false), Triple("exfat-8", Rig.eosr, true), Triple("fat32-32", Rig.five, true))) {
            val c = card(blank, if (hand) null else k); if (hand) raw(c) { v -> k.install(v); Flags.write(v, Flags.State.START) }
            val was = Rig.photos(c); val all = Films.list(vol(c)); assertEquals(k.files.keys.count { it.endsWith(".FLM") }, all.size); assertEquals("PORTR400.FLM", all.firstOrNull { it.file.startsWith("PORTR") }?.file); assertTrue(all.all { it.maker.isNotEmpty() || it.file == "PLAIN.FLM" }, all.filter { it.maker.isEmpty() }.joinToString { it.file })
            val store = FilmStore(dir()); val mine = store.keep("NAME  Emile's Gold 200\nACCENT 1 2 3\n".toByteArray(), null, listOf("EMILESGO.FLM"))!!; assertEquals("EMILESG2.FLM", mine.file); assertEquals(0x010203, mine.accent)
            assertEquals(mine.file, store.keep(mine.bytes, null, emptyList())!!.file); assertEquals("EMILESG2.FLM", store.keep("NAME Better\n".toByteArray(), "EMILESG2.FLM", all.map { it.file })!!.file); assertEquals("EMILESG2.FLM", store.keep("NAME  Better \nISO 5".toByteArray(), all[0].file, all.map { it.file })!!.file) /* the same film, made anew */; assertEquals("OTHER.FLM", store.keep("NAME  Other \nISO 5".toByteArray(), all[0].file, all.map { it.file })!!.file); assertNull(store.keep("hello".toByteArray(), null, emptyList())); assertEquals(2, store.list().size)
            val want = listOf(mine) + all.drop(3).reversed()
            change(c) { Films.set(it, want, k) }; assertEquals(want.map { it.file }, Films.list(vol(c)).map { it.file }); assertEquals(want.map { it.sum }, Films.list(vol(c)).map { it.sum })
            // a repair brings back what a phone has taken, and none of what the person has
            raw(c) { v -> v.drop(v.find("FILMBACK/FILMS/${all[5].file}")!!) }
            val up = Checkup(c, k); assertEquals(1, up.state!!.missing.size, "$blank ${up.state!!.missing}"); assertEquals(0, up.state!!.other.size, "${up.state!!.other}"); Rig.apply(up.overlay, c)
            assertEquals(want.map { it.file }, Films.list(vol(c)).map { it.file }); assertTrue(Checkup(c, k).healthy)
            assertFailsWith<CardError> { Checkup(c, null as Kit?, quiet, change = { Films.set(it, listOf(mine, mine), k) }) }
            change(c) { Films.set(it, all, k) }; assertEquals(all.map { it.file to it.sum }, Films.list(vol(c)).map { it.file to it.sum }); assertEquals(was, Rig.photos(c)); assertTrue(Checkup(c, k).healthy)
        }
        assertEquals("FILM.FLM", Films.fileName("***", emptyList())); assertTrue(Films.isFilm(Films.fileName("Kodak Portra 400 VC", listOf("KODAKPOR.FLM"))))
    }
}
