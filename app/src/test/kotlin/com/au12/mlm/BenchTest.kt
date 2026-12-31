package com.au12.mlm

import android.os.Looper
import com.au12.mlm.core.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import java.util.Random

/** The app with a reader that is a program: plugged in, asked for, a card in and out, the cable pulled in the middle. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BenchTest {
    private val app get() = RuntimeEnvironment.getApplication() as App

    private class Socket : Ports {
        override val possible = true
        var reader: FakeReader? = null; var ok = false; var asked = 0; var n = 0
        lateinit var changed: (Port, Boolean) -> Unit; lateinit var answered: (Port) -> Unit
        private fun port() = Port("reader$n", "a program", null)
        override fun listen(changed: (Port, Boolean) -> Unit, answered: (Port) -> Unit) { this.changed = changed; this.answered = answered }
        override fun find() = if (reader == null) null else port()
        override fun allowed(p: Port) = ok
        override fun ask(p: Port) { asked++ }
        override fun open(p: Port) = reader
        fun plug(r: FakeReader) { n++; reader = r; changed(port(), true) }
        fun pull() { val p = port(); reader = null; ok = false; changed(p, false) }
        fun answer(yes: Boolean) { ok = yes; answered(port()) }
    }

    private fun wait(b: Bench, what: String, until: (UiState) -> Boolean) {
        val end = System.currentTimeMillis() + 40_000
        while (true) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300))
            if (until(b.ui.value)) return
            assertTrue("waited for $what: ${b.ui.value}", System.currentTimeMillis() < end)
            Thread.sleep(10)
        }
    }
    /** The card has been looked at, which happens by itself. */
    private fun seen(b: Bench, what: String = "the card") = wait(b, what) { it.card != null && it.busy == null }
    /** Somebody asks for a check. */
    private fun checked(b: Bench): CardInfo { b.check(); wait(b, "the check") { it.check != null && it.busy == null }; assertNull(b.ui.value.trouble); return b.ui.value.check!! }
    /** Everything that the timer would do in ten seconds. */
    private fun idle() = repeat(10) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1)); Thread.sleep(10) }
    /** A build comes from outside, and is kept. */
    private fun add(b: Bench, f: java.io.File, name: String): String { b.arrived(listOf(android.net.Uri.fromFile(f) to name), true); wait(b, "the look at it") { it.arrival != null && it.shelving == null }; assertNull(b.ui.value.arrival!!.why, b.ui.value.arrival!!.why); b.keep(); wait(b, "the shelf") { it.made != null && it.shelving == null && it.arrival == null }; return b.ui.value.made!!.also { b.opened() } }
    private fun plan(b: Bench, id: String) { b.pick(id); wait(b, "the plan") { it.busy == null && it.check != null && it.planning && it.pack?.id == id }; assertNull(b.ui.value.trouble) }
    private fun install(b: Bench, id: String) { plan(b, id); b.fix(); wait(b, "the installation") { it.busy == null && it.done != null }; assertNull(b.ui.value.trouble); assertTrue(b.ui.value.justSet) }
    private fun file(vararg l: Pair<String, ByteArray>) = java.io.File.createTempFile("build", ".zip").also { f -> java.util.zip.ZipOutputStream(f.outputStream()).use { z -> for ((n, d) in l) { z.putNextEntry(java.util.zip.ZipEntry(n)); z.write(d); z.closeEntry() } } }
    private fun kit() = Kit.read("eosr", "Filmback", "EOS R", java.io.File(KITS, "eosr.zip").inputStream())
    private fun photos(c: MemoryBlocks): Map<String, Int> { val v = Opening(Overlay(c)).volume!!; return v.list(v.find("DCIM")!!).nodes.filter { it.dir }.flatMap { v.list(it).nodes }.associate { it.name to v.bytes(it).contentHashCode() } }

    @Test fun cardProblemOnTheGo() {
        val s = Socket(); val b = Bench(app, app.record, s)
        assertEquals(ReaderState.NONE, b.ui.value.reader)
        val r = FakeReader(null, Random(3), 400) // it stumbles now and then
        s.plug(r); wait(b, "the question") { it.reader == ReaderState.ASKING }; assertEquals(0, s.asked)
        b.allowReader(); assertEquals(1, s.asked)
        s.answer(false); wait(b, "the no") { it.reader == ReaderState.REFUSED }
        b.allowReader(); s.answer(true)
        wait(b, "the reader") { it.reader == ReaderState.EMPTY }
        assertEquals("Fake    Reader", b.ui.value.readerName)

        val card = Practice.card(kit(), true)
        val was = card.writes; r.card = card; r.attention = true
        wait(b, "the card") { it.disk != null }
        seen(b); assertEquals("a look says nothing about repairs", Mood.READY, b.ui.value.mood); assertNull(b.ui.value.check); assertEquals("and writes nothing", was, card.writes)
        idle(); assertNull("no check starts by itself", b.ui.value.check)
        val c = b.ui.value.also { checked(b) }.let { b.ui.value }
        assertTrue(b.log().any { it.tag == "STEP" })
        assertEquals(Cameras.byId("R"), c.camera); assertFalse(c.check!!.good); assertTrue(c.check!!.fixable)
        val before = photos(card); assertEquals(21, before.size)

        // the cable comes out in the middle of the repair
        card.pullAfter = 9
        b.wish(b.ui.value.wish.copy(phone = true)); wait(b, "the plan") { it.busy == null }
        b.fix(); wait(b, "the cable") { it.reader == ReaderState.NONE && it.busy == null }
        assertTrue("the page says what to do", b.ui.value.torn)
        s.pull(); card.pullAfter = -1
        s.plug(FakeReader(card)); s.answer(true)
        wait(b, "the cut-off job") { it.unfinished && it.busy == null }; assertFalse(b.ui.value.torn)
        b.finish(true); wait(b, "the rest") { it.busy == null && !it.unfinished }
        assertNull(b.ui.value.trouble); checked(b).let { k -> assertTrue(k.findings.joinToString { it.what }, k.good); assertEquals("nothing is lost any more", 0, k.lost) }
        assertTrue(b.ui.value.card!!.starts)
        val after = photos(card); assertEquals(24, after.size); for ((n, h) in before) assertEquals(h, after[n])

        // the mark off and on, then undone
        b.starts(false); wait(b, "the mark off") { it.busy == null && it.card?.starts == false }
        assertTrue(b.ui.value.card!!.off); assertEquals(Mood.READY, b.ui.value.mood)
        b.starts(true); wait(b, "the mark on") { it.busy == null && it.card?.starts == true }
        b.undo(); wait(b, "the undo") { it.busy == null && it.card?.starts == false }
        assertNull(b.ui.value.trouble)

        // another card
        s.reader!!.card = null; wait(b, "the card out") { it.reader == ReaderState.EMPTY && it.card == null }
        s.reader!!.card = MemoryBlocks(4_000_000); seen(b, "an empty card")
        assertTrue(b.ui.value.card!!.empty); assertFalse(b.ui.value.card!!.readable); assertEquals(Mood.UNREADABLE, b.ui.value.mood)
        // two cards swapped by a quick hand: the app must not take the one for the other
        s.reader!!.swap(Practice.card(kit(), true)); wait(b, "the quick card") { it.busy == null && it.card?.readable == true }; assertEquals(24, checked(b).photos)
        val quick = Practice.blank("exfat-8"); val written = quick.writes; s.reader!!.swap(quick)
        b.fix(); wait(b, "the refusal") { it.busy == null && (it.trouble != null || it.check == null) }
        repeat(5) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1)); Thread.sleep(10) }
        assertEquals(written, quick.writes)
        val report = app.record.report(b.ui.value) { _, _ -> null }.readText()
        assertTrue(report, "cut off" in report)
    }

    /** A new card, a camera picked by hand, everything installed. */
    @Test fun newCard() {
        val s = Socket(); val b = Bench(app, app.record, s, github()); val card = Practice.blank("exfat-8"); val new = card.writes
        val ml = add(b, java.io.File(KITS, "eosr-ml.zip"), "Magic Lantern 5.130 R.zip")
        s.ok = true; s.plug(FakeReader(card)); seen(b); assertNull(b.ui.value.camera); assertNull(b.ui.value.again)
        b.camera(Cameras.byId("R")); wait(b, "the choice") { it.busy == null && it.camera == Cameras.byId("R") }; assertEquals(new, card.writes)
        plan(b, ml); assertTrue(b.ui.value.check!!.fresh); assertEquals(Mood.READY, b.ui.value.mood); assertEquals("a plan writes nothing", new, card.writes); assertFalse(b.ui.value.card!!.lantern)
        b.unplan(); assertNull(b.ui.value.check); assertNull(b.ui.value.pick)
        install(b, ml); assertTrue(b.ui.value.done!!, b.ui.value.done!!.endsWith("is on the card")); assertTrue(b.ui.value.written)
        val v = Opening(Overlay(card)).volume!!
        assertEquals(Flags.State.START, Flags.read(v))
        for ((n, d) in kit().mlOnly().files) assertArrayEquals(n, d, v.bytes(v.find(n)!!))
        b.openModules(); wait(b, "the modules") { it.modules != null && it.busy == null }
        assertTrue(b.ui.value.modules!!.all { it.fits }); assertEquals(listOf("filmback"), b.ui.value.optional); assertEquals(Cameras.byId("R"), b.ui.value.mine)
        assertEquals(ml, b.ui.value.card!!.installed!!.id)

        // why doesn't it start? Nothing is wrong
        b.diagnose(); wait(b, "the look") { it.start != null && it.busy == null }
        assertTrue(b.ui.value.start!!.joinToString { it.what + it.ok }, b.ui.value.start!!.size > 4 && b.ui.value.start!!.none { it.ok == false }); assertNotNull("the page stays", b.ui.value.done)
        // the optional module, on its own tap
        b.fetch("R"); wait(b, "the download") { it.fetching == null && it.made != null }; val film = b.ui.value.made!!; b.opened(); assertTrue(b.ui.value.updates(b.ui.value.packs!!.first { it.id == film }))
        val l = changes(b, film); assertEquals(0, l.lantern); assertEquals(35, l.fresh.size); assertEquals(0, l.off); assertFalse(l.needs)
        b.update(film, l.advice); wait(b, "the update") { it.busy == null && it.card?.release == "0.1.0" }; b.openModules(); wait(b, "Filmback") { it.busy == null && it.modules.orEmpty().any { m -> m.name == "filmback" && m.on } }; assertNull(b.ui.value.trouble)
        assertTrue(checked(b).good); b.unplan(); wait(b, "the look") { it.busy == null }; assertTrue(b.ui.value.card!!.filmback); assertEquals(film, b.ui.value.card!!.installed!!.id); assertEquals("Filmback 0.1.0", b.ui.value.card!!.installed!!.name); assertEquals(emptyList<String>(), b.ui.value.optional)

        fun on() = Modules(Opening(Overlay(card)).volume!!).list().filter { it.on }.map { it.name }.toSet()
        b.safe(true); wait(b, "all modules off") { it.busy == null && it.resting.isNotEmpty() }; assertEquals(emptySet<String>(), on())
        b.safe(false); wait(b, "the modules on") { it.busy == null && it.resting.isEmpty() }; assertEquals(setOf("filmback"), on())

        // settings on the phone, and back
        b.saveSettings("My  settings"); wait(b, "the settings") { it.busy == null && it.backups.size == 1 }; assertEquals("My settings", b.ui.value.backups[0].name)
        b.switchModule("filmback", false); wait(b, "the switch") { it.busy == null }; assertEquals(emptySet<String>(), on())
        b.restoreSettings(b.ui.value.backups[0].id); wait(b, "the old settings") { it.busy == null }; assertEquals(setOf("filmback"), on())
        b.deleteSettings(b.ui.value.backups[0].id); assertEquals(0, b.ui.value.backups.size)

        // Magic Lantern alone, and back to what was there before, to the byte
        fun all() = Opening(Overlay(card)).volume!!.let { v -> val out = java.util.TreeMap<String, Int>(); fun go(d: Node, p: String) { for (n in v.list(d).nodes) if (n.dir) go(n, "$p${n.name}/") else if (!n.name.equals("MLM.TXT", true)) out["$p${n.name}"] = v.bytes(n).contentHashCode() }; go(v.root, ""); out }
        val was = all()
        install(b, ml); assertEquals(ml, b.ui.value.card!!.installed!!.id); assertNull(Opening(Overlay(card)).volume!!.find("ML/modules/filmback.mo")); assertTrue(checked(b).good); b.unplan(); wait(b, "the look") { it.busy == null }; assertEquals("its folder is left, but Filmback isn't", false, b.ui.value.card!!.filmback)
        val back = b.ui.value.before!!; assertTrue(back.name, back.name.startsWith("Setup of "))
        b.goBack(); wait(b, "the way back") { it.busy == null && it.check != null && it.pack?.id == back.id }; b.fix(); wait(b, "it back") { it.busy == null && it.done != null }; assertNull(b.ui.value.trouble); assertEquals(was, all())
        install(b, ml)

        // and off again. The card doesn't ask to have it back
        b.uninstall(false); wait(b, "the removal") { it.busy == null && it.card?.installed == null }
        assertNull(Opening(Overlay(card)).volume!!.find("ML")); assertFalse(b.ui.value.card!!.starts); assertTrue(checked(b).good)
    }

    /** Filmback's release from GitHub, for a card that has an older one: named, kept, its parts seen, and put on. Then the films alone. */
    @Test fun release() {
        val s = Socket(); val b = Bench(app, app.record, s, github()); val card = Practice.blank("exfat-8"); com.au12.mlm.core.Practice.fill(card, 3, 3, 50_000)
        s.ok = true; s.plug(FakeReader(card)); seen(b)
        b.camera(Cameras.byId("5D")); seen(b); assertNull(b.ui.value.pack)
        b.fetch("5D"); wait(b, "the download") { it.fetching == null && it.made != null }; val first = b.ui.value.made!!; b.opened(); install(b, first)
        assertEquals("0.6.0", b.ui.value.card!!.release); assertNull(b.ui.value.newer)
        fun zip(vararg more: Pair<String, ByteArray>, kit: Boolean = true) = java.io.File.createTempFile("rel", ".zip").also { f -> java.util.zip.ZipOutputStream(f.outputStream()).use { z ->
            val all = LinkedHashMap<String, ByteArray>(); if (kit) java.util.zip.ZipInputStream(java.io.File(KITS, "5d.zip").inputStream()).use { i -> while (true) { val e = i.nextEntry ?: break; if (!e.isDirectory) all["x/" + e.name.substringAfter('/')] = i.readBytes() } }
            for ((n, d) in more) all["x/$n"] = d; for ((n, d) in all) { z.putNextEntry(java.util.zip.ZipEntry(n)); z.write(d); z.closeEntry() } } }
        val prog = ByteArray(200_000) { (it * 3).toByte() }; val film = "NAME New One\nCONTRAST 110\n".toByteArray()
        val f = zip("card/FILMBACK/FILMBACK.BIN" to prog, "card/FILMBACK/FILMS/NEWONE.FLM" to film, "card/FILMBACK/VERSION.TXT" to "Filmback\nversion 0.6.5\ncamera 5D\nfirmware 1.1.1\nfilms 0.5.0\n".toByteArray())
        b.arrived(listOf(android.net.Uri.fromFile(f) to "Filmback-5DC-0.6.5 (1).zip"), true); wait(b, "the look at it") { it.arrival != null && it.shelving == null }
        assertEquals(listOf("Filmback 0.6.5", "0.6.5", "5D"), b.ui.value.arrival!!.let { listOf(it.name, it.pack!!.version, it.pack!!.camera) })
        b.keep(); wait(b, "the shelf") { it.made != null && it.shelving == null }; val id = b.ui.value.made!!; b.opened(); assertEquals(id, b.ui.value.newer?.id)
        val l = changes(b, id); assertEquals(setOf(com.au12.mlm.core.Piece.PROGRAM, com.au12.mlm.core.Piece.FILMS), l.advice); assertEquals(listOf("New One"), l.fresh)
        b.update(id, l.advice); wait(b, "the update") { it.busy == null && it.card?.release == "0.6.5" }; assertNull(b.ui.value.trouble)
        fun now(p: String) = Opening(Overlay(card)).volume!!.let { v -> v.bytes(v.find(p)!!) }
        assertArrayEquals(prog, now("FILMBACK/FILMBACK.BIN")); assertEquals(id, b.ui.value.card!!.installed!!.id); assertTrue(checked(b).good); b.unplan(); wait(b, "the look") { it.busy == null }; assertNull(b.ui.value.newer); assertTrue(changes(b, id).nothing)
        // the films alone, straight onto the card
        b.arrived(listOf(android.net.Uri.fromFile(zip("card/FILMBACK/FILMS/OTHER.FLM" to "NAME Other\n".toByteArray(), "VERSION.TXT" to "Filmback\nversion 0.7.0\ncamera any\n".toByteArray(), kit = false)) to "Filmback-Films-0.7.0.zip"), true)
        wait(b, "the films") { it.arrival?.kind == Arrival.Kind.FILMS && it.shelving == null }; assertEquals(listOf("Other"), changes(b, null).fresh)
        b.update(null, setOf(com.au12.mlm.core.Piece.FILMS)); wait(b, "them on the card") { it.busy == null && it.arrival == null && it.message?.startsWith("Films 0.7.0") == true }; assertEquals("NAME Other\n", String(now("FILMBACK/FILMS/OTHER.FLM"))); assertTrue(checked(b).good)
        b.undo(); wait(b, "the undo") { it.busy == null && Opening(Overlay(card)).volume!!.find("FILMBACK/FILMS/OTHER.FLM") == null }
    }

    /** GitHub, as it answers: the way it should, and every other way. Nothing half is ever kept. */
    @Test fun downloads() {
        val b = Bench(app, app.record, Socket(), github(cut = true)); wait(b, "the library") { it.packs?.size == 1 }
        fun said(b: Bench, what: String): String { b.fetch("5D"); wait(b, what) { it.fetching == null && it.unfetched != null }; assertNull(b.ui.value.made); assertEquals(1, b.ui.value.packs!!.size); return b.ui.value.unfetched.orEmpty() }
        assertTrue("lost" in said(b, "a short one"))
        for ((g, w) in listOf(github(wrong = true) to "isn't whole", Fetch(1) { throw java.net.UnknownHostException("api") } to "can't be reached", Fetch(1) { throw java.net.SocketTimeoutException() } to "too long", Fetch(1) { throw java.net.SocketException("reset") } to "lost", Fetch(1) { throw javax.net.ssl.SSLHandshakeException("no") } to "safe connection",
            Fetch { Fetch.Answer(403, 0, "".byteInputStream()) } to "too many", Fetch { Fetch.Answer(404, 0, "".byteInputStream()) } to "no release", Fetch { Fetch.Answer(500, 0, "".byteInputStream()) } to "500", Fetch { Fetch.Answer(200, 3, "<ht".byteInputStream()) } to "makes no sense",
            Fetch { Fetch.Answer(200, 3, "{\"assets\":[]}".byteInputStream()) } to "no file", github(other = true) to "no file", github(often = true, wrong = true) to "isn't whole")) { val x = Bench(app, app.record, Socket(), g); wait(x, "the library") { it.packs?.size == 1 }; val m = said(x, w); assertTrue("$w: $m", w in m) }
        // somebody changes their mind
        val slow = Bench(app, app.record, Socket(), github(wait = 30)); wait(slow, "the library") { it.packs?.size == 1 }; slow.fetch("R"); wait(slow, "some of it") { (it.fetching?.got ?: 0) > 0 }; slow.stopFetch(); wait(slow, "the end") { it.fetching == null }; assertNull(slow.ui.value.unfetched); assertNull(slow.ui.value.made); assertFalse(java.io.File(app.cacheDir, "fetched").exists())
        // it works, also if the connection drops twice, and the second time there is nothing to do
        val c = Bench(app, app.record, Socket(), github(drops = 2)); wait(c, "the library") { it.packs?.size == 1 }; c.fetch("5D"); wait(c, "it") { it.fetching == null && it.made != null }; val id = c.ui.value.made; c.opened(); assertNull(c.ui.value.message)
        c.fetch("5D"); wait(c, "nothing new") { it.fetching == null && it.made != null }; assertEquals(id, c.ui.value.made); assertTrue("is on this phone already" in c.ui.value.message!!); assertEquals(2, c.ui.value.packs!!.size); c.delete(id!!); wait(c, "it gone") { it.packs?.size == 1 }
        // GitHub has had enough questions from this network: its page for people says the same
        val e = Bench(app, app.record, Socket(), github(often = true)); wait(e, "the library") { it.packs?.size == 1 }; for (x in listOf("R" to "0.1.0", "5D" to "0.6.0")) { e.fetch(x.first); wait(e, "it") { it.fetching == null && it.made != null }; assertEquals(x.second, e.ui.value.packs!!.first { it.id == e.ui.value.made }.release); e.delete(e.ui.value.made!!); e.opened(); wait(e, "it gone") { it.packs?.size == 1 } }
    }
    private val KITS = java.io.File("../core/src/test/kits")
    private fun changes(b: Bench, id: String?): com.au12.mlm.core.Update.Look { var l: com.au12.mlm.core.Update.Look? = null; kotlinx.coroutines.runBlocking { l = b.changes(id) }; return l!! }
    private fun github(cut: Boolean = false, wrong: Boolean = false, other: Boolean = false, wait: Long = 0, drops: Int = 0, often: Boolean = false): Fetch { var left = drops; return Fetch(1) { link ->
        if (left-- > 0) throw java.net.SocketException("reset")
        val five = "5DC" in link; val f = java.io.File(KITS, if (five) "5d.zip" else "eosr.zip").readBytes(); val repo = "au12/Filmback-${if (five) "5DC" else "EOSR"}"; val v = if (five) "0.6.0" else "0.1.0"; val n = "Filmback-${if (five) "5DC" else "EOSR"}-$v.zip"
        val sum = java.security.MessageDigest.getInstance("SHA-256").digest(if (wrong) ByteArray(3) else f).joinToString("") { "%02x".format(it) }
        when (link) {
            "https://github.com/$repo/releases/latest" -> Fetch.Answer(200, 1, "x".byteInputStream(), "https://github.com/$repo/releases/tag/v$v")
            "https://github.com/$repo/releases/expanded_assets/v$v" -> """<a href="/$repo/releases/download/v$v/$n" rel="nofollow"><span>$n</span></a> <span>sha256:$sum</span> <a href="/$repo/archive/refs/tags/v$v.zip">Source code</a>""".let { Fetch.Answer(200, -1, it.byteInputStream()) }
            "https://api.github.com/repos/$repo/releases/latest" -> if (often) Fetch.Answer(403, 0, "".byteInputStream()) else """{"tag_name":"v$v","assets":[{"name":"SHA256SUMS","size":9,"browser_download_url":"x"},{"name":"$n","size":${f.size},"digest":"sha256:$sum","browser_download_url":"https://github.com/${if (other) "somebody/else" else repo}/releases/download/v$v/$n"}]}""".let { Fetch.Answer(200, it.length.toLong(), it.byteInputStream()) }
            "https://github.com/$repo/releases/download/v$v/$n" -> Fetch.Answer(200, f.size.toLong(), object : java.io.FilterInputStream((if (cut) f.copyOf(f.size / 2) else f).inputStream()) { override fun read(b: ByteArray, o: Int, l: Int): Int { if (wait > 0) Thread.sleep(wait); return super.read(b, o, l) } })
            else -> throw AssertionError("nobody asked for $link")
        }
    } }

    /** A download from the browser, a bundle made of it, on a card for the 6D, and saved from there. */
    @Test fun fromTheBrowserToTheCard() {
        val s = Socket(); val b = Bench(app, app.record, s); val card = Practice.blank("fat32-1"); wait(b, "the library") { it.packs?.size == 1 }
        val zip = java.io.File.createTempFile("build", ".zip"); val auto = ByteArray(300_000) { (it * 7).toByte() }
        java.util.zip.ZipOutputStream(zip.outputStream()).use { z -> for ((n, d) in listOf("autoexec.bin" to auto, "ML-SETUP.FIR" to ByteArray(900) { 3 }, "ML/modules/6D_116.sym" to "00001000 printf\n".toByteArray(), "ML/fonts/argnor23.rbf" to ByteArray(999) { 1 }, "ML/scripts/hello.lua" to ByteArray(9) { 65 })) { z.putNextEntry(java.util.zip.ZipEntry(n)); z.write(d); z.closeEntry() } }
        b.arrived(listOf(android.net.Uri.fromFile(zip) to "magiclantern.2025-06-20.6D.116.zip"), true)
        wait(b, "the look at it") { it.arrival != null }; assertEquals("6D", b.ui.value.arrival!!.pack!!.camera); assertEquals(1, b.ui.value.packs!!.size)
        b.keep(); wait(b, "the shelf") { it.packs?.size == 2 && it.arrival == null && it.shelving == null }; val build = b.ui.value.made!!; b.opened()
        b.bundle(build, "Mine"); wait(b, "the bundle") { it.made != null && it.shelving == null }; val mine = b.ui.value.made!!
        b.file(mine); b.arrived(listOf(android.net.Uri.fromFile(java.io.File.createTempFile("mine", ".lua").also { it.writeText("x") }) to "mine.lua"), false); wait(b, "my script") { it.shelving == null && it.packs!!.first { p -> p.id == mine }.own.size == 1 }

        s.ok = true; s.plug(FakeReader(card)); seen(b); install(b, mine); assertEquals("6D", b.ui.value.camera!!.id)
        val v = Opening(Overlay(card)).volume!!; assertArrayEquals(auto, v.bytes(v.find("autoexec.bin")!!)); assertNotNull(v.find("ML/scripts/mine.lua")); assertEquals(Flags.State.START, Flags.read(v))
        b.saveCard("Copy", true); wait(b, "the copy") { it.busy == null && it.packs!!.any { it.name == "Copy" } }; assertEquals(build, b.ui.value.packs!!.first { it.name == "Copy" }.base)
        // the next card for this camera gets the same one offered
        s.reader!!.swap(Practice.blank("fat32-1")); wait(b, "another card") { it.busy == null && it.card?.lantern == false }
        b.camera(Cameras.byId("6D")); wait(b, "the offer") { it.busy == null && it.again != null }; assertEquals(mine, b.ui.value.again!!.id)
        b.delete(build); wait(b, "the empty shelf") { it.shelving == null && it.packs!!.size == 1 }
    }

    /** What stays behind, settings and logs, isn't a Magic Lantern. */
    @Test fun takenOffWithLogsLeft() {
        val b = Bench(app, app.record, Socket()); b.practice(true); seen(b, "the practice card"); checked(b)
        b.fix(); wait(b, "the repair") { it.busy == null && it.done != null }; assertTrue(b.ui.value.card!!.lantern)
        b.uninstall(true); wait(b, "the removal") { it.busy == null && it.card?.installed == null }
        val c = b.ui.value.card!!; assertFalse(c.lantern); assertFalse(c.starts); var n = 0
        val l = java.util.concurrent.atomic.AtomicReference<Listing?>(); while (l.get() == null && n++ < 500) { shadowOf(Looper.getMainLooper()).idle(); l.set(kotlinx.coroutines.runBlocking { b.logs() }) }; assertEquals("the logs stay", 2, l.get()!!.files.size)
    }

    /** Logs from a card that nobody has checked: read, saved, and what is new since. */
    @Test fun logsWithoutACheck() {
        val s = Socket(); val b = Bench(app, app.record, s); val card = Practice.blank("exfat-8"); Practice.fill(card, 5, 4, 90_000)
        fun put(name: String, text: String) { val o = Overlay(card); val v = Opening(o).volume!!; v.write(name, text.toByteArray()); v.finish(); for (c in o.changes()) card.write(c.lba, c.count, c.data) }
        put("ML/LOGS/MFNEC.LOG", "dial -1"); val r = FakeReader(card); s.ok = true; s.plug(r); wait(b, "the card") { it.disk != null }
        fun <T> now(what: suspend () -> T?): T { var x: T? = null; val end = System.currentTimeMillis() + 20_000; while (x == null) { assertTrue(System.currentTimeMillis() < end); shadowOf(Looper.getMainLooper()).idle(); x = kotlinx.coroutines.runBlocking { what() }; Thread.sleep(5) }; return x }
        val l = now { b.logs() }; assertEquals(listOf("ML/LOGS/MFNEC.LOG"), l.files.map { it.path }); assertTrue(l.new.isEmpty()); assertNull(b.ui.value.check)
        assertEquals("dial -1", now { b.inside("ML/LOGS/MFNEC.LOG") }.getOrThrow().text); assertEquals(setOf("DCIM", "MISC", "ML"), now { b.folder("") }.files.map { it.path }.toSet() + "MISC"); assertNotNull(now { b.folder("NOWHERE") }.trouble)
        val written = card.writes
        b.saveLogs(true, true); wait(b, "the zip") { it.busy == null }; assertNull(b.ui.value.trouble)
        repeat(20) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
        val f = java.io.File(app.cacheDir, "shared").listFiles()!!.single(); assertTrue(f.name, f.name.startsWith("logs-") && f.name.endsWith(".zip"))
        java.util.zip.ZipFile(f).use { z -> assertEquals(setOf("ML/LOGS/MFNEC.LOG", "ABOUT.TXT"), z.entries().asSequence().map { it.name }.toSet()) }
        assertEquals("only read", written, card.writes); assertTrue(now { b.logs() }.new.isEmpty())
        put("ML/LOGS/MFNEC2.LOG", "dial +1"); s.reader!!.swap(card); repeat(40) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200)); Thread.sleep(5) }; wait(b, "the card again") { it.disk != null && it.busy == null }
        assertEquals(1, now { b.logs().takeIf { it?.files?.size == 2 } }.new.size)
        b.saveFile("ML", true, true); wait(b, "the folder") { it.busy == null }; assertNull(b.ui.value.trouble)
        b.saveFile("ML/LOGS/GONE.LOG", false, true); wait(b, "the refusal") { it.busy == null }; assertNotNull(b.ui.value.trouble)
    }

    /** A module replaced and put back, the bad one found, two sets of logs, a card test, new photos, and the shelf of films. */
    @Test fun tools() {
        val s = Socket(); val b = Bench(app, app.record, s); val card = Practice.card(kit(), false); val before = photos(card)
        fun vol() = Opening(Overlay(card)).volume!!
        fun put(name: String, text: String) { val o = Overlay(card); val v = Opening(o).volume!!; v.write(name, text.toByteArray()); v.finish(); for (c in o.changes()) card.write(c.lba, c.count, c.data) }
        fun <T> now(what: suspend () -> T?): T { var x: T? = null; val end = System.currentTimeMillis() + 20_000; while (x == null) { assertTrue(System.currentTimeMillis() < end); shadowOf(Looper.getMainLooper()).idle(); x = kotlinx.coroutines.runBlocking { what() }; Thread.sleep(5) }; return x }
        fun look() { b.look(); seen(b); assertNull(b.ui.value.trouble) }
        fun good() { val k = checked(b); assertTrue(k.findings.joinToString { it.what }, k.good); b.unplan(); seen(b) }
        put("ML/LOGS/A.LOG", "start\nall well\n1234 done\n")
        s.ok = true; s.plug(FakeReader(card)); seen(b); if (!checked(b).good) { b.fix(); wait(b, "a card in order") { it.busy == null && it.done != null } } else { b.unplan(); seen(b) }
        assertTrue("known without asking", b.ui.value.photos!!.size == before.size)
        val was = vol().let { it.bytes(it.find("ML/modules/lua.mo")!!) }

        // another version comes from the browser. Both are shown first
        val other = vol().let { it.bytes(it.find("ML/modules/bench.mo")!!) }; val f = java.io.File.createTempFile("lua", ".mo").also { it.writeBytes(other) }
        b.file(CARD); b.arrived(listOf(android.net.Uri.fromFile(f) to "lua (1).mo"), false); wait(b, "the module") { it.arrival != null && it.shelving == null }
        assertEquals("lua", b.ui.value.arrival!!.name); repeat(20) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }; assertNotNull("not by itself", b.ui.value.arrival)
        assertEquals(was.size.toLong(), now { b.version("lua") }.size); assertEquals(0L, now { b.version("nothere") }.size)
        b.keep(null, CARD); wait(b, "the new one") { it.busy == null && it.kept.size == 1 }; assertArrayEquals(other, vol().let { it.bytes(it.find("ML/modules/lua.mo")!!) }); assertNull(b.ui.value.trouble)
        good() // it is the person's own now
        b.putBack(b.ui.value.kept[0].id); wait(b, "the old one") { it.busy == null && it.kept.size == 2 }; assertArrayEquals(was, vol().let { it.bytes(it.find("ML/modules/lua.mo")!!) })
        for (k in b.ui.value.kept) b.dropKept(k.id); assertEquals(0, b.ui.value.kept.size)

        // one of five hangs the camera
        val five = listOf("adv_int", "arkanoid", "bench", "doom", "lua"); fun on() = Modules(vol()).list().filter { it.on }.map { it.name }.toSet()
        for (m in Modules(vol()).list()) if (m.on != (m.name in five)) { b.openModules(); b.switchModule(m.name, m.name in five); wait(b, m.name) { it.busy == null } }
        assertEquals(five.toSet(), on()); assertEquals(5, b.ui.value.card!!.installed!!.on); b.hunt(); wait(b, "all off") { it.busy == null && it.hunt != null }; assertEquals(emptySet<String>(), on())
        var n = 0
        while (!b.ui.value.hunt!!.over) {
            assertTrue(n++ < 6)
            // the camera had the card in between
            s.reader!!.swap(card); wait(b, "the card again") { it.busy != null || it.card == null }; seen(b); assertNotNull("remembered", b.ui.value.hunt)
            val h = b.ui.value.hunt; b.hunted("doom" in on()); wait(b, "the next") { it.busy == null && it.hunt !== h }; assertNull(b.ui.value.trouble)
        }
        assertEquals(listOf("doom"), b.ui.value.hunt!!.guilty); assertEquals(five.toSet() - "doom", on()); assertEquals(4, b.ui.value.card!!.installed!!.on); b.huntOver(false); look(); assertNull(b.ui.value.hunt)
        b.hunt(); wait(b, "all off again") { it.busy == null && it.hunt != null }; b.huntOver(true); wait(b, "all back") { it.busy == null && it.hunt == null }; assertEquals(five.toSet() - "doom", on())

        // a good start, and a bad one
        b.keepLogs("Good"); wait(b, "the logs") { it.busy == null && it.sets.size == 1 }; assertEquals("Good", b.ui.value.sets[0].name)
        put("ML/LOGS/A.LOG", "start\nerror 7\n9876 done\n"); s.reader!!.swap(card); wait(b, "the card with a bad log") { it.busy != null || it.card == null }; seen(b)
        val c = now { b.compare(b.ui.value.sets[0].id, CARD, true) }.getOrThrow(); val p = c.logs.single { it.name == "A.LOG" }; assertEquals(1, p.less); assertEquals(1, p.more); assertTrue(c.settings.isEmpty())
        assertEquals(1, c.logs.count { !it.same }); b.dropLogs(b.ui.value.sets[0].id); assertEquals(0, b.ui.value.sets.size); look()

        // the test only reads
        val written = card.writes; b.test(false); wait(b, "the test") { it.busy == null && it.test?.result != null }
        val r = b.ui.value.test!!.result!!; assertTrue(r.good); assertEquals(100, r.cells.count { it.done }); assertEquals(written, card.writes); assertNotNull("still checked", b.ui.value.card)

        // films: the last goes first, one goes, one's own comes
        assertTrue(b.ui.value.filmy); b.openFilms(); wait(b, "the films") { it.busy == null && it.shelf?.card != null }; val all = b.ui.value.shelf!!.card!!; assertTrue(all.size > 30); assertEquals(56, b.ui.value.shelf!!.most)
        b.keepFilm("NAME My Night 800\nKIND CINE\n".toByteArray(), "MYNIGHT8.FLM", "", ByteArray(0)); wait(b, "my film") { it.developed != null }
        assertEquals("MYNIGHT8.FLM", b.ui.value.shelf!!.draft[0].file); assertTrue(b.ui.value.shelf!!.changed)
        val want = listOf(all.last(), b.ui.value.shelf!!.draft[0]) + all.drop(1).dropLast(1); b.arrange(want); b.writeFilms(); wait(b, "the shelf") { it.busy == null && it.shelf?.changed == false }
        assertNull(b.ui.value.trouble); assertEquals(want.map { it.file }, Films.list(vol()).map { it.file }); good() // no repair brings it back
        b.openFilms(); wait(b, "the films again") { it.busy == null && it.shelf?.card != null }; b.dropFilm("MYNIGHT8.FLM"); b.arrange(b.ui.value.shelf!!.draft.drop(2)); b.writeFilms(); wait(b, "the shelf without them") { it.busy == null && it.shelf?.changed == false }
        assertEquals("taken off the card, kept on the phone", listOf("MYNIGHT8.FLM"), b.ui.value.shelf!!.own.map { it.file })
        assertEquals("no photo was touched", before, photos(card)); assertEquals(app.assets.list("lab/films")!!.count { it.endsWith(".FLM") }, app.assets.list("lab/cans")!!.size)
    }

    /** The camera is chosen once, and the card has the last word. */
    @Test fun myCamera() {
        val s = Socket(); val b = Bench(app, app.record, s); wait(b, "the library") { it.packs?.size == 1 }
        assertNull(b.ui.value.mine); assertEquals("nobody asked for these", emptyList<Pack>(), b.ui.value.fits(null))
        b.camera(Cameras.byId("5D3")); assertEquals("5D3", b.ui.value.mine!!.id)
        s.ok = true; s.plug(FakeReader(Practice.card(kit(), false))); seen(b)
        assertEquals("the photos say it", "R", b.ui.value.camera!!.id); assertEquals("5D3", b.ui.value.mine!!.id)
        s.reader!!.swap(Practice.blank("exfat-8")); wait(b, "an empty card") { it.busy == null && it.card?.photos == 0 }
        assertEquals("5D3", b.ui.value.camera!!.id)
        b.practice(true); wait(b, "practice") { it.practice && it.card != null && it.busy == null }; assertEquals(Mood.READY, b.ui.value.mood); checked(b)
        assertSame(Cameras.PRACTICE, b.ui.value.camera); assertEquals("practice", b.ui.value.pack!!.id); assertTrue(b.ui.value.check!!.fixable); assertFalse(b.ui.value.card!!.filmback)
        b.practice(false); wait(b, "the end") { !it.practice }; assertEquals("5D3", b.ui.value.mine!!.id)
        assertEquals("kept for the next start", "5D3", Bench(app, app.record, Socket()).ui.value.mine!!.id); b.camera(Cameras.OTHER); assertSame(Cameras.OTHER, b.ui.value.mine)
    }

    /** What held up 0.1.0: a reader that says nothing any more, in the middle of a check. */
    @Test fun silentReader() {
        val s = Socket(); val b = Bench(app, app.record, s); val r = FakeReader(Practice.card(kit(), true))
        r.waits = { Thread.sleep(20) }
        s.ok = true; s.plug(r); seen(b)
        r.deadAfter = r.commands + 20
        b.check(); wait(b, "the app to give up") { it.busy == null && it.reader == ReaderState.STUCK }
        assertTrue(b.log().joinToString("\n"), b.log().any { it.tag == "FAIL" })
        assertTrue("Checking the card" in app.record.report(b.ui.value) { _, _ -> null }.readText())
        // unplugged, plugged in again, and everything goes on
        s.pull(); wait(b, "the pull") { it.reader == ReaderState.NONE }
        s.ok = true; s.plug(FakeReader(Practice.card(kit(), true))); seen(b, "the card again"); checked(b)
    }

    /** Pulled out while the app waits for an answer: it doesn't wait for the rest. */
    @Test fun pulledWhileChecking() {
        val s = Socket(); val b = Bench(app, app.record, s); val r = FakeReader(Practice.card(kit(), true))
        r.waits = { while (r.alive) Thread.sleep(5) } // would wait for good, but for the pull
        s.ok = true; s.plug(r); seen(b)
        r.deadAfter = r.commands + 30
        b.check(); wait(b, "the silence") { b.pulse()?.waiting != null }
        s.pull(); wait(b, "the end") { it.busy == null && it.reader == ReaderState.NONE }
        assertNotNull(b.ui.value.message)
    }

    /** Stop, and nothing was changed. Then a repair that leaves the lost photos where they are. */
    @Test fun stopAndChoose() {
        val s = Socket(); val b = Bench(app, app.record, s); val card = Practice.card(kit(), true); val written = card.writes
        val r = FakeReader(card); s.ok = true; s.plug(r); seen(b)
        b.check(); b.stop(); wait(b, "the stop") { it.busy == null }
        assertNull(b.ui.value.trouble); assertNull(b.ui.value.check); assertNotNull(b.ui.value.card); assertEquals(written, card.writes)
        val all = checked(b)
        b.wish(b.ui.value.wish.copy(restore = false, install = false, flags = false)); wait(b, "the plan") { it.busy == null }
        assertTrue(b.ui.value.check!!.plan.sectors < all.plan.sectors)
        b.fix(); wait(b, "the repair") { it.busy == null && it.written }
        assertNull(b.ui.value.trouble)
        val left = checked(b); assertTrue(left.lost > 0 || left.unseen > 0 || left.issues.isNotEmpty())
        // asked for later, they are still there
        b.wish(Wish(search = Wish.ALL, phone = false)); wait(b, "the plan again") { it.busy == null }
        b.fix(); wait(b, "the rest") { it.busy == null }
        assertNull(b.ui.value.trouble); assertEquals(24, photos(card).size); assertTrue(checked(b).good)
    }

    /** Put in, looked at, taken out: not one sector was written. Whatever is on it. */
    @Test fun onlyLooked() {
        val s = Socket(); val b = Bench(app, app.record, s); s.ok = true
        for ((n, c) in listOf("damaged" to Practice.card(kit(), true), "large" to Practice.blank("exfat-128").also { Practice.fill(it, 9, 5, 60_000) }, "small" to Practice.blank("fat32-32").also { Practice.fill(it, 9, 6, 60_000) }, "nothing on it" to MemoryBlocks(4_000_000))) {
            val was = c.writes; s.plug(FakeReader(c)); seen(b, n); idle()
            assertEquals(n, was, c.writes); assertNull(b.ui.value.check); assertNull(b.ui.value.done); assertFalse(b.ui.value.written); assertNotEquals(n, Mood.PROBLEMS, b.ui.value.mood)
            s.pull(); wait(b, "the pull") { it.reader == ReaderState.NONE && it.card == null }; s.ok = true
        }
    }

    /** Photos to the phone: compared, not whole, cut off, gone from the phone again, and no room. */
    @Test fun offload() {
        val dir = java.io.File(app.cacheDir, "gallery"); val phone = FolderPhone(dir); val s = Socket(); val b = Bench(app, app.record, s, gallery = phone); val card = Practice.blank("exfat-8"); Practice.fill(card, 12, 5, 300_000); val was = card.writes
        val r = FakeReader(card); s.ok = true; s.plug(r); seen(b); val n = b.ui.value.roll!!.shots.size; assertEquals(12, b.ui.value.photos!!.size); assertEquals(n, b.ui.value.roll!!.new.size); assertFalse(b.ui.value.roll!!.safe)
        // one of them lies on a bad place
        val v = Opening(Overlay(card)).volume!!; val worn = b.ui.value.photos!![4]; val at = v.start + 0L; assertTrue(at >= 0)
        val hit = card.where(v.bytes(v.find(worn.path)!!)); card.bad += hit + 3
        b.copy(b.ui.value.photos!!.map { it.path }); wait(b, "the copy") { it.haul?.over == true && it.busy == null }
        val h = b.ui.value.haul!!; assertEquals(n - 1, h.safe); assertEquals(1, h.hurt.size); assertEquals(worn.name, h.hurt[0].name); assertFalse(h.whole); assertFalse(b.ui.value.roll!!.safe); assertFalse(b.ui.value.photos!!.first { it.path == worn.path }.copied)
        assertEquals("nothing was written to the card", was, card.writes)
        card.bad.clear(); b.copied(); b.copy(listOf(worn.path)); wait(b, "it again") { it.haul?.over == true && it.busy == null }; assertTrue(b.ui.value.haul!!.whole); assertTrue(b.ui.value.roll!!.safe); b.copied()
        for (p in b.ui.value.photos!!) assertTrue(p.name, phone.now().keys.any { java.io.File(it).readBytes().contentEquals(v.bytes(v.find(p.path)!!)) })
        // somebody deletes one on the phone: the card is not safe to erase any more
        val gone = java.io.File(phone.now().keys.first { "damaged" !in it }); assertTrue(gone.delete()); b.look(); seen(b); assertEquals(1, b.ui.value.roll!!.new.size); assertFalse(b.ui.value.roll!!.safe)
        // the reader is pulled out in the middle, and it goes on where it was
        phone.empty(); b.look(); seen(b); assertEquals(n, b.ui.value.roll!!.new.size); r.deadAfter = r.commands + 60; r.waits = { while (r.alive) Thread.sleep(5) }
        b.copy(b.ui.value.photos!!.map { it.path }); wait(b, "the silence") { b.pulse()?.waiting != null }; s.pull(); wait(b, "the end") { it.busy == null && it.haul?.lost == true }
        val cut = b.ui.value.haul!!; assertTrue(cut.safe < n); assertTrue(cut.rest.isNotEmpty()); assertTrue("no half files", phone.now().keys.all { f -> b.ui.value.haul!!.let { java.io.File(f).length() > 1000 } })
        s.ok = true; s.plug(FakeReader(card)); seen(b); assertNotNull("the receipt is still there", b.ui.value.haul); b.copyRest(); wait(b, "the rest") { it.haul?.over == true && it.haul?.lost == false && it.busy == null }; assertTrue(b.ui.value.haul!!.whole); assertTrue(b.ui.value.roll!!.safe); b.copied()
        // no room
        phone.empty(); b.look(); seen(b); phone.most = Offload.RESERVE + 700_000; b.copy(b.ui.value.photos!!.map { it.path }); wait(b, "the full phone") { it.haul?.over == true && it.busy == null }
        assertNotNull(b.ui.value.haul!!.halt); assertFalse(b.ui.value.haul!!.whole); phone.empty()
    }
    /** Where on the card these bytes begin. */
    private fun MemoryBlocks.where(b: ByteArray): Long { val v = b.copyOf(512); val x = ByteArray(512); for (i in 0 until minOf(sectors, 400_000)) { if (i in bad) continue; read(i, 1, x, 0); if (x.contentEquals(v)) return i }; throw AssertionError("not on it") }

    /** Everything that is on the card goes to the phone, the camera formats it, and the setup comes back. */
    @Test fun freshStart() {
        val s = Socket(); val b = Bench(app, app.record, s, gallery = FolderPhone(java.io.File(app.cacheDir, "gallery2"))); s.ok = true
        val zip = file("autoexec.bin" to ByteArray(300_000) { (it * 7).toByte() }, "ML/modules/6D_116.sym" to "00001000 printf\n".toByteArray(), "ML/fonts/argnor23.rbf" to ByteArray(999) { 1 }, "ML/SETTINGS/MAGIC.CFG" to "a".toByteArray())
        val id = add(b, zip, "magiclantern-Nightly.2018Jul03.6D116.zip"); val card = Practice.blank("fat32-32"); s.plug(FakeReader(card)); seen(b); install(b, id)
        val o = Overlay(card); Opening(o).volume!!.let { v -> v.write("ML/SETTINGS/MAGIC.CFG", "mine".toByteArray()); v.write("NOTES.TXT", "x".toByteArray()); v.finish() }; for (c in o.changes()) card.write(c.lba, c.count, c.data)
        b.look(); seen(b); assertEquals(listOf("NOTES.TXT"), b.ui.value.card!!.loose.map { it.substringAfterLast('/') }); assertNull(b.ui.value.again)
        b.remember(); wait(b, "the setup") { it.busy == null && it.again != null }; val kept = b.ui.value.again!!
        s.reader!!.swap(Practice.blank("fat32-32")); wait(b, "the formatted card") { it.busy == null && it.card?.lantern == false }; assertEquals(kept.id, b.ui.value.again?.id)
        val new = s.reader!!.card!!; install(b, kept.id); assertEquals("mine", Opening(Overlay(new)).volume!!.let { String(it.bytes(it.find("ML/SETTINGS/MAGIC.CFG")!!)) })
    }

    private fun put(card: MemoryBlocks, vararg l: Pair<String, ByteArray>) { val o = Overlay(card); Opening(o).volume!!.let { v -> for ((n, d) in l) v.write(n, d); v.finish() }; for (c in o.changes()) card.write(c.lba, c.count, c.data) }
    private fun build(b: Bench, day: String, vararg more: Pair<String, ByteArray>) = add(b, file("autoexec.bin" to ByteArray(300_000) { (it * day.hashCode()).toByte() }, "ML/modules/6D_116.sym" to "00001000 printf\n".toByteArray(), "ML/fonts/argnor23.rbf" to ByteArray(999) { 1 }, *more), "magiclantern-Nightly.$day.6D116.zip")
    private fun copyAll(b: Bench) { b.copy(b.ui.value.photos!!.map { it.path }); wait(b, "the copy") { it.haul?.over == true && it.busy == null } }

    /** What is on the card can't be kept, so the app asks before it goes. And each card has a way back of its own. */
    @Test fun otherBuild() {
        val s = Socket(); val b = Bench(app, app.record, s); s.ok = true; val one = build(b, "2018Jul03"); val two = build(b, "2018Jul05")
        val x = Practice.blank("fat32-32"); val y = Practice.blank("exfat-8"); val r = FakeReader(x); s.plug(r); seen(b); install(b, one)
        val mine = ByteArray(3000) { (it * 11).toByte() }; put(x, "ML/SETTINGS/MAGIC.CFG" to mine); b.look(); seen(b)
        x.bad += x.where(mine); val was = x.writes; plan(b, two); b.fix(); wait(b, "the question") { it.busy == null && it.unkept != null }
        assertEquals("nothing was written", was, x.writes); assertNull(b.ui.value.done); assertNotNull(b.ui.value.check)
        b.unplan(); assertNull(b.ui.value.unkept); x.bad.clear()
        // now it can be kept
        install(b, two); val backX = b.ui.value.before!!
        s.reader!!.swap(y); wait(b, "the other card") { it.busy == null && it.card?.lantern == false }; assertNull(b.ui.value.before); install(b, one); install(b, two); val backY = b.ui.value.before!!; assertNotEquals(backX.id, backY.id)
        s.reader!!.swap(x); wait(b, "the first card") { it.busy == null && it.before?.id == backX.id }; b.goBack(); wait(b, "the plan") { it.busy == null && it.check != null }; b.fix(); wait(b, "it back") { it.busy == null && it.done != null }
        assertArrayEquals(mine, Opening(Overlay(x)).volume!!.let { it.bytes(it.find("ML/SETTINGS/MAGIC.CFG")!!) })
    }

    /** Three cards of one camera are formatted one after the other, two of them with the same number: no setup that waits is thrown away for the next one. */
    @Test fun threeCards() {
        val s = Socket(); val b = Bench(app, app.record, s); s.ok = true; val one = build(b, "2018Jul03"); val r = FakeReader(Practice.blank("fat32-32")); var first = true
        val mine = (0 until 3).map { i -> ByteArray(900) { (it * 13 + i).toByte() } }
        val kept = mine.mapIndexed { i, m ->
            val card = Practice.blank(listOf("fat32-32", "exfat-8", "fat32-32")[i]); if (first) { r.swap(card); s.plug(r); first = false } else r.swap(card); wait(b, "card $i") { it.busy == null && it.card?.lantern == false }
            install(b, one); put(card, "ML/SETTINGS/MAGIC.CFG" to m); b.look(); seen(b); b.remember(); wait(b, "setup $i") { it.busy == null && it.again != null && it.packs!!.any { p -> p.id == it.again!!.id } }; b.ui.value.again!!.id }
        assertEquals(3, kept.toSet().size); assertTrue(b.ui.value.packs!!.map { it.id }.containsAll(kept))
        // a formatted card: the newest first, and the others to choose from
        val clean = Practice.blank("fat32-32"); r.swap(clean); wait(b, "a clean card") { it.busy == null && it.card?.lantern == false && it.again != null }
        assertEquals(kept[2], b.ui.value.again!!.id); assertEquals(listOf(kept[1], kept[0]), b.ui.value.others.map { it.id })
        install(b, kept[0]); assertArrayEquals(mine[0], Opening(Overlay(clean)).volume!!.let { it.bytes(it.find("ML/SETTINGS/MAGIC.CFG")!!) }); assertTrue(b.ui.value.changed.any { it.startsWith("On it now: Setup of") })
        // the wrong one? An undo gives it back
        b.undo(); wait(b, "the undo") { it.busy == null && it.card?.lantern == false && it.again != null }; assertEquals(kept.toSet(), (listOf(b.ui.value.again!!.id) + b.ui.value.others.map { it.id }).toSet()); install(b, kept[0])
        r.swap(Practice.blank("fat32-32")); wait(b, "the next clean card") { it.busy == null && it.card?.lantern == false && it.again != null }; assertEquals(listOf(kept[2], kept[1]), listOf(b.ui.value.again!!.id) + b.ui.value.others.map { it.id })
    }

    /** Whoever practices can do everything at once, without a repair before it. */
    @Test fun practiceAtOnce() {
        val b = Bench(app, app.record, Socket()); wait(b, "the library") { it.packs?.size == 1 }; b.practice(true); seen(b); b.openModules(); wait(b, "the modules") { it.modules != null && it.busy == null }
        b.switchModule("bench", true); wait(b, "the switch") { it.busy == null && it.modules!!.any { m -> m.name == "bench" && m.on } }
        b.uninstall(true); wait(b, "it gone") { it.busy == null && it.card?.lantern == false }; install(b, b.ui.value.packs!!.first().id); assertTrue(b.ui.value.card!!.lantern); assertTrue(b.ui.value.changed.any { it.startsWith("On it now") })
        // what is on it now is whole, and only the camera can say the rest
        b.diagnose(); wait(b, "the steps") { it.busy == null && it.start != null }; assertEquals(emptyList<String>(), b.ui.value.start!!.filter { it.ok == false }.map { it.what + ": " + it.why })
        // a check still has something to show
        b.uninstall(true); wait(b, "it gone again") { it.busy == null && it.card?.lantern == false }; assertTrue(checked(b).findings.isNotEmpty())
    }

    /** Copies that somebody deletes in the gallery stop counting when the app is in front again, without the card being read. */
    @Test fun recounted() {
        val s = Socket(); val g = FolderPhone(java.io.File(app.cacheDir, "gallery9")); val b = Bench(app, app.record, s, gallery = g); val card = Practice.blank("exfat-8"); Practice.fill(card, 12, 9, 90_000)
        s.ok = true; s.plug(FakeReader(card)); seen(b); copyAll(b); assertTrue(b.ui.value.photos!!.all { it.copied })
        b.recount(); idle(); assertTrue("still there", b.ui.value.photos!!.all { it.copied }); g.empty(); b.recount(); wait(b, "the count") { it.photos!!.none { p -> p.copied || p.sure } }
    }

    /** A module of one's own asks for what the new build doesn't have: said before, and switched off. */
    @Test fun ownModule() {
        val s = Socket(); val b = Bench(app, app.record, s); s.ok = true; val one = build(b, "2018Jul03"); val two = build(b, "2018Jul05"); val card = Practice.blank("fat32-32"); s.plug(FakeReader(card)); seen(b); install(b, one)
        put(card, "ML/modules/mfnec.mo" to ByteArray(700) { 5 }, "ML/SETTINGS/mfnec.en" to ByteArray(0)); b.look(); seen(b); plan(b, two)
        val said = b.ui.value.check!!.clash; b.fix(); wait(b, "the build") { it.busy == null && it.done != null }
        val m = Modules(Opening(Overlay(card)).volume!!).list().first { it.name == "mfnec" }; assertEquals("what was said is what is so", !m.on, "mfnec" in said)
    }

    /** What a search has found is still there after a loose cable, and photos of the folders aren't found a second time. */
    @Test fun foundStays() {
        val s = Socket(); val b = Bench(app, app.record, s, gallery = FolderPhone(java.io.File(app.cacheDir, "gallery3"))); val card = Practice.blank("exfat-8"); Practice.fill(card, 12, 9, 90_000)
        val o = Overlay(card); Opening(o).volume!!.let { v -> for (n in v.list(v.find("DCIM/100CANON")!!).nodes.take(3)) v.drop(n, true); v.finish() }; for (c in o.changes()) card.write(c.lba, c.count, c.data)
        s.ok = true; s.plug(FakeReader(card)); seen(b); val was = card.writes; assertEquals(9, b.ui.value.photos!!.size)
        b.rescue(); wait(b, "the search") { it.busy == null && it.rescued?.isNotEmpty() == true }; val l = b.ui.value.rescued!!; assertEquals(9, b.ui.value.known); assertEquals(3, l.size); assertEquals(l.size, l.map { it.path }.toSet().size)
        s.pull(); wait(b, "the pull") { it.reader == ReaderState.NONE && it.rescued == null }; s.ok = true; s.plug(FakeReader(card)); seen(b); assertEquals(l, b.ui.value.rescued)
        b.copy(l.map { it.path }); wait(b, "the copy") { it.haul?.over == true && it.busy == null }; assertTrue(b.ui.value.haul!!.found); assertEquals(l.size, b.ui.value.haul!!.safe); assertEquals(was, card.writes); b.copied()
        s.pull(); wait(b, "the pull") { it.reader == ReaderState.NONE }; s.ok = true; s.plug(FakeReader(Practice.card(kit(), false))); seen(b); assertNull("another card", b.ui.value.rescued)
    }

    /** One that failed can be tried again from the receipt. */
    @Test fun oneMoreTime() {
        val s = Socket(); val b = Bench(app, app.record, s, gallery = FolderPhone(java.io.File(app.cacheDir, "gallery4"))); val card = Practice.blank("exfat-8"); Practice.fill(card, 6, 5, 300_000); s.ok = true; s.plug(FakeReader(card)); seen(b)
        val v = Opening(Overlay(card)).volume!!; val worn = b.ui.value.photos!![2]; card.bad += card.where(v.bytes(v.find(worn.path)!!)) + 3
        copyAll(b); assertEquals(listOf(worn.path), b.ui.value.haul!!.hurt.map { it.path }); assertFalse(b.ui.value.roll!!.safe)
        b.look(); seen(b); assertFalse("what is damaged isn't taken for a copy", b.ui.value.photos!!.first { it.path == worn.path }.copied)
        card.bad.clear(); b.again(); wait(b, "the other try") { it.haul?.over == true && it.busy == null }; assertTrue(b.ui.value.haul!!.whole); assertTrue(b.ui.value.roll!!.safe)
    }

    /** A folder that can't be read: the page says so, and doesn't call the card safe. */
    @Test fun hiddenFolder() {
        val s = Socket(); val b = Bench(app, app.record, s); val card = Practice.blank("fat32-32"); Practice.fill(card, 6, 5, 60_000); val v = Opening(Overlay(card)).volume!!; val d = v.list(v.find("DCIM")!!).nodes.first { it.dir }
        card.bad += v.lba(d.first); s.ok = true; s.plug(FakeReader(card)); seen(b); assertTrue(b.ui.value.card!!.hidden)
    }

    /** A file for the camera's firmware menu that isn't Magic Lantern's: nothing goes on that card. */
    @Test fun foreignFirmware() {
        val s = Socket(); val b = Bench(app, app.record, s); s.ok = true; val id = add(b, java.io.File(KITS, "eosr-ml.zip"), "Magic Lantern 5.130 R.zip"); val card = Practice.blank("fat32-1")
        val o = Overlay(card); Opening(o).volume!!.let { v -> v.write("EOSR0180.FIR", ByteArray(40_000) { 9 }); v.finish() }; for (c in o.changes()) card.write(c.lba, c.count, c.data); val was = card.writes
        s.plug(FakeReader(card)); seen(b); assertEquals(listOf("EOSR0180.FIR"), b.ui.value.card!!.strangers); plan(b, id); assertEquals(1, b.ui.value.check!!.strangers.size); b.fix(); idle(); assertEquals(was, card.writes); assertNull(b.ui.value.done)
    }
}
