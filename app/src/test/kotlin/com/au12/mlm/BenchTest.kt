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
    private fun kit() = Kit.read("eosr", "Filmback", "EOS R", app.assets.open("eosr.zip"))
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
        assertEquals(Camera.EOS_R, c.camera); assertFalse(c.card!!.good); assertTrue(c.card!!.fixable); assertEquals(Mood.PROBLEMS, c.mood)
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
        assertTrue(b.ui.value.card!!.starts)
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
        val s = Socket(); val b = Bench(app, app.record, s); val card = Practice.blank("exfat-8")
        s.ok = true; s.plug(FakeReader(card)); wait(b, "the card") { it.disk != null }; b.check(); wait(b, "the check") { it.card != null && it.busy == null }
        assertTrue(b.ui.value.card!!.good); assertNull(b.ui.value.camera)
        b.camera(Camera.EOS_R); wait(b, "the choice") { it.busy == null && it.camera == Camera.EOS_R }
        assertTrue(b.ui.value.card!!.fresh); assertEquals(Mood.READY, b.ui.value.mood)
        b.fix(); wait(b, "the set-up") { it.done != null }
        assertEquals("Card set up and verified", b.ui.value.done)
        val v = Opening(Overlay(card)).volume!!
        assertEquals(Flags.State.START, Flags.read(v))
        for ((n, d) in kit().files) assertArrayEquals(n, d, v.bytes(v.find(n)!!))
        b.openModules(); wait(b, "the modules") { it.modules != null && it.busy == null }
        assertTrue(b.ui.value.modules!!.single { it.name == "filmback" }.on); assertTrue(b.ui.value.modules!!.all { it.fits })
        b.load(Load.LANTERN); wait(b, "Magic Lantern alone") { it.busy == null }; assertTrue(b.ui.value.card!!.good)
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
