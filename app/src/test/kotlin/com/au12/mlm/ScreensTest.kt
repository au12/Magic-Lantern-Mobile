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
            Room(dark, false, true) { Everything(fake.value ?: s.copy(possible = look != "small"), app.bench) }
        }
        settle()
        val none = look == "small" // a phone without USB can still practice
        see(if (none) "No USB on this phone" else "Plug in your card reader"); shot("01-reader")
        fake.value = UiState(reader = ReaderState.EMPTY, readerName = "Reader"); shot("02-card")
        fake.value = UiState(reader = ReaderState.CARD, busy = Busy("Looking at the card", "Reading the folders", 0.4f)); shot("03-looking")
        fake.value = null
        tap(if (none) "Try a practice card" else "Try it with a practice card")
        assertNull(app.bench.ui.value.trouble)
        see("to fix"); shot("04-found")
        tap("Fix issues"); shot("05-fix")
        tap("Copy photos to the phone first"); settle { app.bench.ui.value.photos != null && app.bench.ui.value.busy == null }
        repeat(12) { settle(); Thread.sleep(30) }
        shot("06-photos"); back()
        val full = app.bench.ui.value
        fake.value = full.copy(busy = Busy("Repairing the card", "Writing, and reading it back", 0.63f, true)); back(); shot("07-working"); fake.value = null; settle()
        tap("Fix issues"); tap("Fix it now")
        assertNull(app.bench.ui.value.trouble); see("All fixed"); shot("08-fixed")
        val c = app.bench.ui.value.card!!
        assertTrue(c.good); assertTrue(c.starts); assertEquals(full.card!!.photos, c.photos)
        tap("Modules"); shot("09-modules")
        rule.onNodeWithContentDescription("doom").performScrollTo().performClick(); settle()
        assertNull(app.bench.ui.value.trouble); assertNull(app.bench.ui.value.message)
        val m = app.bench.ui.value.modules!!.first { it.name == "doom" }
        assertNotEquals(m.on, full.modules?.firstOrNull { it.name == "doom" }?.on)
        back(); see("This card is fine"); shot("10-fine")
        tap("More"); shot("11-more")
        tap("What is on it"); shot("12-card"); back()
        tap("What goes on it"); shot("13-load"); back()
        tap("Prepare an EOS R"); shot("14-switch"); back()
        tap("The camera doesn't see the card"); shot("15-help"); back()
        tap("Send this app's report"); shot("16-report")
        val r = app.record.report(app.bench.ui.value) { _, _ -> null }.readText()
        assertTrue(r, "Marked for Magic Lantern: true" in r && "WHAT HAPPENED" in r)
        back()
        tap("Undo the last change"); see("as it was before")
        fake.value = UiState(reader = ReaderState.CARD, card = c.copy(adopted = true, kind = "")); shot("17-adopted")
        fake.value = UiState(reader = ReaderState.CARD, card = c, unfinished = true); shot("18-cut-off")
        fake.value = null; rule.waitForIdle()
        app.bench.fix(); settle(); app.bench.starts(false); settle(); see("is asleep"); shot("19-asleep")
        tap("Wake it up"); see("This card is fine")
        app.bench.eject(); settle(); see(if (none) "No USB on this phone" else "Plug in your card reader")
    }
}
