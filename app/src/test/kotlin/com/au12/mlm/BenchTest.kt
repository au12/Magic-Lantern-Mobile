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
        r.card = card; r.attention = true
        wait(b, "the card") { it.disk != null }
        repeat(8) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1)); Thread.sleep(10) }
        assertTrue("nothing starts by itself", b.ui.value.card == null && b.ui.value.busy == null)
        b.check(); wait(b, "the check") { it.card != null && it.busy == null }
        assertTrue(b.log().any { it.tag == "STEP" })
        val c = b.ui.value
        assertEquals(Cameras.byId("R"), c.camera); assertFalse(c.card!!.good); assertTrue(c.card!!.fixable); assertEquals(Mood.PROBLEMS, c.mood)
        val before = photos(card); assertEquals(21, before.size)

        // the cable comes out in the middle of the repair
        card.pullAfter = 9
        b.wish(b.ui.value.wish.copy(phone = true)); wait(b, "the plan") { it.busy == null }
        b.fix(); wait(b, "the cable") { it.reader == ReaderState.NONE && it.busy == null }
        assertNotNull(b.ui.value.message)
        s.pull(); card.pullAfter = -1
        s.plug(FakeReader(card)); s.answer(true)
        wait(b, "the cut-off job") { it.unfinished && it.busy == null }
        b.finish(true); wait(b, "the rest") { it.busy == null && !it.unfinished }
        assertNull(b.ui.value.trouble); assertTrue(b.ui.value.card!!.findings.joinToString { it.what }, b.ui.value.card!!.good)
        assertTrue(b.ui.value.card!!.starts); assertEquals("nothing is lost any more", 0, b.ui.value.card!!.lost)
        val after = photos(card); assertEquals(24, after.size); for ((n, h) in before) assertEquals(h, after[n])

        // the mark off and on, then undone
        b.starts(false); wait(b, "the mark off") { it.busy == null && it.card?.starts == false }
        assertTrue(b.ui.value.card!!.off); assertEquals(Mood.READY, b.ui.value.mood)
        b.starts(true); wait(b, "the mark on") { it.busy == null && it.card?.starts == true }
        b.undo(); wait(b, "the undo") { it.busy == null && it.card?.starts == false }
        assertNull(b.ui.value.trouble)

        // letting go, another card
        b.eject(); wait(b, "the goodbye") { it.released && it.busy == null }
        repeat(8) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1)); Thread.sleep(10) }
        assertTrue("it must not look at the card by itself", b.ui.value.released && b.ui.value.card == null)
        s.reader!!.card = null; wait(b, "the card out") { it.reader == ReaderState.EMPTY && !it.released }
        s.reader!!.card = MemoryBlocks(4_000_000); wait(b, "an empty card") { it.disk != null }; b.check(); wait(b, "its check") { it.card != null && it.busy == null }
        assertTrue(b.ui.value.card!!.empty); assertFalse(b.ui.value.card!!.fixable)
        assertEquals(Mood.UNREADABLE, b.ui.value.mood)
        // two cards swapped by a quick hand: the app must not take the one for the other
        s.reader!!.swap(Practice.card(kit(), true)); wait(b, "the quick card") { it.disk != null && it.card == null && it.busy == null }; b.check(); wait(b, "its check") { it.busy == null && it.card?.photos == 24 }
        val quick = Practice.blank("exfat-8"); val written = quick.writes; s.reader!!.swap(quick)
        b.fix(); wait(b, "the refusal") { it.busy == null && (it.trouble != null || it.card == null) }
        repeat(5) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1)); Thread.sleep(10) }
        assertEquals(written, quick.writes)
        val report = app.record.report(b.ui.value) { _, _ -> null }.readText()
        assertTrue(report, "cut off" in report)
    }

    /** A new card, a camera picked by hand, everything installed. */
    @Test fun newCard() {
        val s = Socket(); val b = Bench(app, app.record, s, github()); val card = Practice.blank("exfat-8")
        s.ok = true; s.plug(FakeReader(card)); wait(b, "the card") { it.disk != null }; b.check(); wait(b, "the check") { it.card != null && it.busy == null }
        assertTrue(b.ui.value.card!!.good); assertNull(b.ui.value.camera)
        b.camera(Cameras.byId("R")); wait(b, "the choice") { it.busy == null && it.camera == Cameras.byId("R") }
        assertTrue(b.ui.value.card!!.fresh); assertEquals(Mood.READY, b.ui.value.mood)
        b.fix(); wait(b, "the set-up") { it.done != null && it.busy == null }
        assertEquals("Card set up and verified", b.ui.value.done)
        val v = Opening(Overlay(card)).volume!!
        assertEquals(Flags.State.START, Flags.read(v))
        for ((n, d) in kit().mlOnly().files) assertArrayEquals(n, d, v.bytes(v.find(n)!!))
        b.openModules(); wait(b, "the modules") { it.modules != null && it.busy == null }
        assertTrue(b.ui.value.modules!!.all { it.fits }); assertEquals(listOf("filmback"), b.ui.value.optional); assertEquals(Cameras.byId("R"), b.ui.value.mine)
        assertEquals("eosr-ml", b.ui.value.card!!.installed!!.id); assertTrue(b.ui.value.justSet)

        // why doesn't it start? Nothing is wrong
        b.diagnose(); wait(b, "the look") { it.start != null && it.busy == null }
        assertTrue(b.ui.value.start!!.joinToString { it.what + it.ok }, b.ui.value.start!!.size > 4 && b.ui.value.start!!.none { it.ok == false }); assertNotNull("the page stays", b.ui.value.done)
        // the optional module, on its own tap
        b.fetch("R"); wait(b, "the download") { it.fetching == null && it.made != null }; val film = b.ui.value.made!!; b.opened(); assertTrue(b.ui.value.updates(b.ui.value.packs!!.first { it.id == film }))
        val l = changes(b, film); assertEquals(0, l.lantern); assertEquals(35, l.fresh.size); assertEquals(0, l.off); assertFalse(l.needs)
        b.update(film, l.advice); wait(b, "the update") { it.busy == null && it.card?.release == "0.1.0" }; b.openModules(); wait(b, "Filmback") { it.busy == null && it.modules.orEmpty().any { m -> m.name == "filmback" && m.on } }; assertNull(b.ui.value.trouble)
        assertTrue(b.ui.value.card!!.good); assertTrue(b.ui.value.card!!.filmback); assertEquals(film, b.ui.value.card!!.installed!!.id); assertEquals("Filmback 0.1.0", b.ui.value.card!!.installed!!.name); assertEquals(emptyList<String>(), b.ui.value.optional)

        fun on() = Modules(Opening(Overlay(card)).volume!!).list().filter { it.on }.map { it.name }.toSet()
        b.safe(true); wait(b, "all modules off") { it.busy == null && it.resting.isNotEmpty() }; assertEquals(emptySet<String>(), on())
        b.safe(false); wait(b, "the modules on") { it.busy == null && it.resting.isEmpty() }; assertEquals(setOf("filmback"), on())

        // settings on the phone, and back
        b.saveSettings("My  settings"); wait(b, "the settings") { it.busy == null && it.backups.size == 1 }; assertEquals("My settings", b.ui.value.backups[0].name)
        b.switchModule("filmback", false); wait(b, "the switch") { it.busy == null }; assertEquals(emptySet<String>(), on())
        b.restoreSettings(b.ui.value.backups[0].id); wait(b, "the old settings") { it.busy == null }; assertEquals(setOf("filmback"), on())
        b.deleteSettings(b.ui.value.backups[0].id); assertEquals(0, b.ui.value.backups.size)

        // another one, chosen by hand
        b.pick("eosr-ml"); wait(b, "the plan") { it.busy == null && it.pack?.id == "eosr-ml" }; assertTrue(b.ui.value.card!!.fixable)
        b.fix(); wait(b, "Magic Lantern alone") { it.busy == null && it.done != null }; assertNull(b.ui.value.trouble)
        assertEquals("eosr-ml", b.ui.value.card!!.installed!!.id); assertNull(Opening(Overlay(card)).volume!!.find("ML/modules/filmback.mo")); assertTrue(b.ui.value.card!!.good); assertEquals("its folder is left, but Filmback isn't", false, b.ui.value.card!!.filmback)

        // and off again. The card doesn't ask to have it back
        b.uninstall(false); wait(b, "the removal") { it.busy == null && it.card?.installed == null }
        assertNull(Opening(Overlay(card)).volume!!.find("ML")); assertFalse(b.ui.value.card!!.starts); assertTrue(b.ui.value.card!!.good)
    }

    /** Filmback's release from GitHub, for a card that has an older one: named, kept, its parts seen, and put on. Then the films alone. */
    @Test fun release() {
        val s = Socket(); val b = Bench(app, app.record, s, github()); val card = Practice.blank("exfat-8"); com.au12.mlm.core.Practice.fill(card, 3, 3, 50_000)
        s.ok = true; s.plug(FakeReader(card)); wait(b, "the card") { it.disk != null && it.packs != null }; b.check(); wait(b, "the check") { it.card != null && it.busy == null }
        b.camera(Cameras.byId("5D")); wait(b, "the choice") { it.busy == null && it.camera?.id == "5D" }; assertNull(b.ui.value.pack)
        b.fetch("5D"); wait(b, "the download") { it.fetching == null && it.made != null }; val first = b.ui.value.made!!; b.opened(); b.pick(first); wait(b, "the plan") { it.busy == null && it.pack?.id == first }; b.fix(); wait(b, "the set-up") { it.done != null && it.busy == null }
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
        assertArrayEquals(prog, now("FILMBACK/FILMBACK.BIN")); assertEquals(id, b.ui.value.card!!.installed!!.id); assertTrue(b.ui.value.card!!.good); assertNull(b.ui.value.newer); assertTrue(changes(b, id).nothing)
        // the films alone, straight onto the card
        b.arrived(listOf(android.net.Uri.fromFile(zip("card/FILMBACK/FILMS/OTHER.FLM" to "NAME Other\n".toByteArray(), "VERSION.TXT" to "Filmback\nversion 0.7.0\ncamera any\n".toByteArray(), kit = false)) to "Filmback-Films-0.7.0.zip"), true)
        wait(b, "the films") { it.arrival?.kind == Arrival.Kind.FILMS && it.shelving == null }; assertEquals(listOf("Other"), changes(b, null).fresh)
        b.update(null, setOf(com.au12.mlm.core.Piece.FILMS)); wait(b, "them on the card") { it.busy == null && it.arrival == null && it.message?.startsWith("Films 0.7.0") == true }; assertEquals("NAME Other\n", String(now("FILMBACK/FILMS/OTHER.FLM"))); assertTrue(b.ui.value.card!!.good)
        b.undo(); wait(b, "the undo") { it.busy == null && Opening(Overlay(card)).volume!!.find("FILMBACK/FILMS/OTHER.FLM") == null }
    }

    /** GitHub, as it answers: the way it should, and every other way. Nothing half is ever kept. */
    @Test fun downloads() {
        val b = Bench(app, app.record, Socket(), github(cut = true)); wait(b, "the library") { it.packs?.size == 2 }
        fun said(b: Bench, what: String): String { b.fetch("5D"); assertNotNull(b.ui.value.fetching); wait(b, what) { it.fetching == null }; assertNull(b.ui.value.made); assertEquals(2, b.ui.value.packs!!.size); return b.ui.value.unfetched.orEmpty() }
        assertTrue("lost" in said(b, "a short one"))
        for ((g, w) in listOf(github(wrong = true) to "isn't whole", Fetch(1) { throw java.net.UnknownHostException("api") } to "can't be reached", Fetch(1) { throw java.net.SocketTimeoutException() } to "too long", Fetch(1) { throw java.net.SocketException("reset") } to "lost", Fetch(1) { throw javax.net.ssl.SSLHandshakeException("no") } to "safe connection",
            Fetch { Fetch.Answer(403, 0, "".byteInputStream()) } to "too many", Fetch { Fetch.Answer(404, 0, "".byteInputStream()) } to "no release", Fetch { Fetch.Answer(500, 0, "".byteInputStream()) } to "500", Fetch { Fetch.Answer(200, 3, "<ht".byteInputStream()) } to "makes no sense",
            Fetch { Fetch.Answer(200, 3, "{\"assets\":[]}".byteInputStream()) } to "no file", github(other = true) to "no file", github(often = true, wrong = true) to "isn't whole")) { val x = Bench(app, app.record, Socket(), g); wait(x, "the library") { it.packs?.size == 2 }; val m = said(x, w); assertTrue("$w: $m", w in m) }
        // somebody changes their mind
        val slow = Bench(app, app.record, Socket(), github(wait = 30)); wait(slow, "the library") { it.packs?.size == 2 }; slow.fetch("R"); wait(slow, "some of it") { (it.fetching?.got ?: 0) > 0 }; slow.stopFetch(); wait(slow, "the end") { it.fetching == null }; assertNull(slow.ui.value.unfetched); assertNull(slow.ui.value.made); assertFalse(java.io.File(app.cacheDir, "fetched").exists())
        // it works, also if the connection drops twice, and the second time there is nothing to do
        val c = Bench(app, app.record, Socket(), github(drops = 2)); wait(c, "the library") { it.packs?.size == 2 }; c.fetch("5D"); wait(c, "it") { it.fetching == null && it.made != null }; val id = c.ui.value.made; c.opened(); assertNull(c.ui.value.message)
        c.fetch("5D"); wait(c, "nothing new") { it.fetching == null && it.made != null }; assertEquals(id, c.ui.value.made); assertTrue("in the library already" in c.ui.value.message!!); assertEquals(3, c.ui.value.packs!!.size); c.delete(id!!); wait(c, "it gone") { it.packs?.size == 2 }
        // GitHub has had enough questions from this network: its page for people says the same
        val e = Bench(app, app.record, Socket(), github(often = true)); wait(e, "the library") { it.packs?.size == 2 }; for (x in listOf("R" to "0.1.0", "5D" to "0.6.0")) { e.fetch(x.first); wait(e, "it") { it.fetching == null && it.made != null }; assertEquals(x.second, e.ui.value.packs!!.first { it.id == e.ui.value.made }.release); e.delete(e.ui.value.made!!); e.opened(); wait(e, "it gone") { it.packs?.size == 2 } }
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
        val s = Socket(); val b = Bench(app, app.record, s); val card = Practice.blank("fat32-1"); wait(b, "the library") { it.packs?.size == 2 }
        val zip = java.io.File.createTempFile("build", ".zip"); val auto = ByteArray(300_000) { (it * 7).toByte() }
        java.util.zip.ZipOutputStream(zip.outputStream()).use { z -> for ((n, d) in listOf("autoexec.bin" to auto, "ML-SETUP.FIR" to ByteArray(900) { 3 }, "ML/modules/6D_116.sym" to "00001000 printf\n".toByteArray(), "ML/fonts/argnor23.rbf" to ByteArray(999) { 1 }, "ML/scripts/hello.lua" to ByteArray(9) { 65 })) { z.putNextEntry(java.util.zip.ZipEntry(n)); z.write(d); z.closeEntry() } }
        b.arrived(listOf(android.net.Uri.fromFile(zip) to "magiclantern.2025-06-20.6D.116.zip"), true)
        wait(b, "the look at it") { it.arrival != null }; assertEquals("6D", b.ui.value.arrival!!.pack!!.camera); assertEquals(2, b.ui.value.packs!!.size)
        b.keep(); wait(b, "the shelf") { it.packs?.size == 3 && it.arrival == null && it.shelving == null }; val build = b.ui.value.made!!; b.opened()
        b.bundle(build, "Mine"); wait(b, "the bundle") { it.made != null && it.shelving == null }; val mine = b.ui.value.made!!
        b.file(mine); b.arrived(listOf(android.net.Uri.fromFile(java.io.File.createTempFile("mine", ".lua").also { it.writeText("x") }) to "mine.lua"), false); wait(b, "my script") { it.shelving == null && it.packs!!.first { p -> p.id == mine }.own.size == 1 }

        s.ok = true; s.plug(FakeReader(card)); wait(b, "the card") { it.disk != null }; b.check(); wait(b, "the check") { it.card != null && it.busy == null }
        b.pick(mine); wait(b, "the plan") { it.busy == null && it.pack?.id == mine }; assertEquals("6D", b.ui.value.camera!!.id)
        b.fix(); wait(b, "the set-up") { it.busy == null && it.done != null }
        val v = Opening(Overlay(card)).volume!!; assertArrayEquals(auto, v.bytes(v.find("autoexec.bin")!!)); assertNotNull(v.find("ML/scripts/mine.lua")); assertEquals(Flags.State.START, Flags.read(v))
        b.saveCard("Copy", true); wait(b, "the copy") { it.busy == null && it.packs!!.size == 5 }; assertEquals(build, b.ui.value.packs!!.first { it.name == "Copy" }.base)
        // the next card for this camera gets the same one offered
        s.reader!!.swap(Practice.blank("fat32-1")); wait(b, "another card") { it.disk != null && it.card == null }; b.check(); wait(b, "its check") { it.card != null && it.busy == null }
        b.camera(Cameras.byId("6D")); wait(b, "its plan") { it.busy == null && it.pack != null }; assertEquals(mine, b.ui.value.pack!!.id); assertTrue(b.ui.value.card!!.fresh)
        b.delete(build); wait(b, "the empty shelf") { it.shelving == null && it.packs!!.size == 2 }
    }

    /** What stays behind, settings and logs, isn't a Magic Lantern. */
    @Test fun takenOffWithLogsLeft() {
        val b = Bench(app, app.record, Socket()); b.practice(true); wait(b, "the practice card") { it.disk != null && it.busy == null }; b.check(); wait(b, "the check") { it.busy == null && it.card != null }
        b.fix(); wait(b, "the repair") { it.busy == null && it.card?.sound == true }; assertTrue(b.ui.value.card!!.lantern)
        b.uninstall(true); wait(b, "the removal") { it.busy == null && it.card?.installed == null }
        val c = b.ui.value.card!!; assertFalse(c.lantern); assertTrue(c.fresh); var n = 0
        val l = java.util.concurrent.atomic.AtomicReference<Listing?>(); while (l.get() == null && n++ < 500) { shadowOf(Looper.getMainLooper()).idle(); l.set(kotlinx.coroutines.runBlocking { b.logs() }) }; assertEquals("the logs stay", 2, l.get()!!.files.size)
    }

    /** Logs from a card that nobody has checked: read, saved, and what is new since. */
    @Test fun logsWithoutACheck() {
        val s = Socket(); val b = Bench(app, app.record, s); val card = Practice.blank("exfat-8"); Practice.fill(card, 5, 4, 90_000)
        fun put(name: String, text: String) { val o = Overlay(card); val v = Opening(o).volume!!; v.write(name, text.toByteArray()); v.finish(); for (c in o.changes()) card.write(c.lba, c.count, c.data) }
        put("ML/LOGS/MFNEC.LOG", "dial -1"); val r = FakeReader(card); s.ok = true; s.plug(r); wait(b, "the card") { it.disk != null }
        fun <T> now(what: suspend () -> T?): T { var x: T? = null; val end = System.currentTimeMillis() + 20_000; while (x == null) { assertTrue(System.currentTimeMillis() < end); shadowOf(Looper.getMainLooper()).idle(); x = kotlinx.coroutines.runBlocking { what() }; Thread.sleep(5) }; return x }
        val l = now { b.logs() }; assertEquals(listOf("ML/LOGS/MFNEC.LOG"), l.files.map { it.path }); assertTrue(l.new.isEmpty()); assertNull(b.ui.value.card)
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
        fun look() { b.check(); wait(b, "the check") { it.card != null && it.busy == null }; assertNull(b.ui.value.trouble) }
        put("ML/LOGS/A.LOG", "start\nall well\n1234 done\n")
        s.ok = true; s.plug(FakeReader(card)); wait(b, "the card") { it.disk != null }; look()
        if (!b.ui.value.card!!.sound || !b.ui.value.card!!.good) { b.fix(); wait(b, "a card in order") { it.busy == null && it.card?.good == true } }
        assertTrue("known without asking", b.ui.value.photos!!.size == before.size)
        val was = vol().let { it.bytes(it.find("ML/modules/lua.mo")!!) }

        // another version comes from the browser. Both are shown first
        val other = vol().let { it.bytes(it.find("ML/modules/bench.mo")!!) }; val f = java.io.File.createTempFile("lua", ".mo").also { it.writeBytes(other) }
        b.file(CARD); b.arrived(listOf(android.net.Uri.fromFile(f) to "lua (1).mo"), false); wait(b, "the module") { it.arrival != null && it.shelving == null }
        assertEquals("lua", b.ui.value.arrival!!.name); repeat(20) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }; assertNotNull("not by itself", b.ui.value.arrival)
        assertEquals(was.size.toLong(), now { b.version("lua") }.size); assertEquals(0L, now { b.version("nothere") }.size)
        b.keep(null, CARD); wait(b, "the new one") { it.busy == null && it.kept.size == 1 }; assertArrayEquals(other, vol().let { it.bytes(it.find("ML/modules/lua.mo")!!) }); assertNull(b.ui.value.trouble)
        look(); assertTrue("it is the person's own now", b.ui.value.card!!.good)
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
            s.reader!!.swap(card); wait(b, "the card again") { it.disk != null && it.card == null }; look(); assertNotNull("remembered", b.ui.value.hunt)
            val h = b.ui.value.hunt; b.hunted("doom" in on()); wait(b, "the next") { it.busy == null && it.hunt !== h }; assertNull(b.ui.value.trouble)
        }
        assertEquals(listOf("doom"), b.ui.value.hunt!!.guilty); assertEquals(five.toSet() - "doom", on()); assertEquals(4, b.ui.value.card!!.installed!!.on); b.huntOver(false); look(); assertNull(b.ui.value.hunt)
        b.hunt(); wait(b, "all off again") { it.busy == null && it.hunt != null }; b.huntOver(true); wait(b, "all back") { it.busy == null && it.hunt == null }; assertEquals(five.toSet() - "doom", on())

        // a good start, and a bad one
        b.keepLogs("Good"); wait(b, "the logs") { it.busy == null && it.sets.size == 1 }; assertEquals("Good", b.ui.value.sets[0].name)
        put("ML/LOGS/A.LOG", "start\nerror 7\n9876 done\n"); s.reader!!.swap(card); wait(b, "the card with a bad log") { it.disk != null && it.card == null }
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
        assertNull(b.ui.value.trouble); assertEquals(want.map { it.file }, Films.list(vol()).map { it.file }); look(); assertTrue("no repair brings it back", b.ui.value.card!!.good)
        b.openFilms(); wait(b, "the films again") { it.busy == null && it.shelf?.card != null }; b.dropFilm("MYNIGHT8.FLM"); b.arrange(b.ui.value.shelf!!.draft.drop(2)); b.writeFilms(); wait(b, "the shelf without them") { it.busy == null && it.shelf?.changed == false }
        assertEquals("taken off the card, kept on the phone", listOf("MYNIGHT8.FLM"), b.ui.value.shelf!!.own.map { it.file })
        assertEquals("no photo was touched", before, photos(card)); assertEquals(app.assets.list("lab/films")!!.count { it.endsWith(".FLM") }, app.assets.list("lab/cans")!!.size)
    }

    /** The camera is chosen once, and the card has the last word. */
    @Test fun myCamera() {
        val s = Socket(); val b = Bench(app, app.record, s); wait(b, "the library") { it.packs?.size == 2 }
        assertNull(b.ui.value.mine); assertEquals("nobody asked for these", emptyList<Pack>(), b.ui.value.fits(null))
        b.camera(Cameras.byId("5D3")); assertEquals("5D3", b.ui.value.mine!!.id)
        s.ok = true; s.plug(FakeReader(Practice.card(kit(), false))); wait(b, "the card") { it.disk != null }; b.check(); wait(b, "the check") { it.card != null && it.busy == null }
        assertEquals("the photos say it", "R", b.ui.value.camera!!.id); assertEquals("5D3", b.ui.value.mine!!.id); assertNull(b.ui.value.asked)
        s.reader!!.swap(Practice.blank("exfat-8")); wait(b, "an empty card") { it.disk != null && it.card == null }; b.check(); wait(b, "its check") { it.card != null && it.busy == null }
        assertEquals("5D3", b.ui.value.camera!!.id)
        b.practice(true); wait(b, "practice") { it.practice && it.disk != null && it.busy == null }; b.check(); wait(b, "its check") { it.card != null && it.busy == null }
        assertSame(Cameras.PRACTICE, b.ui.value.camera); assertEquals("practice", b.ui.value.pack!!.id); assertTrue(b.ui.value.card!!.fixable); assertFalse(b.ui.value.card!!.filmback)
        b.practice(false); wait(b, "the end") { !it.practice }; assertEquals("5D3", b.ui.value.mine!!.id)
        assertEquals("kept for the next start", "5D3", Bench(app, app.record, Socket()).ui.value.mine!!.id); b.camera(Cameras.OTHER); assertSame(Cameras.OTHER, b.ui.value.mine)
    }

    /** What held up 0.1.0: a reader that says nothing any more, in the middle of a check. */
    @Test fun silentReader() {
        val s = Socket(); val b = Bench(app, app.record, s); val r = FakeReader(Practice.card(kit(), true))
        r.waits = { Thread.sleep(20) }
        s.ok = true; s.plug(r); wait(b, "the card") { it.disk != null }
        r.deadAfter = r.commands + 20
        b.check(); wait(b, "the app to give up") { it.busy == null && it.reader == ReaderState.STUCK }
        assertTrue(b.log().joinToString("\n"), b.log().any { it.tag == "FAIL" })
        assertTrue("Checking the card" in app.record.report(b.ui.value) { _, _ -> null }.readText())
        // unplugged, plugged in again, and everything goes on
        s.pull(); wait(b, "the pull") { it.reader == ReaderState.NONE }
        s.ok = true; s.plug(FakeReader(Practice.card(kit(), true))); wait(b, "the card again") { it.disk != null }
        b.check(); wait(b, "the check") { it.busy == null && it.card != null }
    }

    /** Pulled out while the app waits for an answer: it doesn't wait for the rest. */
    @Test fun pulledWhileChecking() {
        val s = Socket(); val b = Bench(app, app.record, s); val r = FakeReader(Practice.card(kit(), true))
        r.waits = { while (r.alive) Thread.sleep(5) } // would wait for good, but for the pull
        s.ok = true; s.plug(r); wait(b, "the card") { it.disk != null }
        r.deadAfter = r.commands + 30
        b.check(); wait(b, "the silence") { b.pulse()?.waiting != null }
        s.pull(); wait(b, "the end") { it.busy == null && it.reader == ReaderState.NONE }
        assertNotNull(b.ui.value.message)
    }

    /** Stop, and nothing was changed. Then a repair that leaves the lost photos where they are. */
    @Test fun stopAndChoose() {
        val s = Socket(); val b = Bench(app, app.record, s); val card = Practice.card(kit(), true); val written = card.writes
        val r = FakeReader(card); s.ok = true; s.plug(r); wait(b, "the card") { it.disk != null }
        b.check(); b.stop(); wait(b, "the stop") { it.busy == null }
        assertNull(b.ui.value.trouble); assertNull(b.ui.value.card); assertNotNull(b.ui.value.disk); assertEquals(written, card.writes)
        b.check(); wait(b, "the check") { it.busy == null && it.card != null }
        val all = b.ui.value.card!!
        b.wish(b.ui.value.wish.copy(restore = false, install = false, flags = false)); wait(b, "the plan") { it.busy == null }
        assertTrue(b.ui.value.card!!.plan.sectors < all.plan.sectors)
        b.fix(); wait(b, "the repair") { it.busy == null && it.card != null }
        assertNull(b.ui.value.trouble)
        val left = b.ui.value.card!!; assertTrue(left.lost > 0 || left.unseen > 0 || left.issues.isNotEmpty())
        // asked for later, they are still there
        b.wish(Wish(search = Wish.ALL, phone = false)); wait(b, "the plan again") { it.busy == null }
        b.fix(); wait(b, "the rest") { it.busy == null }
        assertNull(b.ui.value.trouble); assertEquals(24, photos(card).size); assertTrue(b.ui.value.card!!.good)
    }
}
