package com.au12.mlm.core

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files as Disk
import java.util.zip.*
import kotlin.test.*

/** Filmback as GitHub has it: what the app makes of the file, and a card that gets the newer one, whole or in parts. */
class ReleaseTest {
    private val quiet = Wish(restore = false, phone = false, install = false, flags = false)
    private val shipped by lazy { File(Rig.root, "filmlab/lab/films/shipped.txt").takeIf { it.exists() }?.readText() ?: "" }
    private val dir = Disk.createTempDirectory("release").toFile()
    private fun lib() = Library(dir, listOf(Library.Built("eosr-ml", "core/src/test/kits/eosr-ml.zip", "Magic Lantern", "R", "5.130"), Library.Built("eosr", "core/src/test/kits/eosr.zip", "Magic Lantern", "R", "5.130"), Library.Built("5d", "core/src/test/kits/5d.zip", "Filmback", "5D", "0.6.0")), { shipped }) { File(Rig.root, it).inputStream() }
    private fun vol(c: Blocks) = Opening(Overlay(c)).volume!!
    private fun change(card: MemoryBlocks, what: (Volume) -> Unit) { val up = Checkup(card, null as Kit?, quiet, change = what); assertTrue(up.changed, up.findings.map { it.id }.toString()); Rig.apply(up.overlay, card); assertEquals("", Rig.fsck(card)) }
    private fun raw(card: MemoryBlocks, what: (Volume) -> Unit) { val o = Overlay(card); val v = Opening(o).volume!!; what(v); v.finish(); Rig.apply(o, card) }
    private fun film(name: String, more: String = "") = "NAME $name\nMAKER X\nCONTRAST 100\n$more".toByteArray()
    private fun bytes(c: MemoryBlocks, p: String) = vol(c).let { v -> v.find(p)?.let { v.bytes(it) } }

    /** A newer release made out of the kit in the app: another program, one recipe changed, one film more. */
    private fun next(cam: String, version: String, ml: Boolean = false, change: (LinkedHashMap<String, ByteArray>) -> Unit = {}): File {
        val top = "Filmback-${if (cam == "R") "EOSR" else "5DC"}-$version/"; val all = LinkedHashMap<String, ByteArray>()
        ZipFile(File(Rig.root, "core/src/test/kits/" + if (cam == "R") "eosr.zip" else "5d.zip")).use { z -> for (e in z.entries()) if (!e.isDirectory) all[top + e.name.substringAfter('/')] = z.getInputStream(e).use { it.readBytes() } }
        val m = top + if (cam == "R") "card/ML/modules/filmback.mo" else "card/FILMBACK/FILMBACK.BIN"; all[m] = all.getValue(m) + ByteArray(64) { version.hashCode().toByte() }
        all["${top}card/FILMBACK/FILMS/TRIX400.FLM"]!!; all["${top}card/FILMBACK/FILMS/GOLD200.FLM"] = film("Gold 200", "SAT 111\n"); all["${top}card/FILMBACK/FILMS/NEWFILM.FLM"] = film("New Film")
        val order = "${top}card/FILMBACK/FILMS/ORDER.TXT"; all[order] = "NEWFILM.FLM\n".toByteArray() + all.getValue(order)
        all["${top}card/${Release.PATH}"] = "Filmback\nversion $version\ncamera $cam\nfirmware ${if (cam == "R") "1.8.0" else "1.1.1"}\nfilms 0.6.0\nsource https://github.com/au12/x 123\nmood fine\n".toByteArray()
        if (ml) { val a = "${top}card/autoexec.bin"; all[a] = all.getValue(a) + ByteArray(512) { 7 }; all["${top}card/ML/fonts/new.rbf"] = ByteArray(900) { 3 } }
        change(all)
        all["${top}films-known.txt"] = (shipped + "\n" + all.filterKeys { "/FILMS/" in it }.map { (p, b) -> "${Kit.cksum(b)} ${b.size} ${p.substringAfterLast('/')}" }.joinToString("\n")).toByteArray()
        return File.createTempFile("rel", ".zip").also { f -> ZipOutputStream(f.outputStream()).use { z -> for ((n, b) in all) { z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } } }
    }
    /** As the app had it before: it doesn't say what it is, and has fewer films in the 5D. */
    private fun before(cam: String, id: String = "old"): Kit { val k = if (cam == "R") Rig.eosr else Rig.five; val prog = if (cam == "R") "ML/modules/filmback.mo" else "FILMBACK/FILMBACK.BIN"
        return Kit(id, "Filmback", cam, k.files.filterKeys { p -> !p.equals(Release.PATH, true) && !(id == "5d" && p.endsWith(".FLM", true) && p.substringAfterLast('/').dropLast(4) !in Update.FIRST.split(' ')) }.mapValues { (p, b) -> if (p.equals(prog, true)) b + ByteArray(32) else b }, k, false) }
    private fun add(l: Library, f: File, n: String) = l.add(f, l.inspect(f, n) as Incoming.Build)

    @Test fun versions() {
        val l = listOf(null, "test3", "0.1.0-test3", "0.1.0-test4", "0.1.0-test12", "0.1.0", "0.5.0", "0.6.0-rc1", "0.6.0-test4", "0.6.0", "0.6.1", "0.10.0", "1.0", "1.0.1")
        for (i in l.indices) for (k in l.indices) assertEquals(i.compareTo(k), Release.compare(l[i], l[k]).coerceIn(-1, 1), "${l[i]} ${l[k]}")
        assertEquals(0, Release.compare("1.0", "1.0.0"))
        val r = Release.read("Filmback\r\nversion 0.6.0-test4\r\ncamera r\r\nfirmware 1.8.0\r\nlantern 5.130 abc\r\nnew word\r\n".toByteArray())!!
        assertEquals(listOf("0.6.0-test4", "R", "1.8.0", "5.130 abc"), listOf(r.version, r.camera, r.firmware, r.lantern))
        for (bad in listOf("", "Something\nversion 1", "Filmback\n", "Filmback\nversion ../x y", "Filmback\nversion", "\u0000\u0001\u0002")) assertNull(Release.read(bad.toByteArray()), bad)
        for ((n, x) in listOf("Filmback-5DC-0.5.0.zip" to "5D 0.5.0", "Filmback-EOSR-0.1.0-test4 (2).zip" to "R 0.1.0-test4", "Filmback-EOSR-test3.zip" to "R test3", "Filmback-5DC-main.zip" to "5D main", "Filmback-5DC-.zip" to null, "Filmback-Films-0.5.0.zip" to null, "holiday.zip" to null)) assertEquals(x, Release.named(n)?.let { "${it.camera} ${it.version}" }, n)
    }

    private fun without(f: File) = File.createTempFile("old", ".zip").also { o -> ZipOutputStream(o.outputStream()).use { z -> ZipFile(f).use { i -> for (e in i.entries()) if (!e.isDirectory && !e.name.endsWith("VERSION.TXT")) { z.putNextEntry(ZipEntry(e.name)); z.write(i.getInputStream(e).use { it.readBytes() }); z.closeEntry() } } } }

    /** A card from an earlier version of the app: its list has the id of the app's own build, and that isn't in the app any more. */
    @Test fun earlierApp() {
        val l = lib()
        for ((cam, id) in listOf("R" to "eosr", "5D" to "5d")) for (blank in listOf("exfat-8", "fat32-32")) {
            val old = before(cam, id); val c = Practice.blank(blank); Practice.fill(c, 4, 4, 50_000); Rig.apply(Checkup(c, old).overlay, c); val n = Films.list(vol(c)).size
            change(c) { v -> Films.set(v, Films.list(v).filter { it.file != "PROVIA.FLM" }, old) }
            val photos = Rig.photos(c); val k = l.kit(add(l, File(Rig.root, "core/src/test/kits/" + if (cam == "R") "eosr.zip" else "5d.zip"), "x.zip").id); assertTrue(Checkup(c, k).issues.isEmpty(), "$cam: a card that works isn't broken")
            val s = Update.look(vol(c), k, null); assertTrue(s.program && s.early); assertEquals(1, s.off, "$cam ${s.fresh}"); assertEquals(35 - n, s.fresh.size); assertEquals(0, s.lantern)
            change(c) { Update.apply(it, k, null, s.advice) }; assertEquals(photos, Rig.photos(c)); assertEquals(34, Films.list(vol(c)).size)
            assertTrue(Checkup(c, k).healthy, Checkup(c, k).findings.map { it.id + it.detail }.toString()); assertTrue(Update.look(vol(c), k, k).let { it.nothing && it.off == 1 })
        }
    }

    @Test fun recognized() {
        val l = lib()
        for (cam in listOf("R", "5D")) {
            val i = l.inspect(next(cam, "0.9.0"), "whatever (1).zip") as Incoming.Build
            assertEquals(listOf("Filmback 0.9.0", cam, "0.9.0", if (cam == "R") "1.8.0" else "1.1.1"), listOf(i.pack!!.name, i.pack!!.camera, i.pack!!.version, i.pack!!.firmware)); assertTrue(i.pack!!.filmback)
        }
        // from before there was a file about it
        val old = l.inspect(File(Rig.root, "core/src/test/kits/5d.zip").let { without(it) }, "Filmback-5DC-0.5.0.zip") as Incoming.Build; assertEquals("Filmback 0.5.0" to "0.5.0", old.pack!!.name to old.pack!!.version)
        assertEquals("test3", (l.inspect(without(File(Rig.root, "core/src/test/kits/eosr.zip")), "Filmback-EOSR-test3.zip") as Incoming.Build).pack!!.version)
        // kept, it is still that
        val p = add(l, next("R", "0.9.0"), "x.zip"); val again = Library(dir, emptyList()).find(p.id)!!; assertEquals("Filmback 0.9.0" to "0.9.0", again.name to again.version)
    }

    private fun films() = File.createTempFile("films", ".zip").also { f -> ZipOutputStream(f.outputStream()).use { z ->
        val t = "Filmback-Films-0.7.0/"; val all = linkedMapOf("GOLD200.FLM" to film("Gold 200", "SAT 111\n"), "NEWFILM.FLM" to film("New Film"), "ORDER.TXT" to "NEWFILM.FLM\nGOLD200.FLM\n".toByteArray())
        for ((n, b) in all.mapKeys { "card/FILMBACK/FILMS/${it.key}" } + mapOf("VERSION.TXT" to "Filmback\nversion 0.7.0\ncamera any\nfilms 0.7.0\n".toByteArray(), "LICENSE-films.md" to ByteArray(9) { 65 },
            "films-known.txt" to (shipped + all.map { (n, b) -> "\n${Kit.cksum(b)} ${b.size} $n" }.joinToString("")).toByteArray())) { z.putNextEntry(ZipEntry(t + n)); z.write(b); z.closeEntry() } } }

    /** Whole or in parts, on both cameras: photos, settings, own films and their order stay, and the next check finds nothing wrong. */
    @Test fun updated() {
        val l = lib()
        for ((cam, blank, hand) in listOf(Triple("R", "exfat-128", false), Triple("R", "fat32-32", true), Triple("5D", "fat32-1", false), Triple("5D", "exfat-8", true))) for (pieces in listOf(setOf(Piece.PROGRAM, Piece.FILMS), setOf(Piece.PROGRAM), setOf(Piece.FILMS))) {
            val what = "$cam $blank $pieces"; val was = before(cam)
            val c = Practice.blank(blank); Practice.fill(c, 4, 4, 50_000)
            if (hand) raw(c) { v -> was.install(v); Flags.write(v, Flags.State.START) } else Rig.apply(Checkup(c, was).overlay, c)
            // a film of one's own, one changed, one taken off, the module off, a setting
            change(c) { v -> val f = Films.list(v).filter { it.file != "PROVIA.FLM" }.map { if (it.file == "VELVIA50.FLM") Film.read(it.file, it.bytes + "# mine\n".toByteArray())!! else it }; Films.set(v, listOf(Film.read("MINE.FLM", film("Mine"))!!) + f.reversed(), was) }
            raw(c) { v -> v.write("FILMBACK/STATE.DAT", ByteArray(500) { 9 }); if (cam == "R") { v.write("ML/SETTINGS/magic.cfg", "x = 1\n".toByteArray()); Modules(v).switch("filmback", false); Modules(v).switch("lua", true); v.write("ML/modules/mfnec.mo", LibraryTest.module("printf")) } }
            val photos = Rig.photos(c); val before = Films.list(vol(c)).map { it.file }; val k = l.kit(add(l, next(cam, "0.6.0"), "x.zip").id)
            val look = Update.look(vol(c), k, was)
            assertEquals(listOf(null, "0.6.0", true, 0, false, listOf("New Film"), 1, 1), listOf(look.has, look.version, look.program, look.lantern, look.needs, look.fresh, look.own, look.off), what); assertTrue("Gold 200" in look.better || "Kodak Gold 200" in look.better || look.better.size == 1, "${look.better}")
            assertEquals(setOf(Piece.PROGRAM, Piece.FILMS), look.advice); assertTrue(look.early)
            if (pieces == setOf(Piece.FILMS)) { assertFailsWith<CardError> { Update.apply(vol(c), k, was, pieces) }; raw(c) { v -> v.write(Release.PATH, "Filmback\nversion 0.5.9\n".toByteArray()) } }
            change(c) { Update.apply(it, k, was, pieces) }
            val v = vol(c); assertEquals(photos, Rig.photos(c), what)
            val mo = if (cam == "R") "ML/modules/filmback.mo" else "FILMBACK/FILMBACK.BIN"; assertEquals(Piece.PROGRAM in pieces, bytes(c, mo).contentEquals(k.files.entries.first { it.key.equals(mo, true) }.value), what)
            val on = Films.list(v); assertEquals((if (Piece.FILMS in pieces) before + "NEWFILM.FLM" else before), on.map { it.file }, what); assertTrue(String(on.first { it.file == "VELVIA50.FLM" }.bytes).endsWith("# mine\n")); assertNotNull(v.find("FILMBACK/STATE.DAT"))
            assertEquals(Piece.FILMS in pieces, String(on.first { it.file == "GOLD200.FLM" }.bytes).contains("SAT 111"))
            if (cam == "R") { assertNotNull(v.find("ML/SETTINGS/magic.cfg")); assertEquals(setOf("lua"), Modules(v).list().filter { it.on }.map { it.name }.toSet()); assertNotNull(v.find("ML/modules/mfnec.mo")) }
            // it is that release now, and no check takes it back or asks for more
            val m = OnCard.installed(v)!!; val now = if (Piece.PROGRAM in pieces) k else was; assertEquals(now.id, m.id, what)
            val up = Checkup(c, now); assertTrue(up.healthy, "$what " + up.findings.map { it.id + " " + it.detail })
            val then = Update.look(vol(c), k, now); assertEquals(Piece.PROGRAM !in pieces, then.program, what); assertEquals(Piece.FILMS !in pieces, then.films, "$what ${then.fresh} ${then.better}")
            // what a phone damages is put right again
            if (Piece.PROGRAM in pieces) { raw(c) { x -> x.write(mo, ByteArray(700)) }; val r = Checkup(c, now); assertFalse(r.healthy, "$what ${OnCard.installed(vol(c))!!.files.keys.filter { "ilmback" in it || "BACK/F" in it }.take(5)} ${r.findings.map { it.id + it.detail }}"); Rig.apply(r.overlay, c); assertContentEquals(k.files.entries.first { it.key.equals(mo, true) }.value, bytes(c, mo)) }
            // and all of it can be taken off
            change(c) { OnCard.uninstall(it, OnCard.installed(it), true) }; assertNull(vol(c).find(mo)); assertNull(vol(c).find("autoexec.bin")); assertEquals(photos, Rig.photos(c))
        }
    }

    /** A release with another Magic Lantern: with it or without, and a module of one's own that wouldn't fit. */
    @Test fun lantern() {
        val l = lib(); val was = before("R"); val k = l.kit(add(l, next("R", "0.7.0", ml = true), "x.zip").id)
        for (with in listOf(true, false)) {
            val c = Practice.blank("exfat-8"); Practice.fill(c, 3, 3, 50_000); Rig.apply(Checkup(c, was).overlay, c); raw(c) { v -> v.write("ML/modules/own.mo", LibraryTest.module("printf")); Modules(v).switch("own", true) }
            val s = Update.look(vol(c), k, was); assertEquals(2, s.lantern); assertFalse(s.needs); assertEquals(emptyList(), s.clash); assertTrue(Piece.LANTERN in s.advice)
            change(c) { Update.apply(it, k, was, if (with) s.advice else s.advice - Piece.LANTERN) }
            val id = OnCard.installed(vol(c))!!.id; assertEquals(if (with) k.id else "old", id); assertEquals(with, vol(c).find("ML/fonts/new.rbf") != null); assertTrue(Modules(vol(c)).list().first { it.name == "own" }.on)
            val its = if (with) k else was; val up = Checkup(c, its); assertTrue(up.healthy, "$with " + up.findings.map { it.id + it.detail }); assertEquals("0.7.0", Release.of(vol(c))!!.version)
            assertEquals(!with, Update.look(vol(c), k, its).lantern > 0)
            change(c) { OnCard.uninstall(it, OnCard.installed(it), false) }; assertEquals(emptyList(), listOf("ML/modules/filmback.mo", "ML/modules/R_180.sym", "autoexec.bin").filter { vol(c).find(it) != null })
        }
        // one that the new functions don't cover, and a program that needs them
        val wide = l.kit(add(l, next("R", "0.8.0") { a -> val sym = a.keys.first { it.endsWith(".sym") }; a[sym] = String(a.getValue(sym)).replace(Regex("(?m)^.* bmp_printf$\n?"), "").toByteArray() + "00001000 brand_new\n".toByteArray(); val m = a.keys.first { it.endsWith("filmback.mo") }; a[m] = LibraryTest.module("brand_new") }, "x.zip").id)
        val c = Practice.blank("exfat-8"); Rig.apply(Checkup(c, was).overlay, c); raw(c) { v -> v.write("ML/modules/own.mo", LibraryTest.module("bmp_printf")); Modules(v).switch("own", true) }
        val s = Update.look(vol(c), wide, was); assertTrue(s.needs); assertEquals(listOf("own"), s.clash); assertFailsWith<CardError> { Update.apply(vol(c), wide, was, setOf(Piece.PROGRAM)) }
        change(c) { Update.apply(it, wide, was, setOf(Piece.PROGRAM, Piece.LANTERN)) }; assertFalse(Modules(vol(c)).list().first { it.name == "own" }.on)
    }

    @Test fun filmsAlone() {
        val l = lib(); val i = l.inspect(films(), "Filmback-Films-0.7.0.zip") as Incoming.Films; assertEquals("0.7.0", i.version); assertNull(i.camera); assertEquals(3, i.kit.files.size)
        val was = before("R"); val c = Practice.blank("exfat-8"); Rig.apply(Checkup(c, was).overlay, c); raw(c) { v -> v.write(Release.PATH, "Filmback\nversion 0.6.0\n".toByteArray()) }
        val s = Update.look(vol(c), i.kit, was); assertFalse(s.program); assertEquals(listOf("New Film"), s.fresh); assertEquals(1, s.better.size); assertEquals(setOf(Piece.FILMS), s.advice)
        change(c) { Update.apply(it, i.kit, was, setOf(Piece.FILMS)) }; assertEquals("NEWFILM.FLM", Films.list(vol(c))[0].file); assertEquals("old", OnCard.installed(vol(c))!!.id)
        val up = Checkup(c, was); assertTrue(up.healthy, up.findings.map { it.id + it.detail }.toString()); assertTrue(Update.look(vol(c), i.kit, was).nothing)
        // the source code of it has no folder that belongs on a card
        val src = File.createTempFile("src", ".zip").also { f -> ZipOutputStream(f.outputStream()).use { z -> z.putNextEntry(ZipEntry("Filmback-0.5.0/films/GOLD200.FLM")); z.write(film("x")); z.closeEntry(); z.putNextEntry(ZipEntry("Filmback-0.5.0/match/a.c")); z.closeEntry() } }
        assertTrue("source code" in (l.inspect(src, "Filmback-0.5.0.zip") as Incoming.No).why)
    }

    /** The files of the release itself, if they are at hand. */
    @Test fun real() {
        val d = File(System.getenv("FILMBACK_RELEASES") ?: return); val l = lib()
        for (f in d.listFiles().orEmpty().filter { it.name.endsWith(".zip") }.sorted()) when (val i = l.inspect(f, f.name)) {
            is Incoming.Build -> { val p = l.add(f, i); val k = l.kit(p.id); val was = System.getenv("FILMBACK_BEFORE")?.let { File(it, if (p.camera == "R") "eosr.zip" else "5d.zip") }?.let { Kit.read("was", "Filmback", p.camera, it.inputStream()).knowing(shipped.lines().toSet()) } ?: before(p.camera); assertEquals(emptyMap(), p.unfit)
                for (blank in listOf("exfat-8", "fat32-32")) { val c = Practice.blank(blank); Practice.fill(c, 4, 4, 50_000); Rig.apply(Checkup(c, was).overlay, c); val photos = Rig.photos(c); val s = Update.look(vol(c), k, was)
                    println("    ${f.name}: ${p.name}, ${p.camera}, ${p.firmware}, ${p.version}; program ${s.program}, lantern ${s.lantern}, needs ${s.needs}, new films ${s.fresh.size}, newer ${s.better.size}, own ${s.own}, over ${s.over}")
                    change(c) { Update.apply(it, k, was, s.advice) }; assertEquals(photos, Rig.photos(c)); assertEquals(p.id, OnCard.installed(vol(c))!!.id); val up = Checkup(c, k); assertTrue(up.healthy, up.findings.map { it.id + it.detail }.toString()); assertTrue(Update.look(vol(c), k, k).nothing); assertEquals(35, Films.list(vol(c)).size)
                    val o = Films.list(vol(c)).map { it.file }; assertEquals(String(k.files.entries.first { it.key.endsWith("ORDER.TXT") }.value).lines().filter { it.isNotBlank() }, o)
                    // and onto a card that has nothing yet
                    val n = Practice.blank(blank); Rig.apply(Checkup(n, k).overlay, n); assertTrue(Checkup(n, k).healthy); assertTrue(Update.look(vol(n), k, k).nothing) } }
            is Incoming.Films -> { println("${f.name}: ${i.version}, ${i.kit.files.size} files"); assertEquals(36, i.kit.files.size) }
            else -> fail(f.name + ((i as? Incoming.No)?.why ?: ""))
        }
    }
}
