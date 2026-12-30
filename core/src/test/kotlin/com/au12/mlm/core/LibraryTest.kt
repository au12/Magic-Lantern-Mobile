package com.au12.mlm.core

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.*

/** Builds and bundles: from a download into the app, on a card, and to somebody else. All of them are made up. */
class LibraryTest {
    private val dir = Files.createTempDirectory("library").toFile()
    private fun zip(vararg f: Pair<String, ByteArray>): File = File.createTempFile("some", ".zip").also { t -> ZipOutputStream(t.outputStream()).use { z -> for ((n, b) in f) { z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } } }
    private fun module(n: Int) = ByteArray(400 + n).also { it.p8(0, 0x7F); it.p8(1, 'E'.code); it.p8(2, 'L'.code); it.p8(3, 'F'.code); it.p8(4, 1); it.p8(18, 40); it.p8(300, n) }
    private fun t(s: String) = s.toByteArray()
    private fun six(tag: String = "a") = zip("autoexec.bin" to ByteArray(300_000) { (it + tag[0].code).toByte() }, "ML-SETUP.FIR" to ByteArray(1000) { 5 }, "ML/modules/6D_116.sym" to t("00001000 printf\n"),
        "ML/modules/mlv_lite.mo" to module(1), "ML/modules/dual_iso.mo" to module(2), "ML/modules/lua.mo" to module(3), "ML/fonts/argnor23.rbf" to ByteArray(5000) { 3 }, "ML/scripts/hello.lua" to t("print($tag)"))
    private fun lib(d: File = dir) = Library(d, listOf(Library.Built("eosr-ml", "kits/eosr.zip", "Magic Lantern", "R", "5.130"), Library.Built("eosr", "core/src/test/kits/eosr.zip", "Magic Lantern", "R", "5.130"), Library.Built("5d", "core/src/test/kits/5d.zip", "Filmback", "5D", "0.6.0"))) { File(Rig.root, it).inputStream() }
    private fun add(l: Library, f: File, n: String) = l.add(f, l.inspect(f, n) as Incoming.Build)

    @Test fun cameras() {
        assertEquals("6D" to "1.1.6", Cameras.byName("magiclantern.2025-06-20.6D.116.zip")!!.let { it.first.id to it.second })
        assertEquals("6D", Cameras.byName("magiclantern-Nightly.2018Jul03.6D116.zip")!!.first.id)
        assertEquals("5D3" to "1.2.3", Cameras.byName("magiclantern-lua_fix.2020Dec28.5D3123.zip")!!.let { it.first.id to it.second })
        assertEquals("EOSM", Cameras.byName("mfilm-eosm-202-0.2.zip")!!.first.id); assertEquals("R", Cameras.byName("R_180.sym")!!.first.id)
        assertNull(Cameras.byName("holiday 2023.zip"))
        assertEquals("5D", Cameras.byExif("Canon EOS 5D")!!.id); assertEquals("5D2", Cameras.byExif("Canon EOS 5D Mark II")!!.id); assertEquals("200D", Cameras.byExif("Canon EOS Rebel SL2")!!.id)
        assertEquals(listOf("600D"), Cameras.search("t3i").map { it.id }); assertTrue(Cameras.search("5d").size >= 4); assertEquals("EOS R", Cameras.search("eos r")[0].name); assertEquals("5D", Cameras.search("5d")[0].id)
        assertEquals(Cameras.all.size, Cameras.all.map { it.id }.toSet().size); assertEquals(Cameras.all.size, Cameras.all.flatMap { it.exif }.toSet().size - Cameras.all.sumOf { it.exif.size - 1 })
    }

    @Test fun fromADownload() {
        val l = lib(); assertEquals(listOf("eosr-ml", "eosr", "5d"), l.all().map { it.id })
        assertTrue("filmback" in l.find("eosr")!!.on); assertFalse("filmback" in l.find("eosr-ml")!!.modules); assertTrue("lua" in l.find("eosr-ml")!!.modules)
        val f = six(); val p = add(l, f, "magiclantern.2025-06-20.6D.116.zip")
        assertEquals(listOf("6D", "1.1.6", "2025-06-20", "true"), listOf(p.camera, p.firmware, p.version, p.fir.toString())); assertEquals(listOf("dual_iso", "lua", "mlv_lite"), p.modules)
        assertEquals(p.id, add(l, f, "again.zip").id); assertEquals(4, l.all().size); assertEquals(4, lib().all().size)
        val k = l.kit(p.id); assertEquals(8, k.files.size); assertEquals("6D", k.camera)
        // a name says nothing, but the file beside the modules does
        assertEquals("6D", (l.inspect(six("b"), "magiclantern.5D3.123.zip") as Incoming.Build).pack!!.camera)
        val dumb = zip("card/autoexec.bin" to ByteArray(900) { 1 }, "card/ML/modules/x.mo" to module(9)); val i = l.inspect(dumb, "thing.zip") as Incoming.Build
        assertNull(i.pack); assertFailsWith<IllegalArgumentException> { l.add(dumb, i) }; assertEquals("60D", l.add(dumb, i, Cameras.byId("60D")).camera)
    }

    @Test fun whatIsRefused() {
        val l = lib(); fun no(f: File, n: String) = (l.inspect(f, n) as? Incoming.No)?.why ?: fail("$n was taken")
        no(zip("photo.jpg" to ByteArray(10)), "photos.zip"); assertTrue("source" in no(zip("ml/src/boot.c" to t("int"), "ml/src/boot.h" to t("int")), "src.zip"))
        no(File.createTempFile("aaa", ".txt").also { it.writeText("hello, this is a text") }, "a.txt"); no(File.createTempFile("aaa", ".zip"), "empty.zip")
        val whole = six().readBytes(); for (n in listOf(whole.size / 3, whole.size - 30)) assertTrue("whole" in no(File.createTempFile("cut", ".zip").also { it.writeBytes(whole.copyOf(n)) }, "cut.zip"))
        assertTrue(l.inspect(File.createTempFile("mod", ".mo").also { it.writeBytes(module(4)) }, "My_Mod.mo") is Incoming.Module)
        no(File.createTempFile("mod", ".mo").also { it.writeBytes(module(4)) }, "much_too_long.mo")
        assertEquals(3, l.all().size)
    }

    @Test fun bundles() {
        val l = lib(); val base = add(l, six(), "magiclantern.2025-06-20.6D.116.zip"); val b = l.copy(base.id, "Raw video")
        assertTrue(b.bundle); assertEquals(emptySet(), b.on)
        l.switch(b.id, "mlv_lite", true); l.addFile(b.id, "focus.mo", module(7)); l.addFile(b.id, "Mine.LUA", t("x=1")); l.addFile(b.id, "scope.bmp", ByteArray(50) { 1 })
        assertFailsWith<IllegalArgumentException> { l.addFile(b.id, "autoexec.bin", ByteArray(5)) }; assertFailsWith<IllegalArgumentException> { l.addFile(b.id, "bad.mo", ByteArray(500)) }
        var p = l.find(b.id)!!; assertEquals(setOf("mlv_lite", "focus"), p.on); assertEquals(listOf("dual_iso", "focus", "lua", "mlv_lite"), p.modules)
        assertEquals(setOf("ML/modules/focus.mo", "ML/scripts/Mine.LUA", "ML/cropmks/scope.bmp"), p.own.keys)
        val k = l.kit(b.id); assertEquals(8 + 3 + 2, k.files.size); assertTrue(k.on("focus")); assertFalse(k.on("lua"))
        l.dropFile(b.id, "ML/modules/focus.mo"); p = l.find(b.id)!!; assertEquals(setOf("mlv_lite"), p.on)
        // to somebody else, who has nothing
        val out = File.createTempFile("bundle", ".zip"); out.outputStream().use { l.export(b.id, it) }
        val other = lib(Files.createTempDirectory("other").toFile()); assertEquals("Raw video", (other.inspect(out, "x.zip") as Incoming.Bundle).name)
        val q = other.take(out, File.createTempFile("scratch", "")); assertEquals(5, other.all().size)
        assertEquals(l.kit(b.id).files.mapValues { it.value.contentHashCode() }.toSortedMap(), other.kit(q.id).files.mapValues { it.value.contentHashCode() }.toSortedMap())
        assertEquals(listOf(b.id), l.uses(base.id).map { it.id }); l.delete(base.id); assertEquals(3, l.all().size); assertEquals(0, dir.listFiles()!!.size)
    }

    /** What somebody sends may be anything. */
    @Test fun badBundles() {
        val l = lib(); val head = "Magic Lantern Mobile bundle 1\nname Nice\ncamera 6D\nbuild none\non x ../../y\n"
        val evil = zip("bundle.txt" to t(head), "own/../../data/evil" to t("x"), "own/DCIM/100CANON/IMG_1.CR2" to t("x"), "own/ML/../autoexec.bin" to t("x"), "own/autoexec.bin" to ByteArray(500) { 1 }, "own/ML/scripts/a.lua" to t("ok"), "own/readme.txt" to t("x"))
        val p = l.take(evil, File.createTempFile("scr", "")); assertEquals(setOf("autoexec.bin", "ML/scripts/a.lua"), p.own.keys); assertEquals(emptySet(), p.on)
        for (bad in listOf(head.replace("6D", "77X"), head.replace("bundle 1", "bundle 9"), head.replace("none", "b123"))) assertFailsWith<IllegalArgumentException>(bad) { l.take(zip("bundle.txt" to t(bad)), File.createTempFile("scr", "")) }
        assertEquals(4, l.all().size)
    }

    /** From one build to another and to a bundle on a real card, with photos on it, and back into the library. */
    @Test fun onACard() {
        for (blank in listOf("exfat-8", "fat32-1")) {
            val l = lib(Files.createTempDirectory("card").toFile()); val card = Practice.blank(blank); Practice.fill(card, 12, 4, 90_000)
            fun put(id: String): Checkup { val up = Checkup(card, l.kit(id), Wish(replace = true)); assertTrue(up.issues.all { it.fixed }, up.issues.map { it.what }.toString()); Rig.apply(up.overlay, card); assertEquals("", Rig.fsck(card)); val again = Checkup(card, l.kit(id)); assertTrue(again.healthy, again.findings.map { it.id + it.what + it.detail }.toString()); assertEquals(12, again.photos); return up }
            fun vol() = Opening(Overlay(card)).volume!!
            fun on() = Modules(vol()).list().filter { it.on }.map { it.name }.toSet()
            put("eosr"); assertEquals(setOf("filmback"), on())
            put("eosr-ml"); assertNull(vol().find("ML/modules/filmback.mo")); assertNotNull(vol().find("ML/modules/lua.mo"))
            val a = add(l, six("a"), "magiclantern.2025-06-20.6D.116.zip"); val b = add(l, six("b"), "magiclantern.2025-09-01.6D.116.zip")
            assertTrue(put(a.id).findings.any { it.id == "swap" }); assertNull(vol().find("ML/modules/R_180.sym"))
            run { val o = Overlay(card); val v = Opening(o).volume!!; Modules(v).switch("lua", true); v.finish(); Rig.apply(o, card) }
            put(b.id); assertEquals(setOf("lua"), on(), "a newer build keeps the choice of modules")
            val mine = l.copy(b.id, "Mine"); l.switch(mine.id, "dual_iso", true); l.addFile(mine.id, "a.lua", t("x"))
            put(mine.id); assertEquals(setOf("dual_iso"), on()); assertNotNull(vol().find("ML/scripts/a.lua"))
            // saved from the card: only what differs is kept
            val v = vol(); val s = l.save(OnCard.read(v), "From the card", "6D", OnCard.installed(v)); assertEquals(b.id, s.base); assertEquals(setOf("ML/scripts/a.lua"), s.own.keys); assertEquals(setOf("dual_iso"), s.on)
            val bare = lib(Files.createTempDirectory("bare").toFile()); val w = bare.save(OnCard.read(v), "All of it", "6D", OnCard.installed(v)); assertEquals(l.kit(s.id).files.keys.map { it.uppercase() }.toSortedSet(), bare.kit(w.id).files.keys.map { it.uppercase() }.toSortedSet())
            put(a.id); assertNull(vol().find("ML/scripts/a.lua"))
        }
    }

    private fun no(l: Library, f: File, n: String = "x.zip") = (l.inspect(f, n) as? Incoming.No)?.why ?: fail("$n was taken")

    /** As people really zip and send them. */
    @Test fun zipsAsTheyCome() {
        val l = lib(); val exe = ByteArray(900) { 1 }; val sym = t("1 printf")
        // zipped on a Mac, from a folder, in capitals, with things that don't belong on a card
        val f = zip("6D build/" + "AUTOEXEC.BIN" to exe, "__MACOSX/6D build/._AUTOEXEC.BIN" to ByteArray(9), "6D build/.DS_Store" to ByteArray(9), "6D build/ML/modules/6D_116.sym" to sym, "6D build/ML/modules/a_long_module_name.mo" to module("printf"),
            "6D build/ML/modules/._lua.mo" to ByteArray(9), "6D build/ML/modules/edmac.hid" to ByteArray(0), "6D build/ML-SETUP.FIR" to ByteArray(300_000), "6D build/6D000119.FIR" to ByteArray(9_000_000), "6D build/README.txt" to exe, "6D build/DCIM/100CANON/IMG_1.CR2" to exe, "6D build/ml/MODULES/EDMAC.HID" to ByteArray(3))
        val x = l.inspect(f, "x.zip") as Incoming.Build
        assertEquals(setOf("AUTOEXEC.BIN", "ML/modules/6D_116.sym", "ML/modules/a_long_module_name.mo", "ml/MODULES/EDMAC.HID", "ML-SETUP.FIR"), x.kit.files.keys); assertEquals("6D", x.pack!!.camera); assertTrue(x.pack!!.fir)
        assertFalse((l.inspect(zip("autoexec.bin" to exe, "ML/a" to exe, "5D3_136.FIR" to ByteArray(9_000_000)), "x.zip") as Incoming.Build).kit.files.keys.any { it.endsWith(".FIR") })
        assertTrue("2 builds" in no(l, zip("6D/autoexec.bin" to exe, "6D/ML/a" to exe, "7D/autoexec.bin" to exe, "7D/ML/a" to exe)))
        assertTrue("another zip" in no(l, zip("artifact/magiclantern.6D.116.zip" to exe))); no(l, zip("autoexec.bin" to exe, "ML/a:b" to exe))
        // names that aren't in UTF-8
        val odd = File.createTempFile("odd", ".zip"); ZipOutputStream(odd.outputStream(), Charsets.ISO_8859_1).use { z -> for (n in listOf("autoexec.bin", "ML/doc/\u00fcber.txt")) { z.putNextEntry(ZipEntry(n)); z.write(exe); z.closeEntry() } }
        assertTrue(l.inspect(odd, "x.zip") is Incoming.Build)
    }

    @Test fun bombs() {
        val l = lib(); fun bomb(name: String, mb: Int, vararg more: Pair<String, ByteArray>) = File.createTempFile("bomb", ".zip").also { f -> ZipOutputStream(f.outputStream()).use { z -> for ((n, b) in more) { z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() }; z.putNextEntry(ZipEntry(name)); val b = ByteArray(1 shl 20); repeat(mb) { z.write(b) }; z.closeEntry() } }
        assertTrue("too large" in no(l, bomb("autoexec.bin", 400))); no(l, bomb("bundle.txt", 400))
        val head = "Magic Lantern Mobile bundle 1\nname Nice\ncamera 6D\nbuild none\non ../x a.b lua\n"
        for (n in listOf("own/ML/scripts/a.lua", "build.zip")) assertFailsWith<IllegalArgumentException> { l.take(bomb(n, 400, "bundle.txt" to t(if (n == "build.zip") head.replace("none", "b77") else head)), File.createTempFile("scr", "")) }
        assertFailsWith<IllegalArgumentException> { l.take(zip("bundle.txt" to t(head), "own/ML/scripts/a.lua" to t("x")), File.createTempFile("scr", "")) }
        assertEquals(3, l.all().size); assertEquals(0, dir.listFiles()!!.size)
        // a bundle can't be the build of another one, nor a build for another camera
        val a = add(l, six(), "a.zip"); val b = l.copy(a.id, "B")
        for (x in listOf(head.replace("none", b.id), head.replace("none", "5d"))) assertFailsWith<IllegalArgumentException> { l.take(zip("bundle.txt" to t(x)), File.createTempFile("scr", "")) }
    }

    /** The app is ended, or the phone is full, in the middle of anything. */
    @Test fun halfway() {
        val l = lib(); val f = six(); val p = add(l, f, "a.zip"); l.rename(p.id, "My name"); assertEquals("My name", add(l, f, "again.zip").name)
        File(dir, "b0123.txt").writeText("name x"); File(dir, "b0123.part").writeText("x"); File(dir, "s1.zip").writeText("not a zip")
        val again = lib(); assertEquals(listOf("My name"), again.all().filter { !it.builtIn }.map { it.name }); assertFalse(File(dir, "b0123.txt").exists() || File(dir, "b0123.part").exists())
        // another file came in between looking and keeping
        val other = six("z"); val x = again.inspect(other, "b.zip") as Incoming.Build; assertFailsWith<IllegalArgumentException> { again.add(f, x) }
        val n = again.changes; again.copy(p.id, "C"); assertTrue(again.changes > n)
    }

    @Test fun manyAtOnce() {
        val l = lib(); val a = add(l, six(), "a.zip"); val b = l.copy(a.id, "B"); val bad = java.util.Collections.synchronizedList(ArrayList<Throwable>())
        val all = List(6) { k -> Thread { try { repeat(25) { n -> when (k % 3) { 0 -> l.addFile(b.id, "f$k$n.lua", t("x")); 1 -> { l.kit(b.id); l.all() }; else -> l.switch(b.id, "lua", n % 2 == 0) } } } catch (e: Throwable) { bad += e } }.also { it.start() } }
        all.forEach { it.join() }; assertEquals(emptyList(), bad); assertEquals(50, l.find(b.id)!!.own.size)
    }

    /** Which modules ask for what isn't there. Another module may have it. */
    @Test fun unfit() {
        val l = lib(); for (p in l.all()) assertEquals(emptyMap(), p.unfit, p.name)
        val exe = ByteArray(900) { 1 }
        val p = add(l, zip("autoexec.bin" to exe, "ML/modules/6D_116.sym" to t("1 printf\n2 malloc\n"), "ML/modules/good.mo" to module("printf", "shared"), "ML/modules/gives.mo" to module("malloc", has = "shared"), "ML/modules/bad.mo" to module("fire")), "a.zip")
        assertEquals(mapOf("bad" to listOf("fire")), p.unfit)
        val b = l.copy(p.id, "B"); assertEquals(setOf("bad", "mine"), l.addFile(b.id, "mine.mo", module("water")).unfit.keys); assertEquals(setOf("mine"), l.addFile(b.id, "bad.mo", module("printf")).unfit.keys)
        assertEquals(emptyMap(), add(l, zip("autoexec.bin" to exe, "ML/modules/bad.mo" to module("fire")), "x.6D.116.zip").unfit)
    }

    /** The optional module: added to the Magic Lantern on a card, and taken off again. */
    @Test fun optional() {
        val l = lib()
        for (blank in listOf("exfat-8", "fat32-1")) for (removed in listOf("filmback", "lua")) {
            val card = Practice.blank(blank); Practice.fill(card, 6, 3, 90_000); val quiet = Wish(restore = false, phone = false, install = false, flags = false)
            fun vol() = Opening(Overlay(card)).volume!!
            fun change(what: (Volume) -> Unit) { val up = Checkup(card, null as Kit?, quiet, change = what); assertTrue(up.changed); Rig.apply(up.overlay, card); assertEquals("", Rig.fsck(card)) }
            fun fine(id: String) { val u = Checkup(card, l.kit(id)); assertTrue(u.healthy, "$blank $id " + u.findings.map { it.id + it.detail }); assertEquals(6, u.photos) }
            Rig.apply(Checkup(card, l.kit("eosr-ml"), Wish(replace = true)).overlay, card); fine("eosr-ml")
            change { Update.apply(it, l.kit("eosr"), null, setOf(Piece.PROGRAM, Piece.FILMS)) }; fine("eosr"); assertEquals("eosr", OnCard.installed(vol())!!.id); assertTrue(Modules(vol()).list().single { it.on }.name == "filmback")
            assertEquals(Manifest.of(l.kit("eosr")).files.toSortedMap(), OnCard.installed(vol())!!.files.toSortedMap())
            change { it.write("FILMBACK/MINE.DAT", ByteArray(10)) }
            change { OnCard.remove(it, removed) }; assertNull(vol().find("ML/modules/$removed.mo")); fine("eosr"); assertNotNull(vol().find("FILMBACK/MINE.DAT")); assertEquals(removed != "filmback", vol().find("FILMBACK/FILMS.PAK") != null)
            // a damaged one comes back, and what was taken off doesn't
            change { it.write("autoexec.bin", ByteArray(20)); it.drop(it.find("ML/modules/bench.mo")!!) }
            val u = Checkup(card, l.kit("eosr")); assertFalse(u.healthy); Rig.apply(u.overlay, card); assertNull(vol().find("ML/modules/$removed.mo")); assertNotNull(vol().find("ML/modules/bench.mo")); fine("eosr")
        }
        // nothing to stand on
        val bare = Practice.blank("exfat-8"); assertFailsWith<CardError> { Checkup(bare, null as Kit?, Wish(restore = false, phone = false, install = false, flags = false)) { Update.apply(it, l.kit("eosr"), null, setOf(Piece.PROGRAM)) } }
    }

    /** Bundles from when the app had Filmback in it: they go on with the newest one that was added, or without. */
    @Test fun bundlesFromBefore() {
        val d = Files.createTempDirectory("before").toFile(); val old = Library(d, listOf(Library.Built("eosr", "core/src/test/kits/eosr.zip", "Magic Lantern", "R", "5.130"), Library.Built("5d", "core/src/test/kits/5d.zip", "Filmback", "5D", "0.6.0"))) { File(Rig.root, it).inputStream() }
        val r = old.copy("eosr", "Mine").id; old.switch(r, "lua", true); val f = old.copy("5d", "Five").id
        val new = Library(d, listOf(Library.Built("eosr-ml", "kits/eosr.zip", "Magic Lantern", "R", "5.130"))) { File(Rig.root, it).inputStream() }
        assertEquals("eosr-ml", new.find(r)!!.base); assertEquals(setOf("lua"), new.find(r)!!.on); assertNull(new.find(f)); assertTrue(new.kit(r).files.isNotEmpty())
        val e = add(new, File(Rig.root, "core/src/test/kits/eosr.zip"), "a.zip"); val g = add(new, File(Rig.root, "core/src/test/kits/5d.zip"), "b.zip")
        assertEquals(e.id, new.find(r)!!.base); assertEquals(setOf("filmback", "lua"), new.find(r)!!.on); assertEquals(g.id, new.find(f)!!.base); assertTrue(new.kit(f).hasFilmback)
    }

    /** Filmback as it is downloaded from its own pages. */
    @Test fun filmbackFromOutside() {
        val l = lib(); val r = l.inspect(File(Rig.root, "core/src/test/kits/eosr.zip"), "Filmback-EOSR.zip"); val five = l.inspect(File(Rig.root, "core/src/test/kits/5d.zip"), "Filmback-5DC.zip")
        assertEquals("R", (r as Incoming.Build).pack!!.camera); assertTrue(r.kit.hasFilmback); assertEquals("5D", (five as Incoming.Build).pack!!.camera)
        val p = add(l, File(Rig.root, "core/src/test/kits/eosr.zip"), "Filmback-EOSR.zip"); assertTrue("filmback" in p.modules)
        val m = File.createTempFile("filmback", ".mo"); m.writeBytes(l.kit("eosr").files.getValue("ML/modules/filmback.mo")); assertTrue(l.inspect(m, "filmback.mo") is Incoming.Module)
    }

    /** A camera that isn't on the list, and the list itself. */
    @Test fun otherCamera() {
        assertSame(Cameras.OTHER, Cameras.byId("other")); assertFalse(Cameras.OTHER in Cameras.all); assertFalse(Cameras.PRACTICE in Cameras.sorted); assertEquals(Cameras.all.toSet(), Cameras.sorted.toSet())
        assertSame(Cameras.PRACTICE, Cameras.byExif("Canon practice camera"))
        val l = lib(); val f = zip("autoexec.bin" to ByteArray(300_000) { 9 }, "ML/fonts/argnor23.rbf" to t("x"), "ML/modules/lua.mo" to module(3), "ML/modules/X9_100.sym" to t("00001000 printf\n")); val i = l.inspect(f, "something.zip") as Incoming.Build; assertNull(i.pack)
        val p = l.add(f, i, Cameras.OTHER); assertEquals("other", p.camera); assertEquals("other", l.copy(p.id, "Mine").camera)
        val card = Practice.blank("fat32-1"); Rig.apply(Checkup(card, l.kit(p.id), Wish(replace = true)).overlay, card); assertTrue(Checkup(card, l.kit(p.id)).healthy)
        val s = Start.check(Opening(Overlay(card)).volume!!, Cameras.OTHER, null, l.kit(p.id)); assertTrue(s.none { it.ok == false }, s.joinToString { it.what }); assertTrue(s.none { "Other camera" in it.what + it.why })
    }

    /** Magic Lantern without Filmback goes out without it. */
    @Test fun lanternAlone() {
        val l = lib(); val out = File.createTempFile("out", ".zip"); out.outputStream().use { l.export("eosr-ml", it) }
        val k = l.inspect(out, "x.zip") as Incoming.Build; assertFalse(k.kit.hasFilmback); assertEquals(l.kit("eosr-ml").files.keys, k.kit.files.keys)
        assertTrue(java.util.zip.ZipFile(out).use { z -> z.entries().asSequence().any { it.name.endsWith("/LICENSE") } })
    }

    companion object {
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
    }
}
