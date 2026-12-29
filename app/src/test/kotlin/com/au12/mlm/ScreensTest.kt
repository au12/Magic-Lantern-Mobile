package com.au12.mlm

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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
    private var pulse: Pulse? = null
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
    private fun see(text: String) = rule.onNodeWithText(text, substring = true).assertExists()

    @After fun away() { app.bench.practice(false) }

    @Test fun walk() {
        when (look) { "small" -> RuntimeEnvironment.setQualifiers("w320dp-h560dp-xhdpi"); "wide" -> RuntimeEnvironment.setQualifiers("w1100dp-h720dp-mdpi") }
        rule.setContent {
            val s by app.bench.ui.collectAsState()
            Room(dark, false) { Everything(fake.value ?: s.copy(possible = look != "small"), acts) }
        }
        settle()
        val none = look == "small" // a phone without USB can still practice
        see(if (none) "No USB host on this phone" else "Connect a USB card reader"); shot("01-reader")
        fake.value = UiState(reader = ReaderState.EMPTY, readerName = "Reader"); shot("02-card")
        fake.value = null
        tap("Try it with a practice card")
        assertNull(app.bench.ui.value.trouble)
        // nothing is looked at before somebody says so
        assertNull(app.bench.ui.value.card); see("Nothing has been read or changed yet"); shot("03-connected")
        tap("Options"); shot("04-options"); back()
        tap("Check card"); assertNull(app.bench.ui.value.trouble)
        see("problems found"); shot("05-found")
        val full = app.bench.ui.value
        tap("Log"); shot("06-log"); assertTrue(app.bench.log().any { it.tag == "PLAN" }); back()
        pulse = Pulse("Looking for lost photos", 154_000, 731, 0.17f, 96_214, null, 0, 40)
        fake.value = full.copy(busy = Busy("Searching for lost photos")); shot("07-searching")
        pulse = Pulse("Reading the folders", 9_000, null, null, 212, "READ lba=33280 n=64", 5_400, 0)
        fake.value = full.copy(busy = Busy("Checking the card")); shot("08-waiting")
        pulse = Pulse("Writing to the card, and reading it back", 1_000, null, 0.63f, 1_204, null, 0, 0)
        fake.value = full.copy(busy = Busy("Repairing the card", writing = true)); shot("09-writing"); fake.value = null; settle()
        tap("Review the repair"); shot("10-review")
        // each part can be left out, and the plan is made anew
        rule.onNodeWithContentDescription("Put lost photos back").performScrollTo().performClick(); settle()
        assertNull(app.bench.ui.value.trouble); assertFalse(app.bench.ui.value.wish.restore); assertTrue(app.bench.ui.value.card!!.photos < full.card!!.photos); assertTrue(app.bench.ui.value.card!!.lost > 0)
        rule.onNodeWithContentDescription("Put lost photos back").performClick(); settle(); assertEquals(full.card.photos, app.bench.ui.value.card!!.photos)
        rule.onNodeWithContentDescription("Remove empty phone folders").performScrollTo().performClick(); settle(); shot("11-review-2")
        tap("Copy photos to the phone first"); settle { app.bench.ui.value.photos != null && app.bench.ui.value.busy == null }
        repeat(12) { settle(); Thread.sleep(30) }
        shot("12-photos"); back()
        tap("Write the changes")
        assertNull(app.bench.ui.value.trouble); see("repaired and verified"); shot("13-verified")
        val c = app.bench.ui.value.card!!
        assertTrue(c.good); assertTrue(c.starts); assertEquals(full.card.photos, c.photos); assertEquals(0, c.leftovers)
        tap("Modules"); shot("14-modules")
        rule.onNodeWithContentDescription("doom").performScrollTo().performClick(); settle()
        assertNull(app.bench.ui.value.trouble); assertNull(app.bench.ui.value.message)
        val m = app.bench.ui.value.modules!!.first { it.name == "doom" }
        assertNotEquals(m.on, full.modules?.firstOrNull { it.name == "doom" }?.on)
        back(); see("No problems found"); shot("15-fine")
        tap("More"); shot("16-more")
        tap("What is on it"); shot("17-info"); back()
        tap("What is installed"); shot("18-install"); back()
        tap("Prepare an EOS R"); shot("19-switch"); back()
        tap("The camera doesn't see the card"); shot("20-help"); back()
        tap("Send this app's report"); shot("21-report")
        val r = app.record.report(app.bench.ui.value) { _, _ -> null }.readText()
        assertTrue(r, "Boot flag set: true" in r && "WHAT HAPPENED" in r && "STEP Reading the folders" in r)
        back()
        tap("Undo the last change"); see("as it was before")
        fun card(k: CardInfo, u: (UiState) -> UiState = { it }) = u(UiState(reader = ReaderState.CARD, disk = Disk(249_737_216, false), logged = 40, card = k))
        val large = c.copy(sectors = 249_737_216, clusterBytes = 131072, photos = 1500, model = "Canon EOS R")
        fake.value = card(large.copy(needsSearch = true, unseen = 81_900_000_000)); see("map of used space"); shot("22-search")
        fake.value = card(large.copy(photos = 0, older = 312, lantern = false, starts = false)); see("The card looks formatted"); shot("29-formatted")
        fake.value = card(large.copy(adopted = true, kind = "")); shot("23-adopted")
        fake.value = card(large.copy(incomplete = true)); shot("24-incomplete")
        fake.value = card(large.copy(incomplete = true, strange = true)); shot("24b-strange")
        fake.value = card(large.copy(findings = listOf(com.au12.mlm.core.Finding("two", com.au12.mlm.core.Weight.HARMS, "Folders from before lie 5 sectors beside this file system", "Copy them", false)))); shot("24c-two")
        fake.value = card(large) { it.copy(card = null, unfinished = true) }; shot("25-cut-off")
        fake.value = UiState(reader = ReaderState.STUCK); shot("26-stuck")
        fake.value = card(large.copy(sectors = 15_000_000, model = "Canon EOS 5D")) { it.copy(camera = Camera.EOS_5D, disk = Disk(15_000_000, false)) }; shot("27-5d")
        fake.value = null; rule.waitForIdle()
        app.bench.fix(); settle(); app.bench.starts(false); settle(); see("The boot flag is off"); shot("28-flag")
        tap("Set the boot flag"); see("No problems found")
        app.bench.eject(); settle(); see(if (none) "No USB host on this phone" else "Connect a USB card reader")
    }
}
