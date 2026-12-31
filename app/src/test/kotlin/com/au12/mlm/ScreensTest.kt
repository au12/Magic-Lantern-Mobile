package com.au12.mlm

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.runtime.key
import androidx.compose.ui.unit.dp
import com.au12.mlm.core.Cameras
import com.au12.mlm.core.Finding
import com.au12.mlm.core.Pack
import com.au12.mlm.core.Weight
import com.au12.mlm.ui.Everything
import com.au12.mlm.ui.Room
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Walks through the whole app with the practice card, as a finger would, and takes a picture of every page. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
class ScreensTest(private val look: String) {
    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun looks() = listOf("dark", "light", "small", "wide")
    }

    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val dark = look != "light"
    private val app get() = RuntimeEnvironment.getApplication() as App
    private val fake = mutableStateOf<UiState?>(null)
    private val start = mutableStateOf("HOME")
    private var pulse: Pulse? = null
    /** What the card is said to have of a module. */
    private var answer: Version? = null
    private var update: com.au12.mlm.core.Update.Look? = null
    private var sums = emptyList<Long>()
    private var order = emptyList<String>()
    private var two: Result<com.au12.mlm.core.Compare>? = null
    /** The real thing, but for the clock of a job that is only a picture. */
    private val acts by lazy { object : Actions by app.bench { override fun pulse() = pulse ?: app.bench.pulse(); override fun log() = app.bench.log(); override suspend fun thumb(path: String) = app.bench.thumb(path) } }

    private fun settle(until: () -> Boolean = { app.bench.ui.value.busy == null }) {
        val end = System.currentTimeMillis() + 30_000
        while (true) {
            shadowOf(Looper.getMainLooper()).idle(); rule.waitForIdle()
            if (until()) break
            assertTrue("it takes too long: ${app.bench.ui.value.busy}", System.currentTimeMillis() < end)
            Thread.sleep(20)
        }
        shadowOf(Looper.getMainLooper()).idle(); rule.waitForIdle()
    }
    private fun shot(name: String) { rule.waitForIdle(); rule.onRoot().captureRoboImage("build/pictures/$look/$name.png") }
    private fun tap(text: String) { rule.onAllNodes(hasText(text) and hasClickAction()).onLast().apply { try { performScrollTo() } catch (_: AssertionError) {} }.performClick(); settle() }
    private fun back() { rule.onNodeWithContentDescription("Back").performClick(); settle() }
    private fun see(text: String) = assertTrue("not on the page: $text", rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty())

    /** What a page didn't say. All of them are seen in one go. */
    private val misses = ArrayList<String>()
    @After fun away() { app.bench.practice(false); assertEquals(emptyList<String>(), misses) }

    @Test fun walk() {
        when (look) { "small" -> RuntimeEnvironment.setQualifiers("w320dp-h560dp-xhdpi"); "wide" -> RuntimeEnvironment.setQualifiers("w1100dp-h720dp-mdpi") }
        rule.setContent {
            val s by app.bench.ui.collectAsState()
            Room(dark, false) { key(start.value) { Everything(fake.value ?: s.copy(possible = look != "small"), acts, start.value) } }
        }
        settle()
        val none = look == "small" // a phone without USB can still practice
        see("Magic Lantern for your camera"); if (none) see("can't talk to a card reader"); shot("01-reader")
        if (!none) { tap("Copy photos"); shot("01-connect"); back() }
        tap("Is it safe?"); shot("02-safe"); back()
        rule.onNodeWithContentDescription("Settings").performClick(); settle(); tap("Choose your camera"); shot("01-camera"); rule.onNodeWithContentDescription("Search cameras").performTextInput("eos 5d"); settle(); rule.onNodeWithText("EOS 5D (2005)").performScrollTo().performClick(); settle(); see("EOS 5D (2005)"); assertEquals("5D", app.bench.ui.value.mine?.id); shot("01-chosen"); back(); tap("Builds"); see("Film creator"); tap("Card")
        fake.value = UiState(reader = ReaderState.EMPTY, readerName = "Reader"); shot("02-card")
        fake.value = null
        tap("Practice first"); assertNull(app.bench.ui.value.trouble)
        // it was looked at, and that is all
        assertNull(app.bench.ui.value.check); see("Nothing was changed"); shot("03-card")
        val shots = app.bench.ui.value.roll!!.shots.size
        fun until(t: String) { repeat(100) { settle(); if (rule.onAllNodesWithText(t, substring = true).fetchSemanticsNodes().isNotEmpty()) return; Thread.sleep(20) }; see(t) }
        tap("Choose photos"); repeat(12) { settle(); Thread.sleep(30) }; shot("04-photos"); rule.onAllNodes(isToggleable())[0].performClick(); rule.onAllNodes(isToggleable())[1].performClick(); settle(); shot("05-picked")
        rule.onAllNodes(hasText("Copy ", substring = true) and hasClickAction()).onLast().performClick(); settle(); see("Both are safely on your phone"); shot("06-two"); tap("Where they are"); tap("Can I erase the card now?"); see("No. "); shot("06-two-more"); tap("Done")
        rule.onAllNodes(hasText("Copy the new ones", substring = true) and hasClickAction()).onLast().performScrollTo().performClick(); settle(); see("safely on your phone"); shot("07-all"); assertEquals(shots - 2, app.bench.ui.value.haul!!.safe); tap("Done"); see("All on this phone"); shot("08-home")
        assertTrue(app.bench.ui.value.roll!!.safe)
        tap("More"); shot("09-more")
        tap("Logs and files"); until("CRASH00.LOG"); shot("100-logs"); tap("PRACTICE.LOG"); until("button 0x55"); shot("101-log-file"); back(); until("CRASH00.LOG")
        tap("All files on the card"); until("DCIM"); shot("102-files"); tap("ML"); until("LOGS"); shot("103-folder"); back(); back(); back()
        // recovering is there for whoever asks
        tap("Recover deleted photos"); shot("10-recover"); tap("Search the card"); settle(); shot("10-recovered"); assertNull(app.bench.ui.value.trouble); assertTrue(app.bench.ui.value.rescued!!.isNotEmpty()); back()
        tap("Check and repair"); shot("11-repair"); tap("Check the card"); assertNull(app.bench.ui.value.trouble); see("Here is what was found"); shot("12-found")
        val full = app.bench.ui.value
        assertTrue(app.bench.log().any { it.tag == "PLAN" })
        pulse = Pulse("Looking for lost photos", 154_000, 731, 0.17f, 96_214, null, 0, 40)
        fake.value = full.copy(busy = Busy("Searching for lost photos")); shot("13-searching")
        pulse = Pulse("Reading the folders", 9_000, null, null, 212, "READ lba=33280 n=64", 5_400, 0)
        fake.value = full.copy(busy = Busy("Checking the card")); shot("13-waiting")
        pulse = Pulse("Writing to the card, and reading it back", 1_000, null, 0.63f, 1_204, null, 0, 0)
        fake.value = full.copy(busy = Busy("Repairing the card", writing = true)); shot("13-writing"); fake.value = null; pulse = null; settle()
        // each part can be left out, and the plan is made anew
        rule.onNodeWithContentDescription("Put lost photos back").performScrollTo().performClick(); settle()
        assertNull(app.bench.ui.value.trouble); assertFalse(app.bench.ui.value.wish.restore); assertTrue(app.bench.ui.value.check!!.photos < full.check!!.photos); assertTrue(app.bench.ui.value.check!!.lost > 0)
        rule.onNodeWithContentDescription("Put lost photos back").performClick(); settle(); assertEquals(full.check.photos, app.bench.ui.value.check!!.photos)
        rule.onNodeWithContentDescription("Remove empty phone folders").performScrollTo().performClick(); settle(); shot("14-repair-2")
        tap("Write the changes")
        assertNull(app.bench.ui.value.trouble); see("The card is repaired"); shot("15-done"); tap("OK"); see("Written and compared"); shot("16-home")
        val c = app.bench.ui.value.card!!
        assertTrue(c.starts); assertEquals(full.check.photos, c.photos)
        tap("Modules"); shot("14-modules")
        rule.onNodeWithContentDescription("Doom").performScrollTo().performClick(); settle()
        assertNull(app.bench.ui.value.trouble); assertNull(app.bench.ui.value.message)
        val m = app.bench.ui.value.modules!!.first { it.name == "doom" }
        assertNotEquals(m.on, full.modules?.firstOrNull { it.name == "doom" }?.on)
        tap("Lua scripts"); see("On this card"); shot("14-module"); back(); back()
        // the build, and the way back
        rule.onAllNodes(hasText("bootable") and hasClickAction()).onLast().performScrollTo().performClick(); settle(); shot("18-lantern"); tap("Remove from this card"); shot("18-remove"); tap("Don't remove"); back()
        // a fresh start
        tap("More"); tap("Fresh start for this card"); shot("19-fresh"); if (app.bench.ui.value.roll!!.new.isNotEmpty()) { tap("Copy and compare"); see("safely on your phone"); tap("Done"); tap("More"); tap("Fresh start for this card") }
        tap("Save it"); assertNotNull(app.bench.ui.value.again); see("Now in the camera"); shot("19-fresh-ready"); back(); back()
        rule.onNodeWithContentDescription("Settings").performClick(); settle(); shot("20-settings")
        tap("About"); shot("20-about"); back()
        tap("Send a report"); shot("21-report")
        val r = app.record.report(app.bench.ui.value) { _, _ -> null }.readText()
        assertTrue(r, "Bootable: true" in r && "WHAT HAPPENED" in r && "Only looked at, not checked" in r && "STEP Reading the folders" in r)
        back(); back()
        fun card(k: CardInfo, u: (UiState) -> UiState = { it }) = u(UiState(reader = ReaderState.CARD, disk = Disk(249_737_216, false), logged = 40, card = k, photos = emptyList()))
        val large = c.copy(sectors = 249_737_216, clusterBytes = 131072, photos = 0, model = "Canon EOS R", firmware = null, findings = emptyList())
        fake.value = card(large.copy(lantern = false, starts = false, installed = null)); see("No photos"); shot("22-formatted")
        fake.value = card(large.copy(adopted = true, kind = "")); see("A phone has formatted"); shot("23-adopted")
        fake.value = card(large.copy(kind = "", empty = true)); see("This card isn't formatted"); shot("23-empty")
        fake.value = card(large.copy(kind = "")); see("The list of photos can't be read"); shot("24-unread")
        fake.value = card(large) { it.copy(card = null, trouble = "The card gives no answer") }; see("can't be read right now"); shot("24-trouble")
        fake.value = card(large) { it.copy(card = null) }; see("Looking at the card"); shot("24-looking")
        fake.value = card(large) { it.copy(card = null, unfinished = true) }; shot("25-cut-off")
        fake.value = UiState(reader = ReaderState.STUCK); shot("26-stuck"); fake.value = UiState(reader = ReaderState.REFUSED); shot("26-refused"); fake.value = UiState(reader = ReaderState.ASKING); shot("26-asking")
        fake.value = card(large.copy(sectors = 15_000_000, model = "Canon EOS 5D", filmback = true, installed = OnIt("5d", "Filmback 0.6.0", 0, 0))) { it.copy(camera = Cameras.byId("5D"), mine = Cameras.byId("5D"), disk = Disk(15_000_000, false)) }; shot("27-5d")
        fake.value = null; rule.waitForIdle()
        app.bench.starts(false); settle(); see("Make it bootable"); shot("28-flag")
        tap("Make it bootable"); assertTrue(app.bench.ui.value.card!!.starts)
        tap("Practice card. Tap to leave"); see("Magic Lantern for your camera")
    }

    /** The picture while it moves: light and leaves as the card comes in, checking, writing, done, taken out. */
    @Test fun moves() {
        if (look != "dark") return
        rule.mainClock.autoAdvance = false
        val s0 = UiState(reader = ReaderState.EMPTY); val at = s0.copy(reader = ReaderState.CARD, disk = Disk(62_333_952, false), camera = Cameras.byId("6D"))
        val card = CardInfo(62_333_952, "FAT32", 8192, 32768, 21_400_000_000, 1204, 1410, "Canon EOS 6D", false, emptyList(), true, true, false, installed = OnIt("s1", "Raw video", 14, 5))
        rule.setContent { Room(dark, true) { Everything(fake.value ?: s0, object : Actions {}) } }
        fun frames(name: String, vararg ms: Long) { var t = 0L; for (m in ms) { rule.mainClock.advanceTimeBy(m - t); t = m; rule.onRoot().captureRoboImage("build/pictures/$look/99-move-$name-$m.png") } }
        rule.mainClock.advanceTimeBy(500); fake.value = at; frames("in", 100, 400, 900)
        fake.value = at.copy(busy = Busy("Looking at the card", quiet = true)); frames("look", 600, 1300, 2100)
        fake.value = at.copy(card = card, busy = Busy("Setting up the card", 0.4f, writing = true)); frames("write", 700, 1200)
        fake.value = at.copy(card = card, done = "Magic Lantern is on the card", justSet = true); frames("done", 300, 550, 900, 1800)
        fake.value = s0; frames("out", 600, 900, 1600)
    }

    /** Every page that needs another camera, a library or a file from outside, with made-up states. */
    @OptIn(ExperimentalTestApi::class) @Test fun pages() {
        when (look) { "small" -> RuntimeEnvironment.setQualifiers("w360dp-h640dp-xhdpi"); "wide" -> RuntimeEnvironment.setQualifiers("w1100dp-h720dp-mdpi") }
        val scale = mutableStateOf(1f)
        rule.setContent {
            val d = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density, scale.value)) {
                Room(dark, false) { key(start.value) { Everything(fake.value ?: UiState(), object : Actions { override fun pulse() = pulse; override suspend fun version(module: String) = answer; override suspend fun changes(id: String?) = update; override suspend fun can(file: String) = app.bench.can(file); override suspend fun compare(a: String, b: String, loose: Boolean) = two; override fun arrange(l: List<com.au12.mlm.core.Film>) { order = l.map { it.name }; sums = l.map { it.sum } } }, start.value) } }
            }
        }
        val some = listOf("adv_int", "arkanoid", "bench", "crop_rec", "deflick", "dual_iso", "ettr", "file_man", "lua", "mlv_lite", "mlv_play", "mlv_snd", "mymod", "silent")
        fun build(id: String, name: String, cam: String, fw: String?, v: String?, fir: Boolean = true) = Pack(id, name, false, cam, fw, v, some, setOf("lua"), bytes = 9_300_000, fir = fir)
        val six = build("b6", "magiclantern.2025-06-20.6D.116", "6D", "1.1.6", "2025-06-20")
        val raw = Pack("s1", "Raw video", true, "6D", "1.1.6", "2025-06-20", some, setOf("mlv_lite", "mlv_play", "mlv_snd", "dual_iso", "mymod"), mapOf("ML/modules/mymod.mo" to 41_000L, "ML/scripts/bracket.lua" to 2_300L, "ML/SETTINGS/magic.cfg" to 900L), "b6", 9_400_000, fir = true)
        val lib = listOf(raw, raw.copy(id = "s2", name = "Time lapse", on = setOf("adv_int", "deflick"), own = emptyMap()), raw.copy(id = "s3", name = "Wedding, second camera, with everything that Marianne asked for last year", camera = "5D3", base = "b5"), six,
            build("b5", "magiclantern-crop_rec_4k.2018-07-05.5D3.113-experimental-build-from-the-forum", "5D3", "1.1.3", "2018-07-05"),
            Pack("eosr", "Filmback 0.1.0", false, "R", "1.8.0", "0.1.0", some + "filmback", setOf("filmback"), bytes = 12_000_000, release = "0.1.0"),
            Pack("eosr-ml", "Magic Lantern", false, "R", "1.8.0", "5.130", some, emptySet(), bytes = 9_000_000), Pack("5d", "Filmback 0.5.0", false, "5D", "1.1.1", "0.5.0", emptyList(), emptySet(), bytes = 900_000))
        val none = UiState(packs = lib)
        val d6 = Cameras.byId("6D"); val five = Cameras.byId("5D")
        val card = CardInfo(62_333_952, "FAT32", 8192, 32768, 21_400_000_000, 1204, 1410, "Canon EOS 6D", false, emptyList(), true, true, false, firmware = "Firmware Version 1.1.6", installed = OnIt("s1", "Raw video", 14, 5))
        val at = UiState(reader = ReaderState.CARD, readerName = "UGREEN Storage", disk = Disk(card.sectors, false), card = card, camera = d6, mine = d6, packs = lib, pack = raw, logged = 90)
        val bare = card.copy(installed = null, lantern = false, starts = false)
        fun look(name: String, page: String, s: UiState, text: String? = null) { start.value = "SWITCH"; rule.waitForIdle(); start.value = page; fake.value = s; rule.waitForIdle(); shot(name); if (text != null) try { see(text) } catch (e: AssertionError) { misses += "$name: ${e.message}" } }
        val now = 1_766_500_000_000L; fun pics(n: Int, on: Int) = List(n) { PhotoItem("DCIM/100CANON/IMG_%04d.CR2".format(412 - it), 24_000_000, now - it * 60_000, it >= n - on, it >= n - on) }
        val clip = listOf(PhotoItem("DCIM/100CANON/M28-1201.MLV", 4_294_000_000, now + 9), PhotoItem("DCIM/100CANON/M28-1201.M00", 2_100_000_000, now + 9))
        val full = at.copy(photos = clip + pics(9, 4))
        look("40-6d", "HOME", full, "Raw video"); look("40-6d-all", "HOME", at.copy(photos = pics(9, 9)), "All on this phone"); look("40-room", "HOME", full.copy(room = 90_000_000), "has room for 90 MB")
        look("41-fresh", "HOME", full.copy(card = bare, pack = null), "Set up Magic Lantern"); look("41-again", "HOME", at.copy(photos = emptyList(), card = bare, pack = null, again = raw), "Your setup is on this phone")
        look("42-set-up", "HOME", full.copy(done = "Magic Lantern is on the card", justSet = true), "Next: in the camera"); look("42-before", "HOME", full.copy(before = six), "Go back to the one from before")
        look("42-not-whole", "HOME", full.copy(card = card.copy(installed = null)), "not whole"); look("42-unknown", "HOME", full.copy(mine = null, camera = null, card = card.copy(installed = OnIt(null, "Magic Lantern", 14, 5), says = "crop_mood 2025May12")), "crop_mood")
        look("42-installer", "HOME", at.copy(camera = five, mine = five, ran = setOf("5D"), photos = emptyList(), card = card.copy(installer = true, filmback = true, installed = OnIt("5d", "Filmback 0.6.0", 0, 0))), "Take the installer off")
        look("39-lost", "HOME", none.copy(haul = Haul(38, 1, 12, 12, over = true, lost = true)), "The card is gone"); look("39-guide", "HOME", none.copy(mine = d6, guide = Guide("6D", Guide.Ran.NO, Guide.Stop.CARD, "b6")), "Go on: step 4 of 6")
        // copying, and what came of it
        pulse = Pulse("Copying", 21_000, 95, 0.31f, 1_204, null, 0, 0); look("43-copying", "COPY", full.copy(busy = Busy("Copying to the phone"), haul = Haul(38, 1_240_000_000, 12, 12, now = "IMG_0412.CR2")), "12 of 38 safe"); pulse = null
        look("43-whole", "COPY", full.copy(haul = Haul(38, 1, 38, 38, over = true)), "All 38 are safely"); look("43-hurt", "COPY", full.copy(haul = Haul(38, 1, 38, 37, hurt = listOf(Hurt("IMG_0388.CR2", "Sector 1,204,338 can't be read", true)), over = true, aside = 9)), "37 are safe. 1 isn't whole")
        look("43-stopped", "COPY", full.copy(haul = Haul(38, 1, 12, 12, over = true, stopped = true)), "Copy the other 26"); look("43-halt", "COPY", full.copy(haul = Haul(38, 1, 12, 12, over = true, halt = "The phone has 210 MB of free space left. The rest needs 900 MB")), "210 MB"); look("43-once", "COPY", full.copy(haul = Haul(2, 1, 2, 2, over = true, once = 1)), "read only once")
        look("43-again", "COPY", full.copy(haul = Haul(2, 1, 2, 2, over = true, last = "content://x")), "Open the last one")
        fun may(name: String, s: UiState, t: String) { look(name, "COPY", s.copy(haul = Haul(9, 1, 9, 9, over = true, last = "content://x"))); tap("Where they are"); tap("Can I erase the card now?"); see(t); shot(name) }
        val whole = at.copy(photos = pics(9, 9)); may("43-erase-yes", whole, "Yes. Every photo"); may("43-erase-new", full, "No. "); may("43-erase-hidden", whole.copy(card = card.copy(hidden = true)), "more photos on it than the app can see"); may("43-erase-gone", whole.copy(card = null, photos = null), "Put the card back in"); may("43-erase-once", whole.copy(photos = pics(9, 9).mapIndexed { i, p -> if (i == 0) p.copy(sure = false) else p }), "Not yet. 1 clip")
        // what a search has found counts, too
        val found = pics(9, 9) + pics(2, 0).map { it.copy(path = "found/${it.path}") }
        look("43-erase-found", "COPY", whole.copy(rescued = found, haul = Haul(9, 1, 9, 9, over = true)), "Formatting erases"); see("Copy those, too")
        look("46-format-found", "COMPANION:FORMAT", whole.copy(rescued = found), "that the search found")
        look("43-erase-new", "COPY", full.copy(haul = Haul(9, 1, 9, 9, over = true)), "too")
        // a card whose folders can't be read is never called safe
        look("46-format-blind", "COMPANION:FORMAT", at.copy(photos = null, card = card.copy(kind = "")), "can't see if there are photos"); look("46-format-safe", "COMPANION:FORMAT", whole, "photos are on this phone, compared"); look("46-format-once", "COMPANION:FORMAT", whole.copy(photos = pics(9, 9).mapIndexed { i, p -> if (i == 0) p.copy(sure = false) else p }), "read only once")
        look("42-changed", "HOME", at.copy(done = "Magic Lantern is on the card", justSet = true, undo = "putting it on the card", undone = 1_798_000_000_000, changed = listOf("On it now: ${six.name}", "What was on it before is kept on the phone, under Builds", "Settings started fresh. The old ones are kept with it", "Switched off: mfnec.mo")), "Switched off: mfnec.mo")
        // an install outside of an unfinished setup goes on to the camera, and not back to the setup's first question
        look("42-changed", "HOME", at.copy(done = "Magic Lantern is on the card", justSet = true, guide = Guide("6D", null, Guide.Stop.CAMERA), changed = listOf("On it now: ${six.name}")), "On it now"); tap("Next: in the camera"); see("Put the card into the camera")
        look("40-undo", "HOME", at.copy(undo = "putting crop_mood on the card", undone = 1_798_000_000_000), "Undo the last change"); tap("Undo the last change"); see("as it was before"); shot("40-undo")
        // the plan
        val put = listOf(Finding("ml-missing", Weight.HARMS, "412 files of Magic Lantern are missing", "Put them on the card")); val swap = listOf(Finding("swap", Weight.SMALL, "Raw video makes room for ${six.name}", "Put it on the card"))
        look("44-plan", "PLAN", at.copy(pack = six, pick = "b6", card = bare, check = bare.copy(findings = put, plan = Plan(18_400, 40, 3))), "What happens"); look("44-plan-change", "PLAN", at.copy(pack = lib[3], pick = "b6", check = card.copy(findings = swap, plan = Plan(18_000, 40, 3)), ownFilms = mapOf("A.FLM" to "Night Bus 800", "B.FLM" to "Rain 200")), "What to keep")
        look("44-plan-making", "PLAN", at.copy(pack = six, pick = "b6", busy = Busy("Preparing the plan", quiet = true)), "Making the plan"); look("44-plan-fir", "PLAN", at.copy(pack = six, pick = "b6", check = card.copy(findings = swap, plan = Plan(18_000, 40, 3), strangers = listOf("6D000117.FIR"))), "This card also holds")
        look("44-plan-sick", "PLAN", at.copy(pack = six, pick = "b6", check = card.copy(findings = swap, plan = Plan(18_000, 40, 3), needsSearch = true)), "Copy the photos to the phone"); look("44-plan-same", "PLAN", at.copy(pack = raw, pick = "s1", check = card), "is on the card already")
        look("44-plan-clash", "PLAN", at.copy(pack = lib[3], pick = "b6", check = card.copy(findings = swap, plan = Plan(18_000, 40, 3), clash = listOf("mfnec"))), "mfnec is switched off"); look("44-plan-unkept", "PLAN", at.copy(pack = lib[3], pick = "b6", unkept = "ML/SETTINGS can't be read", check = card.copy(findings = swap, plan = Plan(18_000, 40, 3))), "Go on without keeping it"); look("44-plan-battery", "PLAN", at.copy(pack = six, pick = "b6", battery = 9, card = bare, check = bare.copy(findings = put, plan = Plan(18_400, 40, 3))), "Charge it first")
        look("44-torn", "HOME", UiState(reader = ReaderState.STUCK, readerName = "UGREEN Storage", mine = d6, packs = lib, torn = true), "It stopped while writing"); look("44-hidden", "HOME", full.copy(card = card.copy(hidden = true)), "A part of its folders can't be read")
        pulse = Pulse("Writing to the card, and reading it back", 21_000, 18, 0.58f, 1_204, null, 0, 0)
        look("44-writing", "HOME", at.copy(card = bare, busy = Busy("Installing Magic Lantern", writing = true)), "If the phone goes off")
        look("44-writing-cf", "HOME", at.copy(camera = five, disk = Disk(15_000_000, false), card = bare, busy = Busy("Installing Filmback", writing = true))); pulse = null
        // the guided way
        fun g(at: Guide.Stop, cam: String? = "6D", ran: Guide.Ran? = Guide.Ran.NO, pack: String? = "b6", script: Int = 0, fw: String? = null) = Guide(cam, ran, at, pack, script, fw)
        look("45-guide-1", "GUIDE", none.copy(guide = Guide()), "Which camera is it for?"); rule.onNodeWithContentDescription("Search cameras").performTextInput("rebel t3i"); rule.waitForIdle(); see("EOS 600D"); shot("45-guide-1-search")
        look("45-guide-1-6d", "GUIDE", none.copy(guide = g(Guide.Stop.CAMERA, ran = null)), "What you need"); look("45-guide-1-r", "GUIDE", none.copy(guide = g(Guide.Stop.CAMERA, "R")), "a second card")
        look("45-guide-2", "GUIDE", none.copy(guide = g(Guide.Stop.FIRMWARE)), "Which firmware"); look("45-guide-2-5d3", "GUIDE", none.copy(guide = g(Guide.Stop.FIRMWARE, "5D3", fw = "other")), "won't start with it")
        look("45-guide-3", "GUIDE", none.copy(guide = g(Guide.Stop.BUILD)), "On this phone"); look("45-guide-3-none", "GUIDE", UiState(packs = emptyList(), guide = g(Guide.Stop.BUILD, pack = null)), "Open Magic Lantern's page"); look("45-guide-3-r", "GUIDE", UiState(packs = emptyList(), guide = g(Guide.Stop.BUILD, "R", pack = null)), "Download the newest"); look("45-guide-3-load", "GUIDE", UiState(packs = emptyList(), guide = g(Guide.Stop.BUILD, pack = null), fetching = Fetching("6D", "magiclantern-Nightly.2018Jul03.6D116.zip", 3_100_000, 8_069_283)), "of 8")
        look("45-guide-4-none", "GUIDE", none.copy(guide = g(Guide.Stop.CARD)), "Put the card in"); look("45-guide-4", "GUIDE", full.copy(guide = g(Guide.Stop.CARD)), "is fine as it is"); look("45-guide-4-large", "GUIDE", at.copy(card = bare.copy(kind = "exFAT"), guide = g(Guide.Stop.CARD, "5D2")), "can't read this card"); look("45-guide-4-unsure", "GUIDE", at.copy(card = bare.copy(kind = "exFAT"), guide = g(Guide.Stop.CARD, "7D")), "Can the EOS 7D read this card?"); look("45-guide-4-hidden", "GUIDE", at.copy(card = card.copy(hidden = true), guide = g(Guide.Stop.CARD)), "There may be more photos")
        val r0 = bare.copy(kind = "FAT32", model = "Canon EOS R", firmware = null); look("45-guide-5-r", "GUIDE", at.copy(card = r0, guide = g(Guide.Stop.SCRIPT, "R")), "Write the script"); look("45-guide-5-r2", "GUIDE", at.copy(card = r0.copy(firmware = "1.8.0 build 7.3.9"), guide = g(Guide.Stop.SCRIPT, "R")), "7.3.9"); look("45-guide-5-r3", "GUIDE", at.copy(card = r0.copy(script = com.au12.mlm.core.Scripts.Job.ON), guide = g(Guide.Stop.SCRIPT, "R", script = 1)), "The script is on the card")
        look("45-guide-6", "GUIDE", at.copy(pack = six, pick = "b6", card = bare, check = bare.copy(findings = put, plan = Plan(18_400, 40, 3)), guide = g(Guide.Stop.PLAN)), "Step 5 of 6"); look("45-guide-7", "GUIDE", at.copy(guide = g(Guide.Stop.START)), "I have done all of this"); tap("I have done all of this"); see("Do you see Magic Lantern's menu?"); shot("45-guide-7-ask"); look("45-guide-7-5d", "GUIDE", at.copy(guide = g(Guide.Stop.START, "5D", pack = "5d")), "One more file is needed"); look("45-guide-7-5d-has", "GUIDE", at.copy(card = card.copy(installer = false), installer = true, guide = g(Guide.Stop.START, "5D", pack = "5d")), "Add the installer"); look("45-guide-7-none", "GUIDE", at.copy(guide = g(Guide.Stop.START, "5D3", pack = "5d")), "This build has no installer"); look("45-guide-3-5d", "GUIDE", UiState(packs = lib, guide = g(Guide.Stop.BUILD, "5D", pack = "5d")), "One more file is needed"); look("45-guide-6-have", "GUIDE", at.copy(pack = raw, pick = "s1", check = card, guide = g(Guide.Stop.PLAN, pack = "s1")), "Go on: in the camera"); look("45-guide-5-740", "GUIDE", at.copy(card = r0.copy(firmware = "1.8.0 build 7.4.0"), guide = g(Guide.Stop.SCRIPT, "R")), "From 7.4.0 to 7.3.9"); look("45-guide-7-r", "GUIDE", at.copy(guide = g(Guide.Stop.START, "R", Guide.Ran.UNSURE, "eosr"))); tap("I have done all of this"); see("Turn on the boot flag"); shot("45-guide-7-r")
        tap("Done"); shot("45-guide-7-next")
        look("46-companion", "COMPANION", at, "Look up the firmware"); for (p in com.au12.mlm.core.InCamera.Part.entries) look("46-companion-${p.name.lowercase()}", "COMPANION:${p.name}", at, p.title)
        look("19-switch", "SWITCH", at.copy(mine = Cameras.byId("R"), card = r0.copy(script = com.au12.mlm.core.Scripts.Job.OFF)), "Back in the reader"); look("02-safe", "SAFE", none, "The honest part"); look("19-fresh-loose", "FRESH", at.copy(again = raw, photos = pics(9, 9), card = card.copy(loose = listOf("NOTES.TXT", "MISC/PLAN.PDF"))), "2 other files"); tap("I don't need them"); see("Formatting erases this whole card"); shot("19-fresh-steps"); look("19-fresh-hurt", "FRESH", at.copy(again = raw, photos = pics(9, 8).map { if (it.copied) it else it.copy(hurt = "Sector 7") }), "can't be read whole"); tap("Go on without IMG_0412.CR2"); see("gone for good"); shot("19-fresh-give-up"); tap("Give up on it"); see("Formatting erases this whole card"); shot("19-fresh-without"); look("19-fresh-hidden", "FRESH", at.copy(photos = pics(9, 9), card = card.copy(hidden = true)), "Look for more photos"); tap("Go on all the same"); see("gone for good")
        // the steps stay while the card is in the camera, and go on when it is back. Another card starts anew
        val ready = at.copy(again = raw, photos = pics(9, 9)); look("19-fresh-steps", "FRESH", ready, "9 of 9 photos"); fake.value = ready.copy(card = null, photos = null, disk = null); see("9 of 9 photos"); shot("19-fresh-out")
        fake.value = ready.copy(photos = emptyList(), card = bare); see("The card is clean"); shot("19-fresh-back"); fake.value = ready.copy(photos = emptyList()); see("Magic Lantern kept itself"); shot("19-fresh-kept")
        look("19-fresh-steps", "FRESH", ready, "9 of 9 photos"); fake.value = ready.copy(card = null, photos = null, disk = null); see("9 of 9 photos"); fake.value = ready.copy(photos = pics(9, 2)); see("Copy and compare"); fake.value = ready.copy(card = null, photos = null, disk = null); see("Put the card in the reader")
        // a repair
        look("41-repair", "FIX", at.copy(check = card.copy(findings = listOf(Finding("autoexec", Weight.STOPS, "The file that starts Magic Lantern isn't on the card", "Put it there"), Finding("map", Weight.STOPS, "The card's map of used space is wrong, so new photos could overwrite old ones", "Draw it again")), plan = Plan(400, 4, 3), older = 312, checked = true)), "The file system"); look("41-repair-search", "FIX", at.copy(check = card.copy(needsSearch = true, unseen = 81_900_000_000, findings = listOf(Finding("map", Weight.STOPS, "The card's map of used space is wrong", "Search first")))), "How much to search"); look("41-repair-fine", "FIX", at.copy(check = card), "in order")
        look("41-repair-own", "FIX", at.copy(check = card.copy(installed = OnIt(null, "Magic Lantern", 20, 4), findings = listOf(Finding("ml-own", Weight.SMALL, "x", "y", false)))), "stays as it is")
        look("47-get", "GET", at, "Magic Lantern's own page")
        look("48-get-5d3", "GET", none.copy(mine = Cameras.byId("5D3"))); look("49-get-early", "GET", none.copy(mine = Cameras.byId("80D")), "forum"); look("50-get-other", "GET", none.copy(mine = Cameras.OTHER), "forum"); look("50-get-nobody", "GET", none, "EOS 5D Mark II")
        look("51-library", "LIBRARY", at, "Raw video"); look("52-library-first", "LIBRARY", UiState(packs = emptyList()), "has none inside"); look("52-library-r", "LIBRARY", none.copy(mine = Cameras.byId("R")), "5.130"); look("16-settings-r", "MORE", none.copy(mine = Cameras.byId("R")), "has run in it")
        look("53-build", "BUILD:b6", at)
        tap("Delete it"); see("2 setups are"); shot("54-delete")
        look("55-bundle", "BUNDLE:s1", at); tap("Share it"); shot("56-share")
        look("57-long", "BUNDLE:s3", at.copy(card = null)); tap("Rename it"); shot("58-rename")
        look("60-review-other", "PLAN", at.copy(pack = lib[4], pick = "b5", check = card.copy(otherCamera = "Canon EOS 6D", findings = swap, plan = Plan(18_000, 40, 3))), "Is this the right camera")
        look("61-review-firmware", "PLAN", at.copy(pick = "b6", pack = six, check = card.copy(firmware = "Firmware Version 1.1.4", findings = swap, plan = Plan(18_000, 40, 3))), "Another firmware")
        look("62-review-refused", "PLAN", at.copy(camera = Cameras.byId("R"), pack = lib[5], pick = "eosr", check = bare.copy(model = "Canon EOS R", refused = "The camera has firmware build 7.4.0. Magic Lantern only runs on build 7.3.9")), "Not for this camera")
        look("65-other", "HOME", at.copy(card = bare.copy(kind = "", findings = listOf(Finding("other", Weight.STOPS, "This was formatted by a computer (NTFS), and cameras don't read that. Nothing will be changed on it", "Copy what is on it, then format it in the camera", false)))), "Not a camera's card")
        look("37-optional", "MODULES", at.copy(camera = Cameras.byId("R"), mine = Cameras.byId("R"), card = card.copy(installed = OnIt("eosr-ml", "Magic Lantern", 9, 1)), modules = listOf(ModuleItem("lua", true, 90_000, true, emptyList()))), "Optional"); look("37-optional-module", "MODULE:filmback@card", at.copy(camera = Cameras.byId("R"), mine = Cameras.byId("R"), card = card.copy(installed = OnIt("eosr-ml", "Magic Lantern", 9, 1)), modules = listOf(ModuleItem("lua", true, 90_000, true, emptyList()))), "is on this phone. You see")
        look("70-5d", "HOME", at.copy(camera = five, card = card.copy(model = "Canon EOS 5D", filmback = true, installed = OnIt("5d", "Filmback", 0, 0), sectors = 15_000_000), disk = Disk(15_000_000, false)), "Filmback")
        look("71-lantern", "LANTERN", at); tap("Remove from this card"); shot("72-uninstall")
        look("80-arrival", "HOME", none.copy(arrival = Arrival(six.name, Arrival.Kind.BUILD, six, 14)), "Keep it on this phone"); look("81-arrival-have", "LIBRARY", at.copy(arrival = Arrival(six.name, Arrival.Kind.BUILD, six, 14, have = true)), "Already on this phone")
        look("86-news", "HOME", none.copy(news = true), "New in version 2.0")
        look("82-arrival-unknown", "MORE", none.copy(arrival = Arrival("autobuild-latest", Arrival.Kind.BUILD, null, 14)), "For which camera"); look("83-arrival-bundle", "HOME", none.copy(arrival = Arrival("Night sky", Arrival.Kind.BUNDLE, modules = 14, camera = "6D", build = "2025-06-20")))
        look("84-arrival-module", "HOME", at.copy(arrival = Arrival("dual_iso", Arrival.Kind.MODULE)), "On the card in the reader"); look("85-arrival-no", "HOME", none.copy(arrival = Arrival("holiday.zip", Arrival.Kind.NO, why = "There is no ML folder in that zip, so Magic Lantern couldn't run from it")), "can't be used")
        // Filmback's releases
        val f6 = Pack("b6f", "Filmback 0.6.0", false, "5D", "1.1.1", "0.6.0", emptyList(), emptySet(), bytes = 480_000, release = "0.6.0"); val fr = Pack("b1f", "Filmback 0.1.0", false, "R", "1.8.0", "0.1.0", listOf("lua", "filmback"), setOf("filmback"), bytes = 33_400_000, release = "0.1.0")
        val on5 = at.copy(camera = five, mine = five, packs = listOf(f6, fr) + lib, card = card.copy(model = "Canon EOS 5D", filmback = true, release = "0.5.0", installed = OnIt("5d", "Filmback", 0, 0)))
        fun change(has: String?, version: String, program: Boolean, lantern: Int, needs: Boolean = false, clash: List<String> = emptyList(), fresh: Int = 0, better: Int = 0, own: Int = 0, off: Int = 0) { update = com.au12.mlm.core.Update.Look(has, version, program, lantern, needs, clash, List(fresh) { "a$it" }, List(better) { "b$it" }, own, off, 0) }
        val bareR = none.copy(mine = Cameras.byId("R"), packs = emptyList()); look("139-get-r", "GET", bareR, "Download the newest"); look("140-get-5d", "GET", bareR.copy(mine = five), "Starts by itself")
        look("141-fetching", "GET", bareR.copy(fetching = Fetching("R", "0.1.0", 3_100_000, 8_069_283)), "of 8"); look("144-unfetched", "GET", bareR.copy(unfetched = "GitHub can't be reached. Is the phone on the internet?"), "Nothing was downloaded"); look("142-asking", "GET", bareR.copy(mine = five, fetching = Fetching("5D")), "Asking GitHub")
        look("130-release", "HOME", on5.copy(packs = lib, arrival = Arrival(f6.name, Arrival.Kind.BUILD, f6, 0)), "what it would change")
        change("0.5.9", "0.6.0", true, 0, fresh = 14, better = 14, own = 2, off = 1); look("131-update", "BUILD:b6f", on5, "Update the card")
        val onR = on5.copy(camera = Cameras.byId("R"), mine = Cameras.byId("R"), card = card.copy(model = "Canon EOS R", filmback = true, release = null, installed = OnIt("eosr", "Magic Lantern", 9, 1)))
        change(null, "0.1.0", true, 7, better = 17, clash = listOf("mfnec")); look("132-update-r", "BUILD:b1f", onR, "left as it is"); change("0.1.0", "0.1.0", false, 0, own = 1); look("133-update-none", "BUILD:b1f", onR.copy(card = onR.card!!.copy(release = "0.1.0")), "has all of it already")
        change(null, "0.1.0", true, 0, fresh = 35); look("143-add-r", "BUILD:b1f", onR.copy(card = onR.card!!.copy(filmback = false, installed = OnIt("eosr-ml", "Magic Lantern", 8, 1))), "Add it to the card")
        change("0.7.0", "0.6.0", true, 0, better = 3); look("134-update-back", "BUILD:b6f", on5, "Go back to this one"); look("135-home-newer", "HOME", on5, "Update Filmback")
        val arr = Arrival("Filmback's films", Arrival.Kind.FILMS, modules = 35, build = "0.7.0"); change("0.6.0", "0.7.0", false, 0, fresh = 3, better = 5, own = 1); look("136-films-alone", "HOME", on5.copy(arrival = arr), "Put them on the card")
        change(null, "0.7.0", false, 0, fresh = 3); look("137-films-old", "HOME", on5.copy(arrival = arr), "is older"); look("138-films-no-card", "HOME", on5.copy(card = null, arrival = arr), "Then the films can go onto it"); update = null
        // the tools of 1.2
        val old = Version(14_332, 0x1234abcd, "0.3, built 2026-12-20 18:02", true); fun put(v: Version?) { answer = v }
        put(old); look("110-swap", "HOME", at.copy(arrival = Arrival("mfnec", Arrival.Kind.MODULE, version = Version(14_796, 0x77aa0011, "0.4, built 2026-12-29 21:40"))), "Replace it on the card")
        look("111-swap-same", "HOME", at.copy(arrival = Arrival("mfnec", Arrival.Kind.MODULE, version = old)), "very same file")
        look("112-swap-unchecked", "HOME", at.copy(card = null, arrival = Arrival("mfnec", Arrival.Kind.MODULE, version = old)), "Then the module can go straight onto it")
        val eight = listOf("adv_int", "deflick", "dual_iso", "ettr", "lua", "mlv_lite", "mlv_play", "silent"); val mods = eight.map { ModuleItem(it, true, 41_000, true, emptyList()) }
        look("113-module-versions", "MODULE:lua@card", at.copy(modules = mods, kept = listOf(com.au12.mlm.core.Kept.One("lua/1", "lua", 1_766_500_000_000, 300_100, 77, "built 2026-11-02 10:11", java.io.File("x")))), "From before"); put(null)
        val on8 = at.copy(modules = mods, card = card.copy(installed = OnIt("s1", "Raw video", 14, 8)))
        val h0 = com.au12.mlm.core.Hunt.begin(eight, mapOf("mlv_play" to setOf("mlv_lite")))
        look("114-hunt", "HUNT", on8, "takes 5 starts at most"); look("115-hunt-1", "HUNT", on8.copy(hunt = h0), "All modules are off")
        val h1 = h0.said(false); look("116-hunt-2", "HUNT", on8.copy(hunt = h1), "On for this start"); look("116-hunt-home", "HOME", on8.copy(hunt = h1), "Find the bad module")
        var h2 = h1; while (!h2.over) h2 = h2.said("ettr" in h2.on); assertEquals(listOf("ettr"), h2.guilty); look("117-hunt-found", "HUNT", on8.copy(hunt = h2), "It is "); look("118-hunt-none", "HUNT", on8.copy(hunt = h0.said(true)), "It isn't a module")
        var h3 = h1; while (!h3.over) h3 = h3.said(true); look("119-hunt-unclear", "HUNT", on8.copy(hunt = h3), "isn't one alone")
        fun cells(n: Int) = List(100) { i -> if (i >= n) com.au12.mlm.core.Probe.Cell() else com.au12.mlm.core.Probe.Cell(true, 84_000_000, if (i == 41) 24 else 0, i in 55..57) }
        look("120-test", "TEST", at, "Quick test"); look("121-test-runs", "TEST", at.copy(busy = Busy("Testing the card"), test = CardTest(false, cells(63), 63, 100)), "To come")
        look("122-test-bad", "TEST", at.copy(test = CardTest(false, cells(100), 100, 100, com.au12.mlm.core.Probe.Result(cells(100), false, false, 84_000_000, 9_000_000, 209_000_000, 24, listOf("DCIM/100CANON/IMG_0412.CR2"), null))), "is failing")
        look("123-test-fake", "TEST", at.copy(test = CardTest(false, cells(40), 100, 100, com.au12.mlm.core.Probe.Result(cells(40), false, false, 84_000_000, 70_000_000, 209_000_000, 0, emptyList(), 8L shl 30))), "smaller than it says")
        look("124-photos-new", "PHOTOS", full, "Copy the new ones"); look("124-photos-clips", "PHOTOS", full.copy(twice = false), "won't count as safe"); look("124-photos-hurt", "PHOTOS", at.copy(photos = pics(9, 0).mapIndexed { i, p -> if (i == 2) p.copy(hurt = "Sector 7") else p }), "Copy all")
        fun logs(name: String, text: String, vararg m: Pair<String, com.au12.mlm.core.LogSet.Module>, more: Map<String, String> = emptyMap()) = com.au12.mlm.core.LogSet(name, 0, mapOf("ML/LOGS/MFNEC.LOG" to text.toByteArray(), "ML/LOGS/BOOT.LOG" to "same".toByteArray()) + more.mapValues { it.value.toByteArray() }, mapOf("magic.cfg: focus.peaking" to if (m.size > 1) "1" else "0"), m.toMap())
        val lines = (1..40).map { "%05d mfnec: event 0x%08x, focus step $it".format(it * 131, it * 7919) }; val v3 = com.au12.mlm.core.LogSet.Module(true, 14_332, "1234abcd"); val v4 = com.au12.mlm.core.LogSet.Module(true, 14_796, "77aa0011")
        two = Result.success(com.au12.mlm.core.Compare(logs("Good start", lines.joinToString("\n"), "mfnec" to v3), logs("On the card now", (lines.take(22) + "02890 mfnec: error, lens doesn't answer" + "02891 mfnec: give up" + lines.drop(25)).joinToString("\n"), "mfnec" to v4, "lua" to v3, more = mapOf("CRASH00.LOG" to "ASSERT")), true))
        val sets = at.copy(sets = listOf(Backup("1", "Good start", "", 1_766_500_000_000, 0)))
        look("126-compare", "COMPARE", sets, "2 lines new"); look("127-diff", "DIFF:1|card|true|ML/LOGS/MFNEC.LOG|ML/LOGS/MFNEC.LOG", sets); Thread.sleep(300); shot("127-diff"); see("lens doesn't answer"); two = null; look("128-compare-first", "COMPARE", at, "Two sets are needed")
        // films
        fun films(vararg n: String) = n.map { com.au12.mlm.core.Film.read("$it.FLM", app.assets.open("lab/films/$it.FLM").use { x -> x.readBytes() })!! }
        val ship = films("PORTR400", "GOLD200", "EKTAR100", "VELVIA50", "ACROS100", "HP5"); val mine = com.au12.mlm.core.Film.read("NIGHTBUS.FLM", "NAME Night Bus 800\nMAKER Mine\nKIND CINE\nDESC Green tunnels and red lights\nACCENT 30 120 90\nACCENT2 230 60 40\n".toByteArray())!!
        val r = Cameras.byId("R"); val filmed = at.copy(camera = r, mine = r, card = card.copy(filmback = true, installed = OnIt("eosr", "Magic Lantern", 9, 1)))
        look("130-films", "FILMS", filmed.copy(shelf = Shelf(ship.take(4), listOf(mine) + ship.take(4), listOf(mine), ship, 56)), "Put this on the card"); look("131-films-none", "FILMS", none.copy(mine = r, shelf = Shelf(null, emptyList(), listOf(mine), ship, 56)), "Connect a card reader")
        // newer recipes, only for the film that nobody has changed
        fun other(f: com.au12.mlm.core.Film, more: String) = com.au12.mlm.core.Film.read(f.file, f.bytes + more.toByteArray())!!
        val once = other(ship[0], "# once\n"); val then = listOf(once, other(ship[1], "# mine\n")) + ship.subList(2, 4)
        look("137-films-newer", "FILMS", filmed.copy(shelf = Shelf(then, then, emptyList(), ship, 56, setOf(com.au12.mlm.core.Films.cksum(once.bytes)))), "One film has a newer recipe")
        rule.onNodeWithText("One film has a newer recipe").performClick(); rule.waitForIdle(); assertEquals(listOf(ship[0].sum, then[1].sum, ship[2].sum, ship[3].sum), sums)
        // sorted with a finger, and with keys
        look("130-films-sort", "FILMS", filmed.copy(shelf = Shelf(ship.take(4), ship.take(4), emptyList(), ship, 56)))
        val grip = rule.onNodeWithContentDescription("Sort Ektar 100, place 3").performScrollTo(); grip.performTouchInput { down(center); repeat(14) { moveBy(androidx.compose.ui.geometry.Offset(0f, -10.dp.toPx())) }; up() }; rule.waitForIdle()
        assertEquals(listOf("Ektar 100", "Portra 400", "Gold 200", "Velvia 50"), order)
        grip.requestFocus(); grip.performKeyInput { keyDown(androidx.compose.ui.input.key.Key.DirectionDown); keyUp(androidx.compose.ui.input.key.Key.DirectionDown) }; rule.waitForIdle(); assertEquals(listOf("Portra 400", "Gold 200", "Velvia 50", "Ektar 100"), order)
        rule.onNodeWithContentDescription("Add Acros 100").performScrollTo().performClick(); rule.waitForIdle(); assertEquals("Acros 100", order[0]); assertEquals(5, order.size)
        look("132-film", "FILM:NIGHTBUS.FLM", filmed.copy(shelf = Shelf(ship.take(4), ship.take(4), listOf(mine), ship, 56)), "Open it in the film creator"); look("133-film-shipped", "FILM:VELVIA50.FLM", filmed.copy(shelf = Shelf(ship.take(4), ship.take(4), listOf(mine), ship, 56)), "Take it off")
        look("134-lab", "LAB", filmed.copy(shelf = Shelf(ship, ship, listOf(mine), ship, 56), developed = Fresh("NIGHTBUS.FLM", "Night Bus 800", "")), "Put it on the card"); look("135-library-films", "LIBRARY", none.copy(mine = r), "Film creator")
        look("136-films-5d", "FILMS", filmed.copy(camera = five, mine = five, shelf = Shelf(ship.take(4), ship.take(4), emptyList(), ship, 40)), "Newer than the camera's Filmback")
        // the knowledge base
        look("30-learn", "LEARN", at, "Start here"); rule.onNodeWithContentDescription("Search in Help").performTextInput("focus"); rule.waitForIdle(); see("focus peaking"); shot("31-learn-search")
        for (t in com.au12.mlm.core.Learn.topics) { look("32-topic-${t.id}", "TOPIC:${t.id}", none, t.title); for (x in t.see) assertNotNull(x, com.au12.mlm.core.Learn.topic(x)) }
        look("33-modules", "ALL", at, "Raw video"); look("34-module", "MODULE:dual_iso", none, "Switch it off again after use")
        val there = listOf(ModuleItem("dual_iso", true, 41_000, true, emptyList()), ModuleItem("mymod", true, 12_000, false, listOf("fio_malloc", "shamem_read", "NotifyBox", "msleep", "edmac")), ModuleItem("ettr", false, 38_000, true, emptyList()), ModuleItem("mlv_lite", true, 88_000, true, emptyList()))
        look("35-module-card", "MODULE:dual_iso@card", at.copy(modules = there), "Loads when"); look("36-module-wrong", "MODULE:mymod@card", at.copy(modules = there), "and 1 more"); look("37-modules-card", "MODULES", at.copy(modules = there), "It won't load")
        val unfit = raw.copy(unfit = mapOf("mymod" to listOf("fio_malloc")))
        look("55-bundle-unfit", "BUNDLE:s1", at.copy(packs = lib.map { if (it.id == "s1") unfit else it }), "Doesn't fit this build")
        // it doesn't start
        fun step(id: String, ok: Boolean?, what: String, why: String, help: String? = null, fix: Boolean = false) = com.au12.mlm.core.StartStep(id, ok, what, why, help, fix)
        val good = listOf(step("card", true, "The camera can read the card", "It is formatted as FAT32, as cameras do."), step("file", true, "autoexec.bin is there", "That is Magic Lantern itself."), step("flag", true, "The card is bootable", "The mark that tells the camera to start from this card."), step("fits", true, "It is made for this camera", "For the EOS 6D."))
        val asks = listOf(step("firmware", null, "The camera's firmware is 1.1.6", "The build only runs with that one. No photo on the card says which one the camera has.", "In the camera: MENU, yellow tabs with the wrench, Firmware ver."), step("switch", null, "The camera's boot flag has to be on", "It has to be turned on once for each camera.", "Open Magic Lantern on the first page, then In the camera."))
        look("75-start-first", "START", at, "Look at this card"); look("75-start-no-card", "START", none, "No card in the reader")
        look("76-start-bad", "START", at.copy(start = good.take(2) + step("flag", false, "The card isn't bootable", "Without this mark, the camera doesn't look for Magic Lantern. Formatting on a computer or a phone removes it.", "The app can set it. Photos aren't touched.", true) + good.last() + asks), "Make it bootable")
        look("78-start-unknown", "START", at.copy(start = good + asks, resting = setOf("dual_iso", "ettr")), "Switch the same ones on again"); look("79-start-good", "START", at.copy(start = good), "Everything looks right")
        // settings on the phone
        look("73-settings", "LANTERN", at.copy(backups = listOf(Backup("1", "Settings of Dec 24", "6D", 1_766_500_000_000, 6), Backup("2", "Before the update", "5D3", 1_764_500_000_000, 4))), "Before the update"); tap("Settings of Dec 24"); shot("74-settings-open")
        look("28-flag-off", "HOME", at.copy(photos = pics(3, 3), card = card.copy(starts = false)), "Make it bootable")
        scale.value = 1.6f
        look("90-large-home", "HOME", full); look("91-large-library", "LIBRARY", at); look("92-large-plan", "PLAN", at.copy(pack = lib[4], pick = "b5", check = card.copy(otherCamera = "Canon EOS 6D", findings = swap, plan = Plan(18_000, 40, 3)))); look("93-large-bundle", "BUNDLE:s1", at); look("94-large-learn", "LEARN", at); look("95-large-topic", "TOPIC:start", at); look("96-large-first", "HOME", none); look("98-large-guide", "GUIDE", none.copy(guide = g(Guide.Stop.FIRMWARE))); look("99-large-copy", "COPY", full.copy(haul = Haul(38, 1, 38, 38, over = true))); look("97-large-start", "START", at.copy(start = good.take(2) + asks))
    }
}
