package com.au12.mlm

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.BatteryManager
import android.os.SystemClock
import androidx.core.content.IntentCompat
import androidx.core.content.FileProvider
import com.au12.mlm.core.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors

/** The one place that works on a card. Everything runs one after the other, on a thread of its own. */
class Bench(private val context: Context, private val record: Record, private val ports: Ports = Readers(context)) : Actions {
    private val state = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = state

    private val work = Executors.newSingleThreadExecutor { Thread(it, "card") }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val prefs = context.getSharedPreferences("app", Context.MODE_PRIVATE)
    private val journals = File(context.filesDir, "journals").apply { mkdirs() }
    private val ownFile = File(context.filesDir, "own.zip")

    private var pipe: Pipe? = null
    private var port: Port? = null
    private var reader: Reader? = null
    private var card: Cache? = null
    private var disk: Reader.Card? = null
    /** The beginning of the card that was looked at. Nothing is written if it is another one now. */
    private var face = 0
    private var watched: Watched? = null
    private var checkup: Checkup? = null
    /** What was seen on this card where no file is. */
    private var seen = Searched()
    /** The files as they are now: as repaired in memory, or as read again after a change. */
    private var now: Volume? = null
    /** What the job at work is doing, or what the last one did. */
    @Volatile private var trace = Trace()
    private val lines = ArrayList<Trace.Line>()
    /** Something has been written in this job. */
    @Volatile private var wrote = false
    /** Asks the screen for something only an activity can do. */
    var screen: Screen? = null
    interface Screen { fun pickModule(); fun pickZip(); fun open(i: Intent); fun askForNotes() }

    init {
        state.update { it.copy(possible = ports.possible, detailed = record.detailed,
            load = Load.entries.firstOrNull { l -> l.name == prefs.getString("load", null) } ?: Load.FILMBACK, ownName = prefs.getString("own", null)) }
        ports.listen({ d, here -> if (here) plugged(d, false) else unplugged(d) }, { d -> if (ports.allowed(d)) plugged(d, false) else if (pipe == null) state.update { it.copy(reader = ReaderState.REFUSED) } })
        ports.find()?.let { plugged(it, true) }
        record.cutOff?.let { j -> state.update { it.copy(message = "Last time, the app was closed in the middle of: $j. Its log is in the report") } }
        scope.launch { while (true) { delay(if (state.value.reader == ReaderState.EMPTY) 600 else 2000); watch() } }
    }

    private fun log(what: String, text: String) = record.add(what, text)

    // ---- the log on the screen

    private var told = 0L
    private fun line(l: Trace.Line) {
        record.add("log", "${Trace.stamp(l.ms)} ${l.tag} ${l.text}${if (l.tech.isEmpty()) "" else " | ${l.tech}"}")
        val n = synchronized(lines) {
            if (l.live && lines.lastOrNull()?.let { it.live && it.tag == l.tag } == true) lines[lines.size - 1] = l else lines += l
            if (lines.size > 3000) lines.subList(0, 500).clear()
            lines.size
        }
        val t = SystemClock.elapsedRealtime()
        if (t - told > 80 || !l.live) { told = t; state.update { it.copy(logged = n) } }
    }
    override fun log(): List<Trace.Line> = synchronized(lines) { lines.toList() }

    override fun pulse(): Pulse? {
        if (state.value.busy == null) return null
        val t = trace; val now = t.ms; val a = t.asked
        val f = if (t.total > 0) (t.done.toFloat() / t.total).coerceIn(0f, 1f) else null
        return Pulse(t.step, now - t.stepSince, t.left, f, t.commands, a, if (a == null) 0 else now - t.askedAt, if (a == null) now - maxOf(t.answeredAt, t.stepSince) else 0)
    }

    /** Looks after a job from outside: a reader that keeps silent can't say so itself. */
    private fun guard(t: Trace, title: String, real: Boolean) = scope.launch {
        while (true) {
            delay(1000)
            val a = t.asked; val w = t.ms - t.askedAt
            if (a != null && w > 3000) t.say("WAIT", "No answer from the reader for ${w / 1000} s", a, true)
            if (real) WorkService.progress(context, if (t.total > 0) t.done.toFloat() / t.total else null, if (state.value.busy?.writing == true) "Leave the card in" else t.step)
        }
    }

    // ---- the reader

    /** Android asks by itself when a reader is plugged in, and then opens the app with it. The app only [ask]s for one that was there before. */
    private fun plugged(d: Port, ask: Boolean) {
        if (state.value.practice || pipe?.alive == true) return
        if (!ports.allowed(d)) {
            state.update { it.copy(reader = ReaderState.ASKING) }
            if (ask) ports.ask(d)
            return
        }
        scope.launch {
            withContext(work) {
                try {
                    if (pipe != null) return@withContext
                    val p = ports.open(d)
                    if (p == null) { log("reader", "could not be taken over"); state.update { it.copy(reader = ReaderState.REFUSED) }; return@withContext }
                    val r = Reader(p) { m -> if (state.value.busy != null) trace.say("USB", m) else log("reader", m) }
                    pipe = p; reader = r; port = d
                    val name = r.name()
                    val open = ports.mounted()
                    log("reader", "$name, ${d.about}, ${r.slots} slots, removable storage in Android: ${open.ifEmpty { listOf("none") }.joinToString()}")
                    state.update { it.copy(reader = ReaderState.EMPTY, readerName = name, released = false, trouble = null, mounted = "mounted" in open) }
                } catch (e: ReaderStuck) { log("reader", "$e"); gone(ReaderState.STUCK) } catch (e: IOException) { log("reader", "$e"); gone() }
            }
            watch()
        }
    }

    /** The app was opened by plugging a reader in: it is allowed then. */
    fun arrived(i: Intent?) {
        if (i?.action != UsbManager.ACTION_USB_DEVICE_ATTACHED) return
        IntentCompat.getParcelableExtra(i, UsbManager.EXTRA_DEVICE, UsbDevice::class.java)?.let { if (AndroidPipe.isReader(it)) plugged(Readers.port(it), false) }
    }

    override fun allowReader() { ports.find()?.let { plugged(it, true) } ?: state.update { it.copy(reader = ReaderState.NONE) } }

    private fun unplugged(d: Port) {
        if (pipe != null && port?.id != d.id) return
        log("reader", "unplugged")
        // at once, and not when the card's thread has time: it may be waiting for just this reader
        pipe?.alive = false
        if (!state.value.practice) scope.launch { withContext(work) { gone() } }
    }
    private val there get() = pipe?.alive == true

    private fun gone(to: ReaderState = ReaderState.NONE) {
        pipe?.let { ports.close(it) }; pipe = null; reader = null; port = null
        nothing(to)
        state.update { it.copy(readerName = "") }
    }

    /** No card, whatever there was. */
    private fun nothing(to: ReaderState) {
        card = null; disk = null; watched = null; checkup = null; now = null; seen = Searched()
        state.update { it.copy(reader = to, disk = null, card = null, busy = null, photos = null, modules = null, rescued = null, trouble = null, done = null, unfinished = false, undo = null, released = false,
            depth = Depth.QUICK, asked = null, wish = Wish(phone = false)) }
    }

    /** Has a card been put in, or taken out? */
    private suspend fun watch() {
        val s = state.value
        if (s.practice || s.busy != null || reader == null) return
        withContext(work) {
            val r = reader ?: return@withContext
            try {
                if (card == null) {
                    val full = (0 until r.slots).filter { r.ready(it) }
                    for (slot in full.take(1)) {
                        val c = r.card(slot)
                        log("card", "slot $slot, ${c.sectors} sectors${if (c.locked) ", locked" else ""}")
                        disk = c; insert(c, c.locked)
                        if (full.size > 1) state.update { it.copy(message = "There are ${full.size} cards in the reader. The app works on the one in slot ${slot + 1}, ${Trace.size(c.sectors * SECTOR)}") }
                        return@withContext
                    }
                } else if ((0 until r.slots).none { r.ready(it) } || disk?.gone == true) out()
            } catch (e: CardGone) { if (!there) gone() else out() }
            catch (e: ReaderStuck) { log("reader", "$e"); if (there) gone(ReaderState.STUCK) else gone() }
            catch (e: IOException) { log("card", "$e"); state.update { it.copy(trouble = e.message) } }
        }
    }

    /** A card is there. Nothing on it is read, but for a job of the app's own that was cut off. */
    private fun insert(c: Blocks, locked: Boolean) {
        val w = Watched(c, trace); val k = Cache(w)
        watched = w; card = k; seen = Searched(); checkup = null; now = null
        synchronized(lines) { lines.clear() }
        val cut = heads().filter { it.state == Journal.State.WRITING && it.sectors == c.sectors }.mapNotNull { Journal.read(it.file)?.match(k) }
        val open = cut.any { it != Journal.Match.OTHER && it != Journal.Match.TOUCHED }
        // finishing it now could undo what the camera has written since
        val touched = !open && Journal.Match.TOUCHED in cut
        k.drop()
        if (touched) log("journal", "a job was cut off on this card, and something else has written to it since")
        if (open) log("journal", "a job was cut off on this card")
        state.update { it.copy(reader = ReaderState.CARD, disk = Disk(c.sectors, locked), card = null, trouble = null, released = false, unfinished = open, logged = 0, battery = battery(),
            message = if (touched) "The last job on this card was cut off, and a phone, a computer or the camera has written to it since. Check it again" else it.message) }
    }

    private fun out() { log("card", "taken out"); nothing(ReaderState.EMPTY) }

    private fun battery() = try { context.getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 1..100 } ?: 100 } catch (_: RuntimeException) { 100 }

    // ---- work

    /** Runs [what] on the card's thread, with a log of what is going on. [quiet]: only a moment, and the page shows it itself. */
    private fun job(title: String, writing: Boolean = false, quiet: Boolean = false, what: suspend () -> Unit) {
        if (state.value.busy != null) return
        if (!quiet) synchronized(lines) { lines.clear() }
        wrote = false
        val t = Trace(out = ::line)
        t.each = if (record.detailed) { m -> record.add("cmd", m) } else null
        trace = t; watched?.trace = t; watched?.lenient = false
        state.update { it.copy(busy = Busy(title, writing = writing, quiet = quiet), released = false, trouble = null, done = null, message = null, logged = if (quiet) it.logged else 0) }
        val real = !state.value.practice
        if (real && !quiet) screen?.askForNotes()
        if (real) WorkService.start(context, title)
        record.job(title)
        t.say("JOB", title, "app ${BuildConfig.VERSION_NAME}, reader ${state.value.readerName.ifEmpty { "unknown" }}")
        val look = guard(t, title, real)
        fun fail(text: String) = state.update { it.copy(trouble = text) }
        fun lost(e: Exception, to: ReaderState?) {
            t.say("FAIL", e.message ?: "$e", t.recent().lastOrNull() ?: "")
            if (to != null) gone(to) else if (!there) gone() else out()
            state.update { it.copy(message = if (wrote) "The connection was lost while writing. Put the card back in: the app finishes the job or takes it back" else "The connection to the card was lost. Nothing on it was changed") }
        }
        scope.launch {
            try { withContext(work) { what() }; t.say("DONE", "$title: finished", "${t.commands} commands to the reader") }
            catch (_: Stopped) { t.say("STOP", "Stopped. Nothing on the card was changed"); state.update { it.copy(message = "Stopped. Nothing on the card was changed") } }
            catch (e: CardGone) { lost(e, null) }
            catch (e: ReaderStuck) { log("reader", t.recent().takeLast(40).joinToString("\n")); lost(e, if (there) ReaderState.STUCK else null) }
            catch (e: IOException) { t.say("FAIL", e.message ?: "$e"); log("failed", e.stackTraceToString().take(1500)); fail(e.message ?: "The card can't be read") }
            catch (e: RuntimeException) { t.say("FAIL", "$e"); log("failed", e.stackTraceToString().take(3000)); fail("The app made a mistake. " + (if (wrote) "It was writing at that moment: check the card again" else "Nothing on the card was changed") + ". Please send a report") }
            catch (_: OutOfMemoryError) { t.say("FAIL", "Out of memory"); fail("The phone has too little free memory for this. " + if (wrote) "Check the card again" else "Nothing on the card was changed") }
            look.cancel()
            t.holding = false
            record.job(null)
            state.update { it.copy(busy = null, logged = synchronized(lines) { lines.size }) }
            if (real) WorkService.stop(context)
        }
    }

    private fun progress(p: Float) = trace.beat((p * 1000).toLong(), 1000, tag = "PROG")

    /** From here on Stop is ignored, and what was written is never called unchanged. */
    private fun <T> writes(what: () -> T): T { trace.holding = true; wrote = true; return try { what() } finally { trace.holding = false } }

    // ---- looking

    private val kits = HashMap<String, Kit>()
    private fun kit(c: Camera): Kit? {
        val load = state.value.load
        if (load == Load.NOTHING) return null
        if (load == Load.OWN && ownFile.exists()) return Kit.read("own", state.value.ownName ?: "Your own", c.title, ownFile.inputStream())
        val k = kits.getOrPut(c.id) { Kit.read(c.id, "Filmback", c.title, context.assets.open(c.zip)) }
        return if (load == Load.LANTERN && k.hasMl) k.mlOnly() else k
    }

    private fun cameraFor(model: String?, v: Volume): Camera? = state.value.asked
        ?: Camera.entries.firstOrNull { c -> c.models.any { it.equals(model, true) } }
        ?: when {
            v.find("ML/modules/R_180.sym") != null -> Camera.EOS_R
            v.find("FILMBACK/FILMBACK.BIN") != null -> Camera.EOS_5D
            else -> null // the person says it: a wrong guess would put the wrong program on the card
        }

    override fun check() {
        if (state.value.busy != null) return
        seen = Searched()
        state.update { it.copy(wish = Wish(phone = false, search = if (it.depth == Depth.FULL) Wish.ALL else 0L), card = null, photos = null) }
        job("Checking the card") { examine() }
    }
    override fun depth(d: Depth) = state.update { it.copy(depth = d) }

    override fun search(bytes: Long) {
        if (state.value.busy != null) return
        state.update { it.copy(wish = it.wish.copy(search = bytes)) }
        job("Searching for lost photos") { examine() }
    }

    override fun bringBack() {
        if (state.value.busy != null) return
        state.update { it.copy(wish = it.wish.copy(search = Wish.ALL, deleted = true, restore = true)) }
        job("Searching the free space") { examine() }
    }

    /** Another plan for the same card. Nothing is searched twice for it. */
    override fun wish(w: Wish) {
        state.update { it.copy(wish = w) }
        replan()
    }
    private fun replan() {
        if (state.value.card == null || state.value.busy != null) return
        job("Updating the plan", quiet = true) { do examine() while (checkup?.wish != state.value.wish) }
    }

    private fun examine() {
        val c = card ?: throw CardGone()
        c.drop(); watched?.forgive()
        val t = trace; val wish = state.value.wish
        var cam: Camera? = null; var firmware: String? = null
        val up = Checkup(c, { model, v ->
            cam = cameraFor(model, v); firmware = firmware(v)
            // this Magic Lantern would only hang an EOS R with the newer build
            if (cam == Camera.EOS_R && firmware?.contains("7.4.0") == true) { t.say("WARN", "This EOS R has build 7.4.0. Magic Lantern doesn't run on it, so it isn't installed"); null } else cam?.let { kit(it) }
        }, wish, seen, t)
        checkup = up
        val v = up.volume
        now = v
        face = face(c, v)
        val was = Opening(Overlay(c)).volume // as it is on the card now
        val runs = up.changes
        val heap = v?.heap ?: 0
        val locked = state.value.disk?.locked ?: c.locked
        val base = CardInfo(c.sectors, "", 0, 0, 0, up.photos, up.files, null, locked, up.findings.toList(), false, false, false, up.opening.adopted, up.opening.empty)
        val info = if (v == null) base else base.copy(kind = v.kind, start = v.start, clusterBytes = v.clusterBytes, free = v.freeClusters().toLong() * v.clusterBytes, model = up.camera,
            starts = was != null && Flags.read(was) == Flags.State.START,
            lantern = was?.let { it.find("autoexec.bin") != null || it.find("ML") != null || it.find("FILMBACK") != null } ?: false,
            filmback = was?.find("FILMBACK") != null, report = v.find("FILMBACK/REPORT.TXT") != null, firmware = firmware,
            incomplete = up.incomplete, strange = up.strange, needsSearch = up.needsSearch, unseen = up.unseen, spare = up.spare, leftovers = up.leftovers,
            lost = seen.hits.count { !it.deleted } + seen.folders.count { !seen.deleted.get(it) }, older = up.older, lostBytes = seen.bytes, lostFolders = seen.folders.size,
            plan = Plan(runs.sumOf { it.count }, runs.size, runs.filter { it.lba < heap }.sumOf { it.count }))
        if (runs.isNotEmpty()) {
            for (r in runs.take(24)) t.say("PLAN", "Write ${r.count} sector${if (r.count == 1) "" else "s"}", "lba ${r.lba}, ${if (r.lba < heap) "file system" else "files and folders"}")
            if (runs.size > 24) t.say("PLAN", "and ${runs.size - 24} more places")
        }
        t.say("OK", "${info.photos} photos, ${info.issues.size} problems, ${info.plan.sectors} sectors to write. Nothing has been written", "camera ${cam?.title ?: "unknown"}")
        state.update { it.copy(card = info, camera = cam, unfinished = false, photos = null, modules = null, undo = undoable()?.label?.substringAfter('|'), battery = battery()) }
    }

    private fun firmware(v: Volume): String? = v.find("CAM_INFO.XML")?.let { n ->
        val t = v.bytes(n, 0, 200_000).let { it.text(0, it.size) }
        when { "7.3.9" in t -> "1.8.0, build 7.3.9"; "7.4.0" in t -> "1.8.0, build 7.4.0"; else -> Regex("<FirmwareVer[^>]*>([^<]{1,40})<").find(t)?.groupValues?.get(1) ?: "unknown" }
    }

    override fun camera(c: Camera?) { state.update { it.copy(asked = c, camera = c ?: it.camera) }; replan() }
    override fun load(l: Load) { state.update { it.copy(load = l) }; prefs.edit().putString("load", l.name).apply(); replan() }

    // ---- changing

    private fun heads() = journals.listFiles { f -> f.name.endsWith(".mlm") }.orEmpty().sortedByDescending { it.name }.mapNotNull { Journal.head(it) }
    /** Tells cards apart, without writing down their serial number. */
    private fun id(c: Blocks, v: Volume?): String = "%08x".format(("${c.sectors}/${v?.serial}").hashCode())
    private fun undoable(): Journal.Head? { val c = card ?: return null; val i = id(c, checkup?.volume); return heads().firstOrNull { it.label.startsWith("$i|") }?.takeIf { it.state == Journal.State.DONE } }

    private fun face(c: Blocks, v: Volume?) = try { c.read(0).contentHashCode() * 31 + (if (v == null) 0 else c.read(v.start).contentHashCode()) } catch (_: CardError) { 1 }

    private fun commit(up: Overlay, v: Volume?, title: String) {
        val c = card ?: throw CardGone()
        if (c.locked) throw CardError("The card is locked. Move the little switch on its side, and put it in again")
        val changes = up.changes()
        if (changes.isEmpty()) return
        c.drop()
        if (face(c, v) != face) throw CardError("This isn't the card that was looked at. Look again")
        val f = File(journals, "%015d.mlm".format(System.currentTimeMillis()))
        val need = changes.sumOf { it.data.size.toLong() } * 2 + 5_000_000
        Journal.tidy(journals)
        if (journals.usableSpace < need) Journal.tidy(journals, 0)
        if (journals.usableSpace < need) throw IOException("The phone needs ${need / 1_000_000} MB of free space for a safety copy first")
        trace.step("Saving the old content of these places on the phone", "${changes.sumOf { it.count }} sectors")
        val j = Journal.plan(c, changes, v?.heap ?: 0, "${id(c, v)}|$title", f)
        trace.step("Writing to the card, and reading it back", "${changes.size} places, ${changes.sumOf { it.count }} sectors")
        writes { j.write(c, { c.drop() }, ::progress) }
        trace.say("OK", "Everything that was written was read back, and it is the same")
        // what was cut off on this card before is settled by now
        for (h in heads()) if (h.file != f && h.state == Journal.State.WRITING && h.label.substringBefore('|') == id(c, v)) Journal.close(h.file)
        Journal.tidy(journals)
    }

    override fun fix() {
        val before = state.value.card ?: return
        if (before.plan.sectors == 0 || !before.fixable) return
        val label = if (before.fresh) "setting up the card" else "repairing the card"
        job(if (before.fresh) "Setting up the card" else "Repairing the card", writing = true) {
            val up = checkup ?: throw CardGone()
            if (up.wish != state.value.wish) throw CardError("The plan has changed. Look at it again")
            commit(up.overlay, up.volume, label)
            state.update { it.copy(wish = Wish(phone = false), busy = it.busy?.copy(title = "Checking the result", writing = false)) }
            trace.say("JOB", "Checking the card once more")
            examine()
            val now = state.value.card
            if (now?.good == true) state.update { it.copy(done = if (before.fresh) "Card set up and verified" else "Card repaired and verified") }
        }
    }

    override fun finish(rest: Boolean) = job(if (rest) "Finishing the interrupted write" else "Rolling the interrupted write back", writing = true) {
        val c = card ?: throw CardGone()
        for (h in heads().filter { it.state == Journal.State.WRITING && it.sectors == c.sectors }) {
            val j = Journal.read(h.file) ?: continue
            if (j.match(c).let { it == Journal.Match.OTHER || it == Journal.Match.TOUCHED }) continue
            trace.step(if (rest) "Writing the rest" else "Putting the old content back", "${j.bytes / 512} sectors")
            writes { if (rest) j.write(c, { c.drop() }, ::progress) else j.undo(c, { c.drop() }, ::progress) }
        }
        state.update { it.copy(unfinished = false, busy = it.busy?.copy(title = "Checking the result", writing = false)) }
        examine()
        if (state.value.card?.good == true) state.update { it.copy(done = "Card repaired and verified") }
    }

    override fun undo() = job("Undoing the last change", writing = true) {
        val c = card ?: throw CardGone()
        val j = undoable()?.let { Journal.read(it.file) } ?: return@job
        trace.step("Making sure that the camera hasn't written since")
        if (j.match(c) != Journal.Match.ALL_NEW) throw CardError("The camera has written to the card since then, so the last change can't be undone any more")
        trace.step("Putting the old content back", "${j.bytes / 512} sectors")
        writes { j.undo(c, { c.drop() }, ::progress) }
        state.update { it.copy(wish = Wish(phone = false)) }
        examine()
        state.update { it.copy(message = "The card is as it was before") }
    }

    /** A change to a card that is in order. */
    private fun change(title: String, label: String, after: () -> Unit = {}, what: (Volume) -> Unit) {
        val s = state.value.card ?: return
        if (!s.sound) { state.update { it.copy(message = "Repair the card first") }; return }
        if (s.locked) { state.update { it.copy(message = "The card is locked. Move the little switch on its side") }; return }
        job(title, writing = true) {
            val c = card ?: throw CardGone()
            trace.step("Preparing the change in memory")
            c.drop(); watched?.forgive()
            // the same way as a repair: nothing goes where a photo lies or a deleted one may lie, and all of it is proven
            val up = Checkup(c, null as Kit?, Wish(restore = false, phone = false, install = false, flags = false), seen, trace, what)
            if (!up.changed || up.issues.any { it.fixed }) throw CardError("Something is wrong with the card. Check it first")
            commit(up.overlay, up.volume, label)
            seen.same.clear()
            face = face(c, up.volume)
            now = Opening(Overlay(c)).volume
            after()
        }
    }

    override fun starts(on: Boolean) = change(if (on) "Setting the boot flag" else "Clearing the boot flag", if (on) "setting the boot flag" else "clearing the boot flag", { examine() }) {
        Flags.write(it, if (on) Flags.State.START else Flags.State.NONE)
    }

    override fun newCamera(what: String) {
        val c = state.value.card
        if (c == null) { state.update { it.copy(message = "Check the card first") }; return }
        if (c.kind != "FAT32") { state.update { it.copy(message = "This needs a card of 32 GB or less, formatted in the camera") }; return }
        if (c.lantern) { state.update { it.copy(message = "Magic Lantern is on this card. Use another one, or format this one in the camera first") }; return }
        change("Preparing the card", "preparing a card for a new camera", { examine(); state.update { it.copy(message = "Now in the camera: switch it on, press PLAY, press SET once, wait a few seconds, switch it off") } }) { v ->
            val line = when (what) { "on" -> "EnableBootDisk()"; "off" -> "DisableBootDisk()"; else -> "CamInfo_Debug(1)" }
            v.write("script.req", "for DC_scriptdisk".toByteArray())
            v.write("extend.m", "private sub Initialize()\n    $line\nend sub\n".toByteArray())
            v.find("CAM_INFO.XML")?.let { v.drop(it) }
            Flags.write(v, Flags.State.SCRIPT)
        }
    }

    override fun eject() {
        if (state.value.practice) { practice(false); return }
        job("Releasing the card") {
            card?.flush(); checkup = null; now = null
            state.update { it.copy(card = null, photos = null, modules = null, rescued = null, undo = null, released = true) }
        }
    }

    override fun practice(on: Boolean) {
        if (on) {
            nothing(ReaderState.CARD)
            state.update { it.copy(practice = true, readerName = "Practice", message = null) }
            job("Making a practice card", quiet = true) {
                pipe?.let { ports.close(it) }; pipe = null; reader = null; port = null
                insert(Practice.card(kits.getOrPut("eosr") { Kit.read("eosr", "Filmback", "EOS R", context.assets.open("eosr.zip")) }, true), false)
            }
        } else {
            nothing(ReaderState.NONE)
            state.update { UiState(possible = it.possible, load = it.load, ownName = it.ownName, detailed = it.detailed) }
            ports.find()?.let { plugged(it, true) }
        }
    }

    // ---- photos

    private val copied = File(context.filesDir, "copied.txt")
    private fun key(p: PhotoItem) = "${p.name}:${p.size}:${p.time}"

    override fun openPhotos() {
        if (state.value.photos != null || state.value.busy != null) return
        job("Listing the photos") {
            val c = card ?: throw CardGone()
            trace.step("Reading the folders")
            // photos can be copied from a card that nobody has checked: it is only read
            val v = now ?: Opening(Overlay(c), trace).volume?.also { it.soft = true; now = it } ?: throw CardError("There is no file system on this card that the app knows. Search it for photos instead")
            val had = if (copied.exists()) copied.readLines().toHashSet() else HashSet()
            val out = ArrayList<PhotoItem>()
            fun walk(d: Node, deep: Int) {
                for (n in v.list(d).nodes) if (n.dir) { if (deep < 8 && !n.path.equals("ML", true)) walk(n, deep + 1) }
                else if (Photos.isPhoto(n.name) && n.size > 0) out += PhotoItem(n.path, n.size, Volume.fromDos(n.time)).let { it.copy(copied = key(it) in had) }
            }
            walk(v.root, 0)
            trace.say("OK", "${out.size} photos")
            state.update { it.copy(photos = out.sortedByDescending { p -> p.time }) }
        }
    }

    private fun source(path: String): Pair<Photos.Source, Long>? {
        if (path.startsWith("@")) {
            val p = state.value.rescued?.firstOrNull { it.path == path } ?: return null
            return Rescue(card ?: return null).source(path.drop(1).substringBefore('/').toLong()) to p.size
        }
        val v = now ?: return null
        val n = v.find(path) ?: return null
        return v.source(n) to n.size
    }

    override suspend fun thumb(path: String): Bitmap? = withContext(work) {
        if (state.value.busy != null) return@withContext null
        try {
            val (s, size) = source(path) ?: return@withContext null
            Photos.about(s, size)?.thumb?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                ?: if (path.endsWith("jpg", true) && size < 3_000_000) s.get(0, size.toInt()).let { BitmapFactory.decodeByteArray(it, 0, it.size, BitmapFactory.Options().apply { inSampleSize = 4 }) } else null
        } catch (_: IOException) { null }
    }

    override fun copy(paths: Collection<String>) {
        val s = state.value
        val all = (s.photos.orEmpty() + s.rescued.orEmpty()).filter { it.path in paths }
        if (all.isEmpty()) return
        job("Copying to the phone") {
            val total = all.sumOf { it.size }; var done = 0L; var worn = 0; var n = 0; var down = 0; var failed = 0; var ended = false
            val v = now
            trace.step("Copying ${all.size} photos, ${Trace.size(total)}")
            for ((i, p) in all.withIndex()) {
                if (trace.stopping) { ended = true; break }
                state.update { it.copy(busy = it.busy?.copy(step = "${i + 1} of ${all.size}: ${p.name}")) }
                watched?.forgive()
                v?.soft = true; v?.bad?.clear()
                val before = done
                try {
                    val (src, size) = source(p.path) ?: continue
                    val shown = Gallery.save(context, p.name, p.time) { out ->
                        var a = 0L
                        while (a < size) {
                            val b = src.get(a, minOf(1 shl 20, (size - a).toInt()))
                            if (b.isEmpty()) break
                            out.write(b); a += b.size; done += b.size
                            trace.beat(done, total, { "$it, ${i + 1} of ${all.size}" }, "COPY")
                            bar(done.toFloat() / total)
                        }
                    }
                    if (!shown) down++
                    if (v != null && v.bad.isNotEmpty()) { worn++; trace.say("WARN", "Parts of ${p.name} can't be read", "${v.bad.size} sectors") }
                    n++
                    copied.appendText(key(p) + "\n")
                    state.update { st -> st.copy(photos = st.photos?.map { if (it.path == p.path) it.copy(copied = true) else it }, rescued = st.rescued?.map { if (it.path == p.path) it.copy(copied = true) else it }) }
                } catch (_: Stopped) { ended = true; break }
                catch (e: Failing) { failed++; done = before + p.size; trace.say("FAIL", "${p.name} can't be read and was left out", e.message ?: "") }
                finally { v?.soft = checkup == null }
            }
            val place = "“${Gallery.ALBUM}”"
            val where = when (down) { 0 -> "In the gallery, album $place"; n -> "In the downloads, folder $place"; else -> "In the gallery, album $place, and $down raws in the downloads, folder $place" }
            state.update { it.copy(message = (if (n == 1) "1 photo is on the phone. " else "$n photos are on the phone. ") + where + (if (worn > 0) ". Parts of $worn of them can't be read on the card" else "") + (if (failed > 0) ". $failed could not be read at all" else "") + if (ended) ". Stopped before the rest" else "") }
        }
    }
    private var shown = 0L
    private fun bar(p: Float) {
        val t = SystemClock.elapsedRealtime()
        if (t - shown < 60 && p < 1f) return
        shown = t
        state.update { it.copy(busy = it.busy?.copy(progress = p.coerceIn(0f, 1f))) }
    }
    override fun stop() {
        val b = state.value.busy ?: return
        if (b.writing || b.stopping) return
        trace.stop(); trace.say("STOP", "Stop was pressed. Waiting for the reader's last answer")
        state.update { it.copy(busy = it.busy?.copy(stopping = true)) }
    }

    override fun rescue() = job("Searching the whole card") {
        val c = card ?: throw CardGone()
        val r = Rescue(c)
        watched?.lenient = true
        trace.step("Searching every place for photos", "${c.sectors} sectors")
        val out = ArrayList<PhotoItem>()
        state.update { it.copy(rescued = emptyList()) }
        r.search(found = { h ->
            out += PhotoItem("@${h.at}/FOUND_%04d.${h.ending}".format(out.size + 1), h.size, 0)
            trace.say("FOUND", "A photo, ${h.ending}, ${Trace.size(h.size)}", "lba ${h.at}")
            state.update { it.copy(rescued = out.toList(), busy = it.busy?.copy(step = if (out.size == 1) "1 photo found" else "${out.size} photos found")) }
        }, progress = { p -> bar(p); if (!trace.stopping) trace.beat((p * c.sectors).toLong(), c.sectors, { "$it, ${out.size} found" }) }, stop = { trace.stopping })
        trace.say("OK", "${out.size} photos found")
    }

    // ---- modules

    private fun readModules() {
        val c = card ?: throw CardGone()
        val v = Opening(Overlay(c)).volume ?: return
        state.update { it.copy(modules = Modules(v).list().map { m -> ModuleItem(m.name, m.on, m.size, m.fits, m.missing) }) }
    }
    override fun openModules() { if (state.value.modules == null) job("Reading the modules", quiet = true) { readModules() } }
    override fun switchModule(name: String, on: Boolean) = change(if (on) "Switching $name on" else "Switching $name off", "switching $name ${if (on) "on" else "off"}", ::readModules) { Modules(it).switch(name, on) }
    override fun removeModule(name: String) = change("Removing $name", "removing $name", ::readModules) { Modules(it).remove(name) }
    override fun addModule() { screen?.pickModule() }

    fun moduleChosen(uri: Uri, fileName: String) {
        val data = try { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } } catch (_: IOException) { null } ?: return
        val name = fileName.substringAfterLast('/').removeSuffix(".mo").removeSuffix(".MO").lowercase().filter { it.isLetterOrDigit() || it == '_' }
        if (name.isEmpty() || name.length > 8) { state.update { it.copy(message = "A module's name has 8 letters at the most") }; return }
        var missing: List<String>? = emptyList()
        change("Adding $name", "adding $name", { readModules(); if (missing!!.isNotEmpty()) state.update { it.copy(message = "$name is on the card, but it asks for things that this Magic Lantern doesn't have. It is made for another version") } }) {
            missing = Modules(it).check(data)
            if (missing == null) throw CardError("$fileName isn't a Magic Lantern module")
            Modules(it).add(name, data)
        }
    }

    override fun ownZip() { screen?.pickZip() }
    fun zipChosen(uri: Uri, fileName: String) = scope.launch {
        val said = withContext(Dispatchers.IO) {
            try {
                context.contentResolver.openInputStream(uri)!!.use { i -> ownFile.outputStream().use { i.copyTo(it) } }
                val k = Kit.read("own", fileName, "", ownFile.inputStream())
                log("zip", "${k.files.size} files"); null
            } catch (e: IOException) { ownFile.delete(); "That file can't be read" } catch (e: IllegalArgumentException) { ownFile.delete(); e.message }
        }
        if (said != null) state.update { it.copy(message = said) } else { prefs.edit().putString("own", fileName).apply(); state.update { it.copy(ownName = fileName) }; load(Load.OWN) }
    }

    // ---- help

    override fun detailed(on: Boolean) { record.detailed = on; state.update { it.copy(detailed = on) } }

    private fun share(f: File, title: String) {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", f)
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(null, uri)
        screen?.open(Intent.createChooser(send, title))
    }

    /** Never waits for the card's thread: the report matters most when that one hangs. */
    override fun shareReport() {
        val s = state.value; val last = trace.recent()
        scope.launch {
            val first = if (s.busy != null || card == null) emptyMap() else withTimeoutOrNull(3000) {
                withContext(work) { listOf(0L, s.card?.start ?: 0L, (s.card?.start ?: 0L) + 11).associateWith { l -> try { card?.read(l, 1) } catch (_: IOException) { null } } }
            } ?: emptyMap()
            val f = withContext(Dispatchers.IO) { record.report(s, last) { lba, _ -> first[lba] } }
            share(f, "Report")
        }
    }

    override fun shareLog() {
        val text = log().joinToString("\n") { "${Trace.stamp(it.ms)} ${it.tag.padEnd(5)} ${it.text}${if (it.tech.isEmpty()) "" else " | ${it.tech}"}" }
        screen?.open(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text.takeLast(200_000)), "Log"))
    }

    override fun shareFilmback() {
        scope.launch {
            val f = withContext(work) {
                try { now?.let { v -> v.find("FILMBACK/REPORT.TXT")?.let { n -> File(File(context.cacheDir, "shared").apply { mkdirs() }, "filmback-report.txt").apply { writeBytes(v.bytes(n)) } } } } catch (_: IOException) { null }
            }
            if (f == null) state.update { it.copy(message = "Filmback has not written a report on this card yet. In the camera: Settings, Help and report") } else share(f, "Filmback's report")
        }
    }

    override fun seen() = state.update { it.copy(message = null, done = null) }
    override fun link(url: String) { screen?.open(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
}
