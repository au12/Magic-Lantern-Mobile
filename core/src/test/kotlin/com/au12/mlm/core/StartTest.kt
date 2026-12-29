package com.au12.mlm.core

import java.util.Random
import kotlin.test.*

/** Why doesn't it start? And: nothing that is done to Magic Lantern may cost a photo, or somebody's own file. */
class StartTest {
    private val quiet = Wish(restore = false, phone = false, install = false, flags = false)
    private fun vol(c: Blocks) = Opening(Overlay(c)).volume!!
    private fun raw(card: MemoryBlocks, what: (Volume) -> Unit) { val o = Overlay(card); val v = Opening(o).volume!!; what(v); v.finish(); Rig.apply(o, card) }
    private fun change(card: MemoryBlocks, what: (Volume) -> Unit) { val up = Checkup(card, null as Kit?, quiet, change = what); assertTrue(up.changed, up.findings.map { it.id }.toString()); Rig.apply(up.overlay, card); assertEquals("", Rig.fsck(card)) }
    private fun module(vararg s: String) = LibraryTest.module(*s)
    private val exe = ByteArray(5000) { 3 }
    private fun six(id: String, r: Int = 0) = Kit(id, "Build $id", "6D", mapOf("autoexec.bin" to exe + ByteArray(r), "ML/modules/6D_116.sym" to "1 printf".toByteArray(), "ML/modules/lua.mo" to module("printf"), "ML/modules/bench$r.mo" to module("printf"),
        "ML/fonts/a.rbf" to ByteArray(50) { 1 }, "ML/scripts/hello.lua" to "print $r".toByteArray(), "ML/SETTINGS/lua.en" to ByteArray(0)))
    private val d6 = Cameras.byId("6D")!!

    private fun card(blank: String, k: Kit?): MemoryBlocks { val c = Practice.blank(blank); Practice.fill(c, 4, 4, 50_000); if (k != null) Rig.apply(Checkup(c, k).overlay, c); return c }
    private fun look(c: Blocks, cam: CameraModel? = d6, fw: String? = "1.1.6", k: Kit? = null) = Start.check(vol(c), cam, fw, k).associateBy { it.id }
    private fun Map<String, StartStep>.wrong() = values.filter { it.ok == false }.map { it.id }

    @Test fun allRight() {
        val k = six("a"); val s = Start.check(vol(card("exfat-8", k)), d6, "Firmware Version 1.1.6", k)
        assertEquals(listOf("card", "autoexec", "whole", "flag", "build", "firmware", "modules", "logs", "fonts", "space", "switch"), s.map { it.id })
        for (x in s) { assertEquals(if (x.id == "switch") null else true, x.ok, x.what); assertEquals(x.ok == true, x.help == null); assertFalse(x.fixable) }
        for ((kit, cam, fw) in listOf(Triple(Rig.eosr, "R", "1.8.0, build 7.3.9"), Triple(Rig.five, "5D", "1.1.1"))) {
            val c = card(if (cam == "5D") "fat32-1" else "exfat-8", kit); val t = look(c, Cameras.byId(cam), fw, kit); assertEquals(emptyList(), t.wrong()); assertEquals(listOf("switch"), t.values.filter { it.ok == null }.map { it.id })
            assertEquals(cam == "5D", "films" in t); assertEquals(cam == "R", "fonts" in t)
        }
        assertEquals(false, look(card("exfat-8", k), d6, "1.1.4")["firmware"]!!.ok); assertNull(look(card("exfat-8", k), null, null)["firmware"]!!.ok)
        val r = card("exfat-8", Rig.eosr); assertEquals(false, look(r, Cameras.byId("R"), "1.8.0, build 7.4.0")["firmware"]!!.ok); assertNull(look(r, Cameras.byId("R"), "1.8.0")["firmware"]!!.ok)
        assertEquals(false, look(r, d6)["build"]!!.ok); assertEquals(false, look(card("exfat-8", null), Cameras.byId("5D2"))["card"]!!.ok)
    }

    /** What is said to be fixable is fixed by the app's own plan, or by a safe start, and nothing else is. */
    @Test fun whatIsWrong() {
        val k = six("a")
        fun drop(v: Volume, p: String) = v.drop(v.find(p)!!)
        val cases = listOf<Triple<String, List<String>, (Volume) -> Unit>>(
            Triple("no start file", listOf("autoexec", "whole", "flag")) { drop(it, "autoexec.bin") },
            Triple("start file cut", listOf("autoexec", "whole")) { it.write("autoexec.bin", ByteArray(9)) },
            Triple("no flag", listOf("flag")) { Flags.write(it, Flags.State.NONE) },
            Triple("no sym", listOf("whole", "build")) { drop(it, "ML/modules/6D_116.sym") },
            Triple("damaged module", listOf("whole", "modules")) { it.write("ML/modules/lua.mo", ByteArray(70)) },
            Triple("no fonts", listOf("whole", "fonts")) { drop(it, "ML/fonts/a.rbf") },
            Triple("a module that doesn't fit", listOf("modules")) { it.write("ML/modules/mine.mo", module("fire")); it.write("ML/SETTINGS/mine.en", ByteArray(0)) },
            Triple("not switched off", listOf("lock")) { it.write("ML/modules/LOADING.LCK", ByteArray(1)) },
            Triple("a script changed by hand", listOf()) { it.write("ML/scripts/hello.lua", ByteArray(3) { 65 }) })
        for (blank in listOf("exfat-8", "fat32-1")) for ((name, want, damage) in cases) {
            val c = card(blank, k); raw(c, damage)
            val s = look(c, k = k); assertEquals(want, s.wrong(), "$blank, $name"); assertTrue(want.all { s[it]!!.fixable && s[it]!!.help != null }, name)
            // without the kit, only the flag and the modules can be put right
            for (x in look(c).values) if (x.fixable) assertTrue(x.id in setOf("flag", "modules", "lock"), "$name: ${x.id}")
            Rig.apply(Checkup(c, k).overlay, c); change(c) { Start.allOff(it) }; assertEquals(emptyList(), look(c, k = k).wrong(), "$blank, $name")
        }
        val c = card("exfat-8", k); raw(c) { it.write("ML/SETTINGS/away.en", ByteArray(0)); it.write("CRASH00.LOG", "ASSERT x".toByteArray()) }
        val s = look(c, k = k); assertTrue("away" in s["gone"]!!.what); assertNull(s["logs"]!!.ok); assertEquals(emptyList(), s.wrong())
        // put there by a computer, and the library has another one: the app's plan leaves it alone
        val o = card("exfat-8", null); raw(o) { v -> six("b", 7).install(v); drop(v, "ML/fonts/a.rbf") }
        assertTrue(look(o, k = k).let { !it["fonts"]!!.fixable && it["whole"]!!.ok == null && it["flag"]!!.fixable })
    }

    /** Whatever a module calls its notes, and wherever it leaves them. */
    @Test fun logs() {
        for (blank in listOf("exfat-8", "fat32-1")) {
            val c = card(blank, six("a"))
            raw(c) { v ->
                v.write("CRASH00.LOG", "ASSERT: FALSE\r\nat ./x.c:12, task x\u0007\nOwner name: Jane Doe\nSerial number = 012345678901\nbuilt by jane@home 0x80001234 on 2025-06-20 (012345678901)\n".toByteArray())
                v.write("ML/LOGS/ASSERT01.LOG", ByteArray(600_000) { if (it % 60 == 59) 10 else 65 }); v.write("ML/LOGS/ROM0.BIN", ByteArray(5000) { (it * 7).toByte() }); v.write("ML/LOGS/mfnec", "no ending\n".toByteArray()); v.write("ML/LOGS/odd.log", ByteArray(5000) { it.toByte() }); v.write("ML/x.log", "hello".toByteArray())
                v.write("ML/DATA/run.csv", "a,b\n1,2\n".toByteArray()); v.write("MFNEC.TXT", "dial -1\n".toByteArray()); v.write("ML/LOGS/EMPTY.LOG", ByteArray(0))
                v.write("FILMBACK/REPORT.TXT", "report".toByteArray()); v.write("FILMBACK/OTHER.TXT", "x".toByteArray()); v.write("ML/LOGS/._CRASH00.LOG", "x".toByteArray()); v.write("ML/SETTINGS/magic.cfg", "a = 1\n# Author: Jane\n".toByteArray()); v.write("DCIM/100CANON/IMG_7777.JPG", ByteArray(3000) { 9 })
            }
            val before = c.writes; val v = vol(c); val l = Files.logs(v)
            assertEquals(setOf("CRASH00.LOG", "ML/LOGS/ASSERT01.LOG", "ML/LOGS/mfnec", "ML/x.log", "ML/DATA/run.csv", "MFNEC.TXT", "FILMBACK/REPORT.TXT"), l.map { it.path }.toSet()); assertEquals(2, l.count { it.crash })
            assertEquals(l.map { it.time }.sortedDescending(), l.map { it.time }); assertTrue(l.all { it.time > 1_500_000_000_000 }, "a time that a person would know")
            // in full on the page, and only its end if it is large
            val x = Files.inside(v, "CRASH00.LOG"); assertTrue("Jane" in x.text!!); assertFalse('\r' in x.text!!); assertEquals(0, x.from)
            val big = Files.inside(v, "ML/LOGS/ASSERT01.LOG"); assertEquals(600_000L, big.size); assertEquals(600_000L - Files.SHOWN, big.from); assertEquals(Files.SHOWN, big.text!!.length)
            assertNull(Files.inside(v, "ML/LOGS/ROM0.BIN").text); assertFailsWith<CardError> { Files.inside(v, "ML/gone.log") }; assertFailsWith<CardError> { Files.list(v, "ML/x.log") }
            fun open(b: ByteArray) = java.util.zip.ZipInputStream(b.inputStream()).use { z -> generateSequence { z.nextEntry }.associate { it.name to z.readBytes() } }
            fun zip(clean: Boolean) = open(java.io.ByteArrayOutputStream().also { Files.packLogs(v, l, "Camera: EOS 6D\n", clean, it) }.toByteArray())
            val raw = zip(false); assertTrue("Jane" in String(raw.getValue("CRASH00.LOG"))); assertEquals(600_000, raw.getValue("ML/LOGS/ASSERT01.LOG").size)
            val z = zip(true); for ((p, b) in z) for (w in listOf("Jane", "jane", "01234567")) assertFalse(w in String(b), "$w in $p")
            val t = String(z.getValue("CRASH00.LOG")); for (w in listOf("at ./x.c:12, task x\n", "0x80001234", "2025-06-20")) assertTrue(w in t, t)
            val a = String(z.getValue("ABOUT.TXT")); for (w in listOf("Camera: EOS 6D", "lua", "crc ", "ML/LOGS/ROM0.BIN", "MFNEC.TXT")) assertTrue(w in a, a); assertFalse("IMG_7777" in a, a); assertTrue("ML/SETTINGS/magic.cfg" in z)
            // the browser
            val top = Files.list(v, ""); assertTrue(top.first().dir); assertEquals(top.sortedByDescending { it.dir }.map { it.path }, top.map { it.path }); assertTrue(top.any { it.path == "DCIM" })
            assertEquals("IMG_7777.JPG", Files.list(v, "DCIM/100CANON").last().name)
            val o = java.io.ByteArrayOutputStream(); Files.pack(v, Files.tree(v, "ML/LOGS"), o); assertEquals(6, open(o.toByteArray()).size); assertContentEquals(v.bytes(v.find("ML/LOGS/ROM0.BIN")!!), open(o.toByteArray()).getValue("ML/LOGS/ROM0.BIN"))
            assertEquals(before, c.writes, "it only reads")
        }
    }

    @Test fun safeStart() {
        val c = card("exfat-8", six("a"))
        raw(c) { v -> v.write("ML/modules/bad.mo", module("fire")); v.write("ML/SETTINGS/CURRENT.SET", "TRAVEL".toByteArray()); for (p in listOf("bench0", "bad", "lua")) v.write("ML/SETTINGS/TRAVEL/$p.en", ByteArray(0)); v.write("ML/modules/LOADING.LCK", ByteArray(0)) }
        var was = emptySet<String>(); change(c) { was = Start.allOff(it) }; assertEquals(setOf("bench0", "bad", "lua"), was); assertTrue(Modules(vol(c)).list().none { it.on }); assertNotNull(vol(c).find("ML/SETTINGS/lua.en")); assertNull(vol(c).find("ML/modules/LOADING.LCK"))
        raw(c) { v -> v.drop(v.find("ML/modules/bench0.mo")!!) }
        change(c) { was = Start.allOn(it, was) }; assertEquals(setOf("lua"), was); assertEquals(listOf("lua"), Modules(vol(c)).list().filter { it.on }.map { it.name })
    }

    /** Magic Lantern is put there by the app or by a computer, used, replaced, switched off, removed, in any order. */
    @Test fun nothingOfOthersGoes() {
        val seed = System.getProperty("mlm.seed")?.toLongOrNull() ?: 1L; val end = System.currentTimeMillis() + 50_000; var cards = 0; var steps = 0; var no = 0
        val kits = listOf(six("a"), six("b", 7), six("c", 9), Rig.five)
        while (cards < maxOf(12, Rig.rounds) && System.currentTimeMillis() < end) {
            val r = Random(seed * 1000 + cards); val c = Practice.blank(if (cards++ % 2 == 0) "exfat-8" else "fat32-1"); Practice.fill(c, 3 + r.nextInt(12), r.nextLong(), 40_000)
            if (r.nextBoolean()) raw(c) { v -> val k = kits[r.nextInt(4)]; k.install(v); if (r.nextBoolean()) Flags.write(v, Flags.State.START) } else Rig.apply(Checkup(c, kits[r.nextInt(4)]).overlay, c)
            // files that nobody but their owner knows
            val dirs = listOf("", "ML/", "ML/modules/", "ML/fonts/", "ML/scripts/", "ML/own folder/deep/", "ML/LOGS/", "ML/SETTINGS/", "FILMBACK/", "FILMBACK/ROLLS/", "MISC/")
            val names = listOf("mine.mo", "My notes, 2025.txt", "x.dat", "photo.JPG", "VID.MLV", "VID.M00", "IMG_1.CR2", "autoexec.bak", "a.lua")
            val own = HashMap<String, String>()
            raw(c) { v -> repeat(3 + r.nextInt(8)) { val p = dirs[r.nextInt(dirs.size)] + names[r.nextInt(names.size)]; if (v.find(p) == null) { val b = if (p.endsWith(".mo")) module(if (r.nextBoolean()) "printf" else "fire") else ByteArray(1 + r.nextInt(60_000)).also { r.nextBytes(it) }; v.write(p, b); own[p] = Rig.hash(b) } } }
            val was = Rig.photos(c); val told = ArrayList<String>()
            repeat(5) {
                val what = r.nextInt(5); val k = kits[r.nextInt(4)]; val keep = r.nextBoolean(); told += "$what ${k.id} $keep"
                val say = "seed $seed, card $cards, $told"
                try {
                    val up = when (what) {
                        0 -> Checkup(c, null as Kit?, quiet) { v -> OnCard.uninstall(v, OnCard.installed(v) ?: kits.firstOrNull { k -> OnCard.whose(v, k, null) == OnCard.Whose.THIS }?.let { Manifest.of(it) }, keep) }
                        1, 2 -> Checkup(c, k, Wish(replace = true))
                        3 -> Checkup(c, k)
                        else -> Checkup(c, null as Kit?, quiet) { v -> if (keep) Start.allOff(v) else Start.allOn(v, listOf("lua", "mine")) }
                    }
                    Rig.apply(up.overlay, c); steps++
                    assertEquals("", Rig.fsck(c), say); val v = vol(c); Start.check(v, d6, null, k)
                    if (what == 0) { assertNull(v.find("autoexec.bin"), say); assertEquals(Flags.State.NONE, Flags.read(v), say) }
                    if (Flags.read(v) == Flags.State.START) assertNotNull(v.find("autoexec.bin"), say)
                    // settings go with it, if that was asked for
                    if (what == 0 && !keep) own.keys.removeAll { it.startsWith("ML/SETTINGS/") && !Photos.isPhoto(it) }
                    for ((p, h) in own) assertEquals(h, v.find(p)?.let { Rig.hash(v.bytes(it)) }, "$say: $p"); assertEquals(was, Rig.photos(c), say)
                } catch (e: CardError) { no++; println("$say: ${e.message}") }
            }
        }
        println("$cards cards, $steps steps, $no refused"); assertEquals(0, no)
    }
}
