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
class Bench(private val context: Context, private val record: Record, private val ports: Ports = Readers(context), private val github: Fetch = Fetch(), private val gallery: Phone = GalleryPhone(context)) : Actions {
    private val state = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = state

    private val work = Executors.newSingleThreadExecutor { Thread(it, "card") }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val prefs = context.getSharedPreferences("app", Context.MODE_PRIVATE)
    private val journals = File(context.filesDir, "journals").apply { mkdirs() }
    private val parcel = File(context.cacheDir, "arrived.bin")
    private val library = Library(File(context.filesDir, "library"), PRACTICE, { context.assets.open("lab/films/shipped.txt").use { it.readBytes() }.decodeToString() }) { Practice.build().inputStream() }
    private val sets = File(context.filesDir, "settings").apply { mkdirs() }
    private val old = Kept(File(context.filesDir, "modules"))
    private val logsets = File(context.filesDir, "logsets").apply { mkdirs() }
    private val films = FilmStore(File(context.filesDir, "films"))
    private val cans = File(context.filesDir, "cans").apply { mkdirs() }
    /** Magic Lantern's installer for the first 5D, taken out of a zip that somebody has got. */
    private val installer = File(context.filesDir, "installer5d.fir")
    /** What the film creator talks to. */
    val lab = Lab(context, this)
    /** The library as it was when the plan was made. */
    @Volatile private var planned = 0
    /** What a camera needs once, and has had. */
    private val ran = prefs.getStringSet("ran", null).orEmpty().toMutableSet()

    private var pipe: Pipe? = null
    private var port: Port? = null
    private var reader: Reader? = null
    private var card: Cache? = null
    private var disk: Reader.Card? = null
    /** The beginning of the card that was looked at. Nothing is written if it is another one now. */
    private var face = 0
    private var watched: Watched? = null
    /** The practice card, and nothing if a real one is in. */
    private var pretend: MemoryBlocks? = null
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
    interface Screen { fun pickFile(many: Boolean); fun makeFile(name: String); fun open(i: Intent); fun askForNotes() }

    init {
        state.update { it.copy(guide = Guide.read(prefs.getString("guide", null)), installer = installer.exists(), twice = prefs.getBoolean("twice", true), speed = prefs.getLong("speed", 30_000_000), possible = ports.possible, detailed = record.detailed, ran = ran.toSet(), mine = Cameras.byId(prefs.getString("camera", null)), news = updated() && prefs.getString("news", null) != NEWS) }
        if (!state.value.news) prefs.edit().putString("news", NEWS).apply()
        scope.launch(Dispatchers.IO) { moveIn(); shelf(); gallery.clean(); state.update { it.copy(backups = backups(), kept = old.list(), sets = sets()) } }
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
                    state.update { it.copy(reader = ReaderState.EMPTY, readerName = name, trouble = null, mounted = "mounted" in open) }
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
        card = null; disk = null; watched = null; pretend = null; checkup = null; now = null; view = null; seen = Searched()
        state.update { it.copy(reader = to, disk = null, card = null, busy = null, photos = null, modules = null, rescued = null, trouble = null, done = null, unfinished = false, undo = null, check = null, written = false, ownFilms = emptyMap(), again = null, before = null,
            pick = null, pack = null, camera = null, start = null, resting = emptySet(), justSet = false, wish = Wish(phone = false), unkept = null, torn = false, known = 0, hunt = null, test = null, shelf = it.shelf?.let { x -> Shelf(null, emptyList(), x.own, x.shipped, x.most, x.known) }) }
    }

    /** Has a card been put in, or taken out? */
    private suspend fun watch() {
        val s = state.value
        if (s.practice || s.busy != null || reader == null) return
        var new = false
        withContext(work) {
            val r = reader ?: return@withContext
            try {
                if (card == null) {
                    val full = (0 until r.slots).filter { r.ready(it) }
                    for (slot in full.take(1)) {
                        val c = r.card(slot)
                        log("card", "slot $slot, ${c.sectors} sectors${if (c.locked) ", locked" else ""}")
                        disk = c; insert(c, c.locked); new = !state.value.unfinished
                        if (full.size > 1) state.update { it.copy(message = "There are ${full.size} cards in the reader. The app works on the one in slot ${slot + 1}, ${Trace.size(c.sectors * SECTOR)}") }
                        return@withContext
                    }
                } else if ((0 until r.slots).none { r.ready(it) } || disk?.gone == true) out()
            } catch (e: CardGone) { if (!there) gone() else out() }
            catch (e: ReaderStuck) { log("reader", "$e"); if (there) gone(ReaderState.STUCK) else gone() }
            catch (e: IOException) { log("card", "$e"); state.update { it.copy(trouble = e.message) } }
        }
        // it only reads, so nobody has to be asked
        if (new) look()
    }

    /** A card is there. First: was a job of the app's own cut off on it? */
    private fun insert(c: Blocks, locked: Boolean) {
        val w = Watched(c, trace); val k = Cache(w)
        watched = w; card = k; pretend = c as? MemoryBlocks; seen = Searched(); checkup = null; now = null; view = null
        synchronized(lines) { lines.clear() }
        val cut = heads().filter { it.state == Journal.State.WRITING && it.sectors == c.sectors }.mapNotNull { Journal.read(it.file)?.match(k) }
        val open = cut.any { it != Journal.Match.OTHER && it != Journal.Match.TOUCHED }
        // finishing it now could undo what the camera has written since
        val touched = !open && Journal.Match.TOUCHED in cut
        k.drop()
        if (touched) log("journal", "a job was cut off on this card, and something else has written to it since")
        if (open) log("journal", "a job was cut off on this card")
        state.update { it.copy(reader = ReaderState.CARD, disk = Disk(c.sectors, locked), card = null, check = null, written = false, trouble = null, torn = false, unfinished = open, logged = 0, battery = battery(),
            message = if (touched) "The last job on this card was cut off, and a phone, a computer or the camera has written to it since" else it.message) }
    }

    private fun out() { log("card", "taken out"); nothing(ReaderState.EMPTY) }

    private fun battery() = try { context.getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 1..100 } ?: 100 } catch (_: RuntimeException) { 100 }

    // ---- work

    /** Runs [what] on the card's thread, with a log of what is going on. [quiet]: only a moment, and the page shows it itself. */
    private fun job(title: String, writing: Boolean = false, quiet: Boolean = false, /** Somebody has only put a card in. */ self: Boolean = false, what: suspend () -> Unit) {
        if (state.value.busy != null) return
        if (!quiet) synchronized(lines) { lines.clear() }
        view = null
        wrote = false
        val t = Trace(out = ::line)
        t.each = if (record.detailed) { m -> record.add("cmd", m) } else null
        trace = t; watched?.trace = t; watched?.lenient = false
        state.update { it.copy(busy = Busy(title, writing = writing, quiet = quiet), trouble = null, done = if (quiet) it.done else null, message = if (self) it.message else null, logged = if (quiet) it.logged else 0) }
        val real = !state.value.practice && !self
        if (real && !quiet) screen?.askForNotes()
        if (real) WorkService.start(context, title)
        record.job(title)
        t.say("JOB", title, "app ${BuildConfig.VERSION_NAME}, reader ${state.value.readerName.ifEmpty { "unknown" }}")
        val look = guard(t, title, real)
        fun fail(text: String) = state.update { it.copy(trouble = text) }
        fun lost(e: Exception, to: ReaderState?) {
            t.say("FAIL", e.message ?: "$e", t.recent().lastOrNull() ?: "")
            if (to != null) gone(to) else if (!there) gone() else out()
            // a copy says on its own page how far it came
            state.update { it.copy(torn = wrote, message = if (wrote) null else if (it.haul?.lost == true || self) it.message else "The connection to the card was lost. Nothing on it was changed") }
        }
        scope.launch {
            try { withContext(work) { what() }; t.say("DONE", "$title: finished", "${t.commands} commands to the reader") }
            catch (_: Stopped) { t.say("STOP", "Stopped. Nothing on the card was changed"); state.update { it.copy(message = "Stopped. Nothing on the card was changed") } }
            catch (e: CardGone) { lost(e, null) }
            catch (e: ReaderStuck) { log("reader", t.recent().takeLast(40).joinToString("\n")); lost(e, if (there) ReaderState.STUCK else null) }
            catch (e: IOException) { t.say("FAIL", e.message ?: "$e"); log("failed", e.stackTraceToString().take(1500)); fail(e.message ?: "The card can't be read") }
            catch (e: RuntimeException) { t.say("FAIL", "$e"); log("failed", e.stackTraceToString().take(3000)); fail("The app made a mistake. " + (if (wrote) "It was writing at that moment: take the card out and put it in again" else "Nothing on the card was changed") + ". Please send a report") }
            catch (_: OutOfMemoryError) { t.say("FAIL", "Out of memory"); fail("The phone has too little free memory for this. " + if (wrote) "Take the card out and put it in again" else "Nothing on the card was changed") }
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

    /** What the card is compared with: what somebody has picked, or what the app has put there. A repair never brings anything new. */
    private fun packFor(had: Manifest?, v: Volume): Pack? {
        val s = state.value
        if (s.pick == NONE) return null
        return library.find(s.pick ?: had?.id) ?: if (state.value.practice && Start.present(v)) library.find("practice") else null
    }

    private fun cameraFor(model: String?, v: Volume, had: Manifest?, pick: String? = state.value.pick): CameraModel? = if (state.value.practice) Cameras.PRACTICE else pick?.let { library.find(it) }?.let { Cameras.byId(it.camera) }
        ?: had?.let { Cameras.byId(it.camera) }
        ?: v.find("ML/modules")?.takeIf { it.dir }?.let { d -> v.list(d).nodes.filter { it.name.endsWith(".sym", true) }.mapNotNull { Cameras.byName(it.name)?.first }.distinct().singleOrNull() }
        ?: Cameras.byExif(model)
        ?: if (v.find("FILMBACK/FILMBACK.BIN") != null) Cameras.byId("5D") else null
        // the person says it: a wrong guess would put the wrong program on the card. Photos of a camera that the app doesn't know speak against theirs, unless theirs isn't on the list
        ?: state.value.mine?.takeIf { model == null || it === Cameras.OTHER }

    override fun look() { if (state.value.disk != null) job("Looking at the card", quiet = true, self = true) { glance() } }

    override fun recount() {
        if (state.value.busy != null || state.value.photos == null) return
        scope.launch {
            val have = withContext(Dispatchers.IO) { try { copies.there(phone.now()) } catch (e: RuntimeException) { log("gallery", "$e"); null } } ?: return@launch
            // a job may have begun since, and knows better
            state.update { s -> if (s.busy != null) s else s.copy(photos = s.photos?.map { val k = have[it.key]; it.copy(copied = k != null, sure = k?.twice == true) }) }
        }
    }

    /** What there is, and nothing else: no verdict, and no plan. */
    private fun glance() {
        val c = card ?: throw CardGone()
        c.drop(); watched?.forgive(); view = null; checkup = null
        val g = Glance(c, trace); val v = g.volume; now = v?.also { it.soft = true }; face = face(c, v)
        val s = state.value; val hurt = s.photos.orEmpty().filter { it.hurt != null }.associate { it.path to it.hurt }
        val have = copies.there(phone.now())
        val photos = g.photos.map { p -> PhotoItem(p.path, p.size, p.time).let { i -> val k = have[i.key]; i.copy(copied = k != null, sure = k?.twice == true, hurt = if (k == null) hurt[p.path] else null) } }
        val cam = if (v == null) null else cameraFor(g.newest?.model, v, g.installed)
        val locked = s.disk?.locked ?: c.locked
        val info = if (v == null) CardInfo(c.sectors, "", 0, 0, 0, 0, 0, null, locked, g.opening.findings.toList(), false, false, false, g.opening.adopted, g.opening.empty)
            else CardInfo(c.sectors, v.kind, v.start, v.clusterBytes, v.freeClusters().toLong() * v.clusterBytes, photos.size, photos.size, g.newest?.model, locked, emptyList(), g.starts, g.lantern, g.filmback, report = g.report,
                release = release(v), firmware = g.firmware ?: g.newest?.firmware, installed = on(v), strangers = g.strangers, says = g.says, loose = g.loose, script = g.script, installer = v.find(OnCard.INSTALLER) != null, hidden = g.hidden)
        val who = cam?.id ?: s.mine?.id
        // a card that was just formatted doesn't say whose it is
        val kept = who ?: prefs.getString("setup of", null)
        trace.say("OK", "Only looked at it. Nothing was written", "${photos.size} photos, ${if (info.lantern) "Magic Lantern: ${info.installed?.name ?: "not whole"}" else "no Magic Lantern"}, camera ${cam?.name ?: "unknown"}")
        val back = backs().firstOrNull { it[0] == id(c, v) }
        val rest = s.haul?.takeIf { it.lost }?.rest
        val found = s.rescued ?: found?.takeIf { it.first == sign(c, v, photos.size) }?.second
        state.update { it.copy(card = info, check = null, pick = null, unkept = null, rescued = found, camera = cam, pack = g.installed?.let { m -> library.find(m.id) }, photos = if (v == null) null else photos, room = room(), modules = null, start = null, shelf = null, ownFilms = emptyMap(), wish = Wish(phone = false),
            again = if (v == null || info.lantern) null else waiting(kept).firstOrNull() ?: library.find(prefs.getString("setup $kept", null)) ?: library.find(prefs.getString("pack $kept", null)),
            others = if (v == null || info.lantern) emptyList() else waiting(kept).drop(1),
            before = back?.takeIf { b -> info.lantern && b[2] == g.installed?.id }?.let { b -> library.find(b[1]) },
            // the receipt belongs to the card that it was for
            haul = it.haul?.takeIf { h -> !h.lost || rest!!.any { k -> photos.any { p -> p.key == k } || found.orEmpty().any { p -> p.key == k } } },
            hunt = v?.let { _ -> prefs.getString("hunt ${id(c, v)}", null) }?.let(Hunt::read)?.takeIf { _ -> info.lantern }, undo = undoable()?.label?.substringAfter('|'), undone = undoable()?.time ?: 0, battery = battery()) }
    }

    override fun check() {
        if (state.value.busy != null) return
        seen = Searched()
        state.update { it.copy(wish = Wish(phone = false), check = null, pick = null, unkept = null, start = null, justSet = false) }
        job("Checking the card") { examine() }
    }
    override fun unplan() {
        if (state.value.busy != null) return
        val plan = state.value.planning
        checkup = null; state.update { it.copy(check = null, pick = null, unkept = null, wish = Wish(phone = false), ownFilms = emptyMap(), trouble = null) }
        // a repair has shown the photos as they would be after it
        if (!plan) look()
    }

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
    override fun wish(w: Wish) { state.update { it.copy(wish = w) }; replan() }
    private fun replan() {
        if (state.value.busy != null || (state.value.check == null && !state.value.planning)) return
        state.update { it.copy(done = null, justSet = false, changed = emptyList()) }
        job("Preparing the plan", quiet = true) { do examine() while (checkup?.wish?.copy(replace = false) != state.value.wish) }
    }

    private fun examine() {
        val c = card ?: throw CardGone()
        c.drop(); watched?.forgive(); planned = library.changes
        val t = trace; val wish = state.value.wish
        var cam: CameraModel? = null; var firmware: String? = null; var pack: Pack? = null; var refused: String? = null; var whose: String? = null
        val pick = state.value.pick
        fun look(wish: Wish) = Checkup(c, { model, v ->
            val had = OnCard.installed(v)
            cam = cameraFor(model, v, had); firmware = Glance.firmware(v); pack = packFor(had, v)
            whose = model?.takeIf { m -> pick != null && pack != null && Cameras.byExif(m)?.id.let { if (pack!!.camera == Cameras.OTHER.id) it != null else it != pack!!.camera } }
            // this Magic Lantern would only hang a camera with the newer build
            refused = if (pack?.camera == "R" && firmware?.contains("7.4.0") == true) "The camera has firmware build 7.4.0. Magic Lantern only runs on build 7.3.9" else null
            if (refused != null) { t.say("WARN", refused!!, "nothing is installed"); null } else pack?.let { p -> t.say("INFO", "Compared with ${p.name}", "for the ${Cameras.byId(p.camera)?.name}"); library.kit(p.id) }
        }, wish, seen, t, if (state.value.planning && needsInstaller(pick)) { v -> v.write(OnCard.INSTALLER, installer.readBytes()) } else null)
        val up = look(if (pick != null && pick != NONE) wish.copy(replace = true) else wish)
        checkup = up
        val v = up.volume
        val plan = state.value.planning
        // photos that a repair would put back can be copied before it
        if (!plan) now = v
        face = face(c, v)
        val was = Opening(Overlay(c)).volume // as it is on the card now
        val runs = up.changes
        val heap = v?.heap ?: 0
        val locked = state.value.disk?.locked ?: c.locked
        val base = CardInfo(c.sectors, "", 0, 0, 0, up.photos, up.files, null, locked, up.findings.toList(), false, false, false, up.opening.adopted, up.opening.empty)
        val hits = seen.hits.filter { !it.deleted && !up.placed.get(it.clusters[0]) }; val folders = seen.folders.filter { !seen.deleted.get(it) && !up.placed.get(it) }
        val info = if (v == null) base else base.copy(kind = v.kind, start = v.start, clusterBytes = v.clusterBytes, free = v.freeClusters().toLong() * v.clusterBytes, model = up.camera,
            starts = was != null && Flags.read(was) == Flags.State.START,
            lantern = was?.let(Start::present) ?: false,
            // its folder stays when Filmback goes, for the prints in it
            filmback = was?.find("FILMBACK") != null && (was.find("ML/modules") == null || was.find("ML/modules/filmback.mo") != null), report = v.find("FILMBACK/REPORT.TXT") != null, release = was?.let { release(it) }, firmware = firmware ?: up.firmware, installed = was?.let { on(it) }, otherCamera = whose, refused = refused, checked = true, strangers = was?.let { OnCard.strangers(it, OnCard.installed(it), pack?.let { p -> library.kit(p.id) }) }.orEmpty(), loose = state.value.card?.loose.orEmpty(),
            incomplete = up.incomplete, strange = up.strange, needsSearch = up.needsSearch, unseen = up.unseen, spare = up.spare, leftovers = up.leftovers,
            // what an earlier job has put back isn't lost any more
            clash = if (!plan || v == null || was == null || pack == null) emptyList() else { val its = library.kit(pack!!.id).modules; val on = Modules(was).list().filter { it.on }.map { it.name }.toSet(); Modules(v).list().filter { !it.on && it.name in on && it.name !in its }.map { it.name } },
            lost = hits.size + folders.size, older = up.older, lostBytes = hits.sumOf { it.size }, lostFolders = folders.size,
            plan = Plan(runs.sumOf { it.count }, runs.size, runs.filter { it.lba < heap }.sumOf { it.count }))
        if (runs.isNotEmpty()) {
            for (r in runs.take(24)) t.say("PLAN", "Would write ${r.count} sector${if (r.count == 1) "" else "s"}", "lba ${r.lba}, ${if (r.lba < heap) "file system" else "files and folders"}")
            if (runs.size > 24) t.say("PLAN", "and ${runs.size - 24} more places")
        }
        t.say("OK", "${info.photos} photos, ${info.issues.size} problems, ${info.plan.sectors} sectors to write. Nothing has been written", "camera ${cam?.name ?: "unknown"}")
        val own = if (!plan || pack?.filmback != true || was == null) emptyMap() else library.kit(pack!!.id).let { k -> Films.list(was).filter { f -> k.files.keys.none { it.equals("${Films.FOLDER}/${f.file}", true) } && shipped.none { it.file.equals(f.file, true) } }.associate { it.file to it.name } }
        state.update { it.copy(check = info, camera = if (plan) cam ?: it.camera else it.camera ?: cam, pack = pack, unfinished = false, ownFilms = own,
            photos = if (plan) it.photos else if (v == null || up.incomplete || up.needsSearch) it.photos else photos(v, it.photos), undo = undoable()?.label?.substringAfter('|'), undone = undoable()?.time ?: 0, battery = battery()) }
    }
    private fun needsInstaller(pick: String?) = installer.exists() && library.find(pick)?.camera == "5D" && "5D" !in ran && state.value.guide?.ran != Guide.Ran.YES

    private fun on(v: Volume): OnIt? {
        val start = v.find("autoexec.bin")?.takeIf { !it.dir && it.size > 0 } != null
        val had = OnCard.installed(v)
        if (!start && had == null) return null
        val m = Modules(v).list()
        val name = had?.let { library.find(it.id)?.name ?: it.name } ?: if (v.find("ML/modules") == null && v.find("FILMBACK/FILMBACK.BIN") != null) "Filmback" else "Magic Lantern"
        return OnIt(had?.id, name, m.size, m.count { it.on })
    }

    override fun camera(c: CameraModel?) {
        if (state.value.busy?.writing == true) return
        if (c != null) prefs.edit().putString("camera", c.id).apply()
        state.update { it.copy(mine = c ?: it.mine) }
        if (state.value.busy == null && state.value.card != null && state.value.check == null) look()
    }
    override fun pick(id: String?) {
        if (state.value.busy != null) return
        val p = library.find(id); val s = state.value
        if (p == null || s.card == null) { unplan(); return }
        // settings of another Magic Lantern can confuse this one. A setup has its own
        val own = p.own.keys.any { it.startsWith("ML/SETTINGS/", true) && !it.endsWith(".en", true) }
        val same = !s.card.lantern || s.card.installed?.id == p.id || Library.sameLine(s.card.installed?.id?.let { library.find(it) }?.let { library.find(it.base) ?: it }?.name ?: s.card.installed?.name ?: s.card.says, (library.find(p.base) ?: p).name)
        state.update { it.copy(pick = p.id, check = null, unkept = null, wish = Wish(restore = false, phone = false, settings = same && !own), trouble = null) }
        replan()
    }
    override fun goBack() { val p = state.value.before ?: return; pick(p.id) }
    override fun guide(g: Guide?) { prefs.edit().putString("guide", g?.text()).apply(); state.update { it.copy(guide = g) } }
    override fun ran(c: CameraModel, yes: Boolean) { if (yes) ran += c.id else ran -= c.id; prefs.edit().putStringSet("ran", ran.toSet()).apply(); state.update { it.copy(ran = ran.toSet()) } }

    // ---- changing

    private fun heads() = journals.listFiles { f -> f.name.endsWith(".mlm") }.orEmpty().sortedByDescending { it.name }.mapNotNull { Journal.head(it) }
    /** Tells cards apart, without writing down their serial number. */
    private fun id(c: Blocks, v: Volume?): String = "%08x".format(("${c.sectors}/${v?.serial}").hashCode())
    private fun undoable(): Journal.Head? { val c = card ?: return null; val i = id(c, now ?: checkup?.volume); return heads().firstOrNull { it.label.startsWith("$i|") }?.takeIf { it.state == Journal.State.DONE } }

    private fun face(c: Blocks, v: Volume?) = try { c.read(0).contentHashCode() * 31 + (if (v == null) 0 else c.read(v.start).contentHashCode()) } catch (_: CardError) { 1 }

    /** [files]: also what a camera starts from it. */
    private fun commit(up: Overlay, v: Volume?, title: String, files: Boolean = false) {
        val c = card ?: throw CardGone()
        if (c.locked) throw CardError("The card is locked. Move the little switch on its side, and put it in again")
        val changes = up.changes()
        if (changes.isEmpty()) return
        c.drop()
        if (face(c, v) != face) throw CardError("This isn't the card that was looked at. Take it out and put it in again")
        val f = File(journals, "%015d.mlm".format(System.currentTimeMillis()))
        val need = changes.sumOf { it.data.size.toLong() } * 2 + 5_000_000
        Journal.tidy(journals)
        if (journals.usableSpace < need) Journal.tidy(journals, 0)
        if (journals.usableSpace < need) throw IOException("The phone needs ${need / 1_000_000} MB of free space for a safety copy first")
        trace.step("Saving the old content of these places on the phone", "${changes.sumOf { it.count }} sectors")
        val j = Journal.plan(c, changes, v?.heap ?: 0, "${id(c, v)}|$title", f, files = files)
        trace.step("Writing to the card, and reading it back", "${changes.size} places, ${changes.sumOf { it.count }} sectors")
        writes { j.write(c, { c.drop() }, ::progress) }
        trace.say("OK", "Everything that was written was read back, and it is the same")
        state.update { it.copy(written = true) }
        // what was cut off on this card before is settled by now
        for (h in heads()) if (h.file != f && h.state == Journal.State.WRITING && h.label.substringBefore('|') == id(c, v)) Journal.close(h.file)
        Journal.tidy(journals)
    }

    /** Which setup was kept from which card before its build was changed, and what it got then. The newest first: card, kept, new. */
    private fun backs() = prefs.getString("backs", "").orEmpty().lines().map { it.split(' ') }.filter { it.size == 3 }

    override fun fix(anyway: Boolean) {
        val s = state.value; val before = s.check ?: return; val plan = s.planning; val p = s.pack
        if (before.plan.sectors == 0 || !before.fixable) return
        if (plan && (p == null || before.strangers.isNotEmpty() || before.refused != null)) return
        if (p != null && planned != library.changes) { replan(); state.update { it.copy(message = "The builds on this phone have changed. Look at the plan again") }; return }
        val label = if (plan) "putting ${p!!.name} on the card" else "repairing the card"
        val what = if (p != null && p.filmback && p.modules.isEmpty()) "Filmback" else "Magic Lantern"
        job(if (plan) "Installing $what" else "Repairing the card", writing = true) {
            val up = checkup ?: throw CardGone()
            if (up.wish.copy(replace = false) != state.value.wish) throw CardError("The plan has changed. Look at it again")
            var kept: Pack? = null; var why = ""; val whose = id(card ?: throw CardGone(), up.volume)
            if (plan && before.lantern) {
                trace.step("Keeping what is on the card on this phone")
                val v = Opening(Overlay(card ?: throw CardGone())).volume ?: throw CardGone()
                for (f in Films.list(v)) if (shipped.none { it.file.equals(f.file, true) }) films.keep(f.bytes, f.file, shipped.map { it.file })
                try { kept = keepSetup(v) } catch (e: IllegalArgumentException) { log("library", "$e"); why = e.message.orEmpty() } catch (e: IOException) { if (e !is CardError && (card == null || !there && !state.value.practice)) throw e; log("library", "$e"); why = e.message.orEmpty() }
                if (kept == null) { trace.say("WARN", "What is on the card can't be kept on the phone", why); if (!anyway) { state.update { it.copy(unkept = why.ifEmpty { "a part of it can't be read" }) }; return@job } }
            }
            commit(up.overlay, up.volume, label, true)
            if (plan) prefs.edit().apply { putString("pack ${p!!.camera}", p.id); putString("backs", (listOfNotNull(kept?.let { listOf(whose, it.id, p.id) }) + backs().filter { it[0] != whose }).take(CARDS).joinToString("\n") { it.joinToString(" ") }) }.apply()
            // an undo gives it back, see there
            if (plan) { val l = fresh().filter { it[1] == p!!.id }; prefs.edit().putString("used", l.joinToString("\n") { it.joinToString(" ") }).apply(); fresh(fresh() - l.toSet()) }
            verify(if (plan) "$what is on the card" else "The card is repaired", plan)
            if (plan) state.update { it.copy(justSet = it.done != null, unkept = null, changed = listOfNotNull(
                "On it now: ${p!!.name}",
                if (!before.lantern) null else if (kept != null) "What was on it before is kept on the phone, under Builds" else "What was on it before couldn't be kept",
                if (!before.lantern) null else if (s.wish.settings) "Your settings stayed as they were" else "Settings started fresh" + if (kept != null) ". The old ones are kept with it" else "",
                if (before.clash.isEmpty()) null else "Switched off: ${before.clash.joinToString { "$it.mo" }}")) }
        }
    }

    /**
     * Goes through the whole card once more. [done]: what to say if all is right. If not, the plan for a repair stays. After an
     * install only that counts: photos that are in no folder, or a folder that can't be read, are no reason to call it unfinished.
     */
    private fun verify(done: String, plan: Boolean) {
        state.update { it.copy(wish = Wish(restore = !plan, phone = false), pick = null, busy = it.busy?.copy(title = "Checking the result", writing = false)) }
        trace.say("JOB", "Checking the card once more")
        examine()
        val found = state.value.check
        glance()
        val fine = found != null && (found.good || plan && found.readable && found.issues.none { it.fixed || it.weight == Weight.STOPS })
        state.update { it.copy(wish = Wish(phone = false)) }
        if (fine) state.update { it.copy(done = done) } else state.update { it.copy(message = "Written. The card still has something to look at, under Check and repair") }
    }

    private fun day() = java.text.SimpleDateFormat("d MMM yyyy, HH:mm", java.util.Locale.getDefault()).format(java.util.Date())
    /** What is on the card, as a setup in the app, settings included. Of those that the app makes by itself it keeps the last ones only. */
    private fun keepSetup(v: Volume): Pack {
        val had = OnCard.installed(v)
        // the card's own camera, and not the one of what is planned for it
        val cam = cameraFor(state.value.card?.model, v, had, null)?.id ?: throw IllegalArgumentException("the camera isn't known")
        val all = OnCard.settings(v)
        val new = try { library.save(OnCard.read(v, had, had != null), "Setup of ${day()}", cam, had, all) } catch (e: IllegalArgumentException) { library.save(OnCard.read(v, had), "Setup of ${day()}", cam, had, all) }
        val auto = prefs.getStringSet("auto", null).orEmpty() + new.id
        val use = listOfNotNull(prefs.getString("setup $cam", null), prefs.getString("pack $cam", null), had?.id, new.id) + backs().map { it[1] } + fresh().map { it[1] }
        val old = auto.filter { i -> i !in use && library.find(i)?.let { it.camera == cam && it.name.startsWith("Setup of ") } == true }
        for (i in old) library.delete(i)
        prefs.edit().putStringSet("auto", auto - old.toSet()).apply(); state.update { it.copy(packs = library.all()) }
        return new
    }
    /** Setups from cards that are about to be formatted, the newest first: card, setup. Two cards can look the same from here, so a newer one never takes the place of an older one. None is thrown away before it is on a card again, or somebody deletes it. */
    private fun fresh() = prefs.getString("fresh", "").orEmpty().lines().map { it.split(' ') }.filter { it.size == 2 }
    private fun waiting(camera: String?) = fresh().mapNotNull { library.find(it[1]) }.filter { it.camera == camera }
    private fun fresh(l: List<List<String>>) = prefs.edit().putString("fresh", l.joinToString("\n") { it.joinToString(" ") }).apply()
    override fun remember() = job("Saving this setup on the phone", quiet = true) {
        trace.step("Reading Magic Lantern off the card")
        val v = Opening(Overlay(card ?: throw CardGone())).volume ?: throw CardGone()
        for (f in Films.list(v)) if (shipped.none { it.file.equals(f.file, true) }) films.keep(f.bytes, f.file, shipped.map { it.file })
        val p = try { keepSetup(v) } catch (e: IllegalArgumentException) { throw CardError("This Magic Lantern can't be saved: ${e.message}") }
        prefs.edit().putString("setup ${p.camera}", p.id).putString("setup of", p.camera).apply(); val whose = id(card ?: throw CardGone(), v)
        fresh(listOf(listOf(whose, p.id)) + fresh().filter { it[1] != p.id }); state.update { it.copy(again = p) }
    }
    override fun addInstaller() { if (installer.exists()) change("Adding Magic Lantern's installer", "adding the installer", { glance() }) { it.write(OnCard.INSTALLER, installer.readBytes()) } }
    override fun installerDone() = change("Taking the installer off the card", "taking the installer off the card", { glance() }) { OnCard.done(it) }

    override fun finish(rest: Boolean) = job(if (rest) "Finishing the interrupted write" else "Rolling the interrupted write back", writing = true) {
        val c = card ?: throw CardGone(); var plan = false
        for (h in heads().filter { it.state == Journal.State.WRITING && it.sectors == c.sectors }) {
            val j = Journal.read(h.file) ?: continue
            if (j.match(c).let { it == Journal.Match.OTHER || it == Journal.Match.TOUCHED }) continue
            plan = "|putting " in h.label // an install, and not a repair
            trace.step(if (rest) "Writing the rest" else "Putting the old content back", "${j.bytes / 512} sectors")
            writes { if (rest) j.write(c, { c.drop() }, ::progress) else j.undo(c, { c.drop() }, ::progress) }
        }
        state.update { it.copy(unfinished = false, written = true) }
        verify(if (rest) "The interrupted write is finished" else "The interrupted write is taken back", plan)
    }

    override fun undo() = job("Undoing the last change", writing = true) {
        val c = card ?: throw CardGone()
        val j = undoable()?.let { Journal.read(it.file) } ?: return@job
        trace.step("Making sure that the camera hasn't written since")
        if (j.match(c) != Journal.Match.ALL_NEW) throw CardError("The camera has written to the card since then, so the last change can't be undone any more")
        trace.step("Putting the old content back", "${j.bytes / 512} sectors")
        writes { j.undo(c, { c.drop() }, ::progress) }
        // the setup is on no card again, so it waits again
        val back = prefs.getString("used", "").orEmpty().lines().map { it.split(' ') }.filter { it.size == 2 }; fresh(back + (fresh() - back.toSet())); prefs.edit().remove("used").apply()
        state.update { it.copy(written = true) }; glance()
        state.update { it.copy(message = "The card is as it was before") }
    }

    /** A change to a card that is in order. */
    private fun change(title: String, label: String, after: () -> Unit = {}, files: Boolean = false, what: (Volume) -> Unit) {
        val s = state.value.card ?: return
        if (!s.sound) { state.update { it.copy(message = "This card can't be read as a camera's card") }; return }
        if (s.locked) { state.update { it.copy(message = "The card is locked. Move the little switch on its side") }; return }
        job(title, writing = true) {
            val c = card ?: throw CardGone()
            trace.step("Preparing the change in memory")
            c.drop(); watched?.forgive()
            // the same way as a repair: nothing goes where a photo lies or a deleted one may lie, and all of it is proven
            val up = Checkup(c, null as Kit?, Wish(restore = false, phone = false, install = false, flags = false), seen, trace, what)
            if (!up.changed || up.issues.any { it.fixed }) throw CardError("The card's lists have a fault, so nothing was changed. More, Check and repair, shows it")
            commit(up.overlay, up.volume, label, files)
            seen.same.clear()
            face = face(c, up.volume)
            now = Opening(Overlay(c)).volume
            after()
        }
    }

    override fun starts(on: Boolean) = change(if (on) "Making the card bootable" else "Making the card not bootable", if (on) "making the card bootable" else "making the card not bootable", { glance() }) {
        Flags.write(it, if (on) Flags.State.START else Flags.State.NONE)
    }

    override fun uninstall(keepSettings: Boolean) {
        var left = emptyList<String>()
        val p = state.value.pack; val cam = state.value.camera?.id
        change("Taking Magic Lantern off the card", "taking Magic Lantern off the card", {
            glance()
            state.update { it.copy(message = "Magic Lantern is off the card, and the card isn't bootable any more" + if (left.isEmpty()) "" else ". ${left.size} files stay, because the app didn't put them there") }
        }) { v ->
            val had = OnCard.installed(v)
            // put there by a computer: only what is just as in a build that the app knows
            val start = v.find("autoexec.bin")?.takeIf { !it.dir }?.let { v.bytes(it) }
            val known = had ?: (p ?: library.all().firstOrNull { x -> !x.bundle && x.camera == cam && start != null && library.kit(x.id).files["autoexec.bin"]?.contentEquals(start) == true })?.let { Manifest.of(library.kit(it.id)) }
            left = OnCard.uninstall(v, known, keepSettings)
        }
    }

    override fun script(j: Scripts.Job?) {
        val c = state.value.card ?: return
        if (c.kind != "FAT32") { state.update { it.copy(message = "This needs a card of 32 GB or less, formatted in the camera") }; return }
        if (c.lantern) { state.update { it.copy(message = "Magic Lantern is on this card. Use another one, or format this one in the camera first") }; return }
        change(if (j == null) "Taking the script off the card" else "Writing the script", if (j == null) "taking the script off" else "writing a script for the camera", { glance() }) { v -> if (j == null) Scripts.clear(v) else Scripts.put(v, j) }
    }

    override fun practice(on: Boolean) {
        if (on) {
            nothing(ReaderState.CARD); toy.empty()
            prefs.edit().apply { prefs.all.keys.filter { it.startsWith("practice hunt") }.forEach { remove(it) } }.apply()
            state.update { it.copy(practice = true, readerName = "Practice", message = null) }
            job("Making a practice card", quiet = true) {
                pipe?.let { ports.close(it) }; pipe = null; reader = null; port = null
                insert(Practice.card(library.kit("practice"), true, Cameras.PRACTICE.exif[0]), false); glance()
            }
        } else {
            nothing(ReaderState.NONE)
            state.update { UiState(possible = it.possible, packs = it.packs, mine = it.mine, ran = it.ran, backups = it.backups, detailed = it.detailed, guide = it.guide, installer = it.installer, twice = it.twice, speed = it.speed, kept = it.kept, sets = it.sets) }
            ports.find()?.let { plugged(it, true) }
        }
    }

    // ---- photos

    /** The practice card's photos aren't real, and don't belong into anybody's gallery. */
    private val toy = FolderPhone(File(context.cacheDir, "practice"))
    private val phone get() = if (state.value.practice) toy else gallery
    // not the list from before 2.0: that one doesn't say where a copy is, nor if the card was read twice
    private val copies = Copies(File(context.filesDir, "copies.txt"))
    private fun room() = maxOf(0, phone.free() - Offload.RESERVE)

    override fun openPhotos() { if (state.value.card == null && state.value.disk != null) look() }

    /** As they are in the folders of [v]. What is known about them already stays. */
    private fun photos(v: Volume, was: List<PhotoItem>?): List<PhotoItem> {
        val know = was.orEmpty().associateBy { it.path + it.key }
        return Glance.photos(v).map { p -> PhotoItem(p.path, p.size, p.time).let { know[it.path + it.key] ?: it } }
    }

    private fun source(path: String): Pair<Photos.Source, Long>? {
        if (path.startsWith("@")) {
            val p = state.value.rescued?.firstOrNull { it.path == path } ?: return null
            return Rescue(card ?: return null).source(path.drop(1).substringBefore('/').toLong()) to p.size
        }
        val v = now ?: view ?: return null
        val n = v.find(path) ?: return null
        return v.source(n) to n.size
    }

    override suspend fun thumb(path: String): Bitmap? = withContext(work) {
        if (state.value.busy != null) return@withContext null
        try {
            val (s, size) = source(path) ?: return@withContext null
            Photos.about(s, size)?.thumb?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                ?: if ((path.endsWith("jpg", true) || path.endsWith("bmp", true)) && size < 3_000_000) s.get(0, size.toInt()).let { BitmapFactory.decodeByteArray(it, 0, it.size, BitmapFactory.Options().apply { inSampleSize = 4 }) } else null
        } catch (_: IOException) { null }
    }

    override fun twice(on: Boolean) { prefs.edit().putBoolean("twice", on).apply(); state.update { it.copy(twice = on) } }
    override fun copied() = state.update { it.copy(haul = null) }
    override fun copyRest() { val h = state.value.haul ?: return; copy((if (h.found) state.value.rescued else state.value.photos).orEmpty().filter { it.key in h.rest }.map { it.path }) }
    override fun again() { val h = state.value.haul ?: return; copy(h.hurt.map { it.path }) }
    override fun sure() = copy(state.value.roll?.shots.orEmpty().filter { it.copied && !it.sure }.map { it.path }, true)

    override fun copy(paths: Collection<String>) = copy(paths, state.value.twice)
    /** [both]: large clips are read a second time, too. */
    private fun copy(paths: Collection<String>, both: Boolean) {
        val s = state.value; if (s.busy != null) return
        val want = paths.toHashSet(); val lost = paths.any { it.startsWith("@") }
        val list = (if (lost) s.rescued else s.photos).orEmpty()
        val shots = (if (lost) list.map { Shot(listOf(it)) } else Roll.of(list).shots).filter { x -> x.files.any { it.path in want } }.mapNotNull { x ->
            // a clip is worth nothing without all of its parts. Of a raw and its JPG, one can be there already
            val l = if (x.clip) x.files.takeIf { l -> !l.all { it.copied && (it.sure || !both) } } else x.files.filter { !it.copied || !it.sure }.ifEmpty { null }
            l?.let { Shot(it) } }
        if (shots.isEmpty()) return
        val twice = { x: Shot -> !x.large || both }
        var h = Haul(shots.size, shots.sumOf { it.size }, rest = shots.flatMap { x -> x.files.map { it.key } }.toSet(), found = lost)
        fun show() = state.update { it.copy(haul = h) }
        show()
        job("Copying to the phone") {
            val v = now; var ended = false
            val had = if (lost) emptyMap() else copies.there(phone.now())
            val load = Offload(phone, trace, { p -> (source(p) ?: throw CardError("It isn't on the card any more")).first }, { watched?.forgive(); card?.drop() })
            load.begin(shots.sumOf { load.work(it.size, twice(it)) })
            trace.step("Copying ${Roll.count(shots)}, ${Trace.size(h.bytes)}")
            val from = SystemClock.elapsedRealtime(); var read = 0L
            v?.soft = false
            try {
                for (x in shots) {
                    h = h.copy(now = x.name); show()
                    // it was read once: a second reading is enough, if all of it is there
                    val again = if (x.copied && twice(x)) x.files.map { p -> had[p.key]?.let { load.sure(Offload.Item(p.path, p.size, p.time), it) } }.takeIf { null !in it }?.filterNotNull() else null
                    val set = if (again == null && x.clip && x.files.size > 1) phone.folder(x.name.substringBeforeLast('.')) else null
                    val ends = again ?: load.copy(x.files.map { Offload.Item(it.path, it.size, it.time) }, set, twice(x))
                    val bad = ends.filter { it !is Offload.End.Safe }
                    if (!lost) for (e in ends) if (e is Offload.End.Safe) copies.add(e)
                    val by = ends.associateBy { it.item.path }
                    fun List<PhotoItem>?.now() = this?.map { p -> when (val e = by[p.path]) { null -> p; is Offload.End.Safe -> p.copy(copied = true, sure = e.twice, hurt = null); is Offload.End.Damaged -> p.copy(hurt = e.why); is Offload.End.Failed -> p.copy(hurt = e.why) } }
                    h = h.copy(done = h.done + 1, safe = h.safe + if (bad.isEmpty()) 1 else 0, had = h.had + if (ends.all { it is Offload.End.Safe && it.had }) 1 else 0,
                        hurt = h.hurt + bad.take(1).map { e -> Hurt(e.item.name, if (e is Offload.End.Damaged) e.why else (e as Offload.End.Failed).why, e is Offload.End.Damaged, x.path) },
                        last = ends.filterIsInstance<Offload.End.Safe>().lastOrNull()?.id ?: h.last,
                        aside = h.aside + if (ends.any { it is Offload.End.Safe && phone.aside(it.id) }) 1 else 0, once = h.once + if (twice(x)) 0 else 1, rest = h.rest - x.files.map { it.key }.toSet())
                    read += load.work(x.size, twice(x))
                    state.update { it.copy(haul = h, photos = if (lost) it.photos else it.photos.now(), rescued = if (lost) it.rescued.now() else it.rescued) }
                }
            } catch (_: Stopped) { ended = true }
            catch (e: Offload.Full) { h = h.copy(halt = "The phone has ${Trace.size(e.free)} of free space left. The rest needs ${Trace.size(shots.drop(h.done).sumOf { it.size })}") }
            catch (e: CardGone) { h = h.copy(over = true, lost = true, now = ""); show(); throw e }
            catch (e: ReaderStuck) { h = h.copy(over = true, lost = true, now = ""); show(); throw e }
            catch (e: CardError) { h = h.copy(halt = e.message ?: "The card can't be read") }
            catch (e: IOException) { log("copy", "$e"); h = h.copy(halt = "The phone doesn't take any more files: ${e.message}") }
            finally { v?.soft = true }
            val took = SystemClock.elapsedRealtime() - from
            if (read > 50_000_000 && took > 1000) { val x = read * 1000 / took; prefs.edit().putLong("speed", x).apply(); state.update { it.copy(speed = x) } }
            h = h.copy(over = true, stopped = ended, now = "")
            trace.say(if (h.whole) "OK" else "WARN", "${h.safe} of ${h.total} are safely on the phone", "${h.hurt.size} damaged${h.halt?.let { ", $it" } ?: ""}")
            state.update { it.copy(haul = h, room = room()) }
            if (lost) keepFound()
        }
    }
    /** What a search has found, and on which card: it takes an hour, and isn't lost with a loose cable. */
    private var found: Pair<String, List<PhotoItem>>? = null
    private fun sign(c: Blocks, v: Volume?, photos: Int) = "${id(c, v)} ${v?.freeClusters()} $photos"
    private fun keepFound() { val c = card ?: return; val s = state.value; found = s.rescued?.takeIf { it.isNotEmpty() }?.let { sign(c, now, s.photos.orEmpty().size) to it } }

    override fun showCopies() {
        val h = state.value.haul ?: return; val id = h.last ?: return
        if (id.startsWith("content:")) (gallery as? GalleryPhone)?.let { screen?.open(it.show(id)) } else state.update { it.copy(message = "The practice card's copies aren't kept") }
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

    override fun rescue() = job(com.au12.mlm.ui.SEARCHING) {
        val c = card ?: throw CardGone()
        val r = Rescue(c)
        watched?.lenient = true
        trace.step("Searching every place for photos", "${c.sectors} sectors")
        val out = ArrayList<PhotoItem>()
        // those that the folders have as well can be copied like all others
        val v = now; val have = HashSet<Long>(); var known = 0
        if (v != null) for (p in state.value.photos.orEmpty()) try { v.find(p.path)?.takeIf { it.first >= 2 }?.let { have += v.lba(it.first) } } catch (_: CardError) {}
        found = null; state.update { it.copy(rescued = emptyList(), known = 0) }
        r.search(found = { h ->
            if (h.at in have) { known++; state.update { it.copy(known = known) } }
            else out += PhotoItem("@${h.at}/FOUND_%04d.${h.ending}".format(out.size + 1), h.size, 0)
            trace.say("FOUND", "A photo, ${h.ending}, ${Trace.size(h.size)}", "lba ${h.at}")
            state.update { it.copy(rescued = out.toList(), busy = it.busy?.copy(step = if (out.size == 1) "1 photo found" else "${out.size} photos found")) }
        }, progress = { p -> bar(p); if (!trace.stopping) trace.beat((p * c.sectors).toLong(), c.sectors, { "$it, ${out.size} found" }) }, stop = { trace.stopping }, next = { pretend?.next(it) ?: it })
        trace.say("OK", "${out.size} photos found", "$known more are in the card's folders")
        keepFound()
    }

    // ---- modules

    private fun readModules() {
        val c = card ?: throw CardGone()
        val v = Opening(Overlay(c)).volume ?: return
        state.update { it.copy(modules = Modules(v).list().map { m -> ModuleItem(m.name, m.on, m.size, m.fits, m.missing) }) }
    }
    override fun openModules() { if (state.value.modules == null) job("Reading the modules", quiet = true) { readModules() } }
    override fun switchModule(name: String, on: Boolean) = change(if (on) "Switching $name on" else "Switching $name off", "switching $name ${if (on) "on" else "off"}", { state.update { it.copy(card = it.card?.copy(installed = now?.let { v -> on(v) })) }; readModules() }) { Modules(it).switch(name, on) }
    override fun removeModule(name: String) = change("Removing $name", "removing $name", { glance(); readModules() }) { OnCard.remove(it, name) }
    // ---- a newer Filmback

    /** Which Filmback is on a card. Those before 0.6 don't say it, but one that somebody has added has it in its name. */
    private fun release(v: Volume) = Release.of(v)?.version ?: if (v.find("ML/modules") == null && v.find("FILMBACK/FILMBACK.BIN") != null) OnCard.installed(v)?.let { library.find(it.id) }?.takeIf { it.filmback && !it.bundle }?.version else null
    private fun source(id: String?) = if (id == null) (came as? Incoming.Films)?.kit else library.find(id)?.let { library.kit(it.id) }
    override suspend fun changes(id: String?) = look { source(id)?.let { k -> looked().let { v -> Update.look(v, k, kitOf(v)) } } }?.getOrNull()
    @Volatile private var enough = false
    override fun stopFetch() { enough = true }
    override fun fetch(camera: String) {
        if (state.value.fetching != null) return
        if (state.value.shelving != null) { state.update { it.copy(message = "Still busy with the last file. Try again in a moment") }; return }
        enough = false; state.update { it.copy(fetching = Fetching(camera), unfetched = null, message = null) }
        scope.launch {
            val f = File(context.cacheDir, "fetched"); var failed = true
            val said = withContext(Dispatchers.IO) {
                try {
                    val n = github.newest(camera); log("github", "${n.name}, ${n.size} bytes")
                    val have = library.all().filter { !it.bundle && it.filmback && it.camera == camera }.maxWithOrNull { a, b -> Release.compare(a.release, b.release) }
                    if (enough) null
                    else if (have != null && Release.compare(have.release, n.version) >= 0) { made(have); failed = false; "The newest one, ${n.version}, is on this phone already" }
                    else {
                        state.update { it.copy(fetching = Fetching(camera, n.version, 0, n.size)) }; var shown = 0L
                        github.get(n, f, { got, size -> if (got - shown > size / 100 || got == size) { shown = got; state.update { it.copy(fetching = Fetching(camera, n.version, got, size)) } } }) { enough }
                        val x = library.inspect(f, n.name)
                        if (x !is Incoming.Build || x.pack?.camera != camera || !x.pack!!.filmback) throw Fetch.Trouble("That file isn't a Filmback for this camera. Nothing was kept")
                        takeInstaller(f); made(library.add(f, x)); shelf(); failed = false; null
                    }
                } catch (e: IOException) { log("github", "$e ${e.cause ?: ""}"); if (enough) null else if (e is Fetch.Trouble) e.message else "The phone can't keep the download: ${e.message}" }
                catch (e: IllegalArgumentException) { e.message } catch (_: OutOfMemoryError) { "The phone has too little free memory for that file" }
                finally { f.delete() }
            }
            state.update { if (failed) it.copy(fetching = null, unfetched = said) else it.copy(fetching = null, message = said ?: it.message) }
        }
    }
    override fun download(link: String, name: String, agent: String, cookies: String?) {
        if (state.value.fetching != null || state.value.shelving != null) { state.update { it.copy(message = "Still busy with the last file. Try again in a moment") }; return }
        val cam = state.value.guide?.camera ?: state.value.mine?.id ?: Cameras.OTHER.id
        enough = false; state.update { it.copy(fetching = Fetching(cam, name.take(80)), unfetched = null, message = null) }
        scope.launch {
            var failed = true
            val said = withContext(Dispatchers.IO) {
                try {
                    var shown = 0L
                    github.file(link, agent, cookies, parcel, { got, size -> if (got - shown > maxOf(100_000, size / 100) || got == size) { shown = got; state.update { it.copy(fetching = Fetching(cam, name.take(80), got, size)) } } }) { enough }
                    val x = library.inspect(parcel, name); log("download", "$name: ${x.javaClass.simpleName}")
                    val mine = x is Incoming.Build && x.pack != null && x.pack!!.camera == cam
                    if (mine) { takeInstaller(parcel); made(library.add(parcel, x as Incoming.Build)); shelf(); parcel.delete() } else show(x, name)
                    failed = false; null
                } catch (e: IOException) { log("download", "$e ${e.cause ?: ""}"); if (enough) null else if (e is Fetch.Trouble) e.message else "The phone can't keep the download: ${e.message}" }
                catch (e: IllegalArgumentException) { e.message } catch (_: OutOfMemoryError) { "The phone has too little free memory for that file" }
            }
            state.update { if (failed) it.copy(fetching = null, unfetched = said) else it.copy(fetching = null) }
        }
    }

    /** Some zips for the first 5D have Magic Lantern's installer in them. Only the one that is known goes on a card. */
    private fun takeInstaller(f: File): Boolean = try {
        java.util.zip.ZipFile(f).use { z -> z.entries().asSequence().firstOrNull { it.name.substringAfterLast('/').equals(OnCard.INSTALLER, true) && it.size == 942L }?.let { e -> keepInstaller(z.getInputStream(e).use { it.readBytes() }) } } ?: false
    } catch (_: IOException) { false }
    private fun keepInstaller(b: ByteArray): Boolean {
        if (java.security.MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) } != INSTALLER) return false
        installer.writeBytes(b); state.update { it.copy(installer = true) }; return true
    }
    override fun update(id: String?, pieces: Set<Piece>) {
        val k = source(id) ?: return; if (pieces.isEmpty()) return
        val name = k.release?.version?.let { if (id == null) "films $it" else "Filmback $it" } ?: "Filmback"
        if (id == null) discard()
        change("Putting $name on the card", "putting $name on the card", {
            glance()
            state.update { it.copy(message = "$name is on the card, read back and compared. Settings, photos and your own films are as they were".replaceFirstChar { c -> c.uppercase() }) }
        }, true) { v -> Update.apply(v, k, kitOf(v), pieces) }
    }
    private fun addModule(name: String, data: ByteArray) {
        var missing: List<String>? = emptyList(); var swapped = false; val there = state.value.modules?.any { it.name == name } == true
        change(if (there) "Replacing $name" else "Adding $name", if (there) "replacing $name" else "adding $name", {
            state.update { it.copy(kept = old.list(), card = it.card?.copy(installed = now?.let { v -> on(v) })) }; readModules()
            if (swapped) state.update { it.copy(message = "$name is replaced. The one from before is kept on this phone, on the module's page") }
            if (missing!!.isNotEmpty()) state.update { it.copy(message = "$name is on the card, but it asks for things that this Magic Lantern doesn't have. It is made for another version") }
        }) {
            missing = Modules(it).check(data)
            if (missing == null) throw CardError("$name isn't a Magic Lantern module")
            val n = it.find("ML/modules/$name.mo")
            if (n == null) Modules(it).add(name, data) else { old.keep(name, it.bytes(n), System.currentTimeMillis()); swapped = true; OnCard.swap(it, name, data, kitOf(it)) }
        }
    }
    /** The build or bundle that this card's Magic Lantern came from, if it is in the library. */
    private fun kitOf(v: Volume) = (OnCard.installed(v)?.id ?: state.value.pack?.id)?.let { library.find(it) }?.let { library.kit(it.id) }

    override suspend fun version(module: String) = look { looked().let { v -> v.find("ML/modules/$module.mo")?.let { n -> val b = v.bytes(n); Version(n.size, Manifest.sum(b).crc, Notes.of(b).line, Modules(v).list().any { it.name == module && it.on }) } ?: Version(0, 0, "") } }?.getOrNull()
    override fun putBack(id: String) { old.find(id)?.let { addModule(it.module, it.file.readBytes()) } }
    override fun dropKept(id: String) { old.drop(id); state.update { it.copy(kept = old.list()) } }

    // ---- the module that makes trouble

    private fun huntKey(v: Volume?) = "${if (state.value.practice) "practice " else ""}hunt ${id(card ?: throw CardGone(), v)}"
    private fun step(title: String, label: String, next: (Volume) -> Hunt?, on: (Hunt) -> Set<String>) {
        var h: Hunt? = null; val was = state.value.hunt
        change(title, label, {
            prefs.edit().apply { if (h == null) remove(huntKey(now)) else putString(huntKey(now), h!!.text()) }.apply()
            state.update { it.copy(hunt = h, card = it.card?.copy(installed = now?.let { v -> on(v) })) }; readModules()
        }) { v -> h = next(v); val x = h ?: was ?: throw CardError("No module is switched on"); Hunt.set(v, x.was, on(x)) }
    }
    override fun hunt() = step("Switching all modules off", "switching all modules off", { v ->
        Modules(v).list().firstOrNull { it.on && !it.fits }?.let { throw CardError("${it.name} is made for another Magic Lantern, and can keep the others from loading. Switch it off first") }
        Hunt.begin(v) ?: throw CardError("No module is switched on, so none of them can be the reason")
    }) { it.on }
    override fun hunted(bad: Boolean) {
        val h = state.value.hunt?.takeIf { !it.over } ?: return; val n = h.said(bad)
        // if it is none of them alone, they all go back on
        step(if (n.over) "Switching the modules back" else "Switching the next modules on", "switching modules to find a bad one", { n }) { if (it.phase == Hunt.Phase.FOUND || !it.over) it.on else it.was.toSet() }
    }
    override fun huntOver(back: Boolean) {
        if (state.value.hunt == null) return
        if (!back) { prefs.edit().remove(huntKey(now)).apply(); state.update { it.copy(hunt = null) }; return }
        step("Switching the modules back", "switching the modules back", { null }) { it.was.toSet() }
    }

    override fun saveCard(name: String, settings: Boolean) {
        val cam = state.value.camera
        if (cam == null) { state.update { it.copy(message = "Choose the camera first") }; return }
        job("Reading Magic Lantern off the card") {
            val v = Opening(Overlay(card ?: throw CardGone())).volume ?: throw CardGone()
            trace.step("Reading its files")
            try { made(library.save(OnCard.read(v), name, cam.id, OnCard.installed(v), if (settings) OnCard.settings(v) else emptyMap())) } catch (e: IllegalArgumentException) { throw CardError(e.message ?: "It can't be saved") }
            state.update { it.copy(packs = library.all(), message = "Saved under Builds, as “$name”") }
        }
    }

    // ---- logs and files

    /** The card as it is now, without what a plan would change. Every job may change it, so that each begins with a new look. */
    private var view: Volume? = null
    private fun looked(): Volume = view ?: (Opening(Overlay(card ?: throw CardGone())).volume ?: throw CardError("There is no file system on this card that the app knows")).also { it.soft = true; view = it }

    private suspend fun <T> look(what: () -> T): Result<T>? {
        if (state.value.busy != null) return null
        return withContext(work) {
            if (state.value.busy != null) null
            else try { watched?.forgive(); Result.success(what()) } catch (e: IOException) { view = null; Result.failure(e) } catch (e: RuntimeException) { log("files", e.stackTraceToString().take(2000)); Result.failure(CardError("The app can't make sense of this")) }
        }
    }
    private val kept get() = prefs.getStringSet("logs kept", null).orEmpty()
    private fun keep(l: List<CardFile>) = prefs.edit().putStringSet("logs kept", (l.map { it.key } + kept).take(1500).toSet()).apply()

    override suspend fun folder(path: String) = look { Listing(Files.list(looked(), path)) }?.getOrElse { Listing(trouble = it.message ?: "The card can't be read") }
    override suspend fun logs() = look { Files.logs(looked()).let { l -> val k = kept; Listing(l, if (k.isEmpty()) emptySet() else l.map { it.key }.filterTo(HashSet()) { it !in k }) } }?.getOrElse { Listing(trouble = it.message ?: "The card can't be read") }
    override suspend fun inside(path: String) = look { Files.inside(looked(), path) }

    private fun stamp() = java.text.SimpleDateFormat("yyyy-MM-dd-HHmm", java.util.Locale.ROOT).format(java.util.Date())
    private fun plain(s: String) = s.map { if (it.isLetterOrDigit() || it in " ._-") it else '-' }.joinToString("").trim(' ', '.').ifEmpty { "file" }

    /** Writes a file for somebody: to send, or into the downloads. [fill] says so if there is nothing. */
    private fun hand(name: String, type: String, send: Boolean, fill: (java.io.OutputStream) -> Unit) {
        if (send) {
            val f = File(File(context.cacheDir, "shared").apply { deleteRecursively(); mkdirs() }, name)
            f.outputStream().use(fill); scope.launch { share(f, name, type) }
        } else { (gallery as? GalleryPhone ?: GalleryPhone(context)).save(name, 0, GalleryPhone.FILES, fill); state.update { it.copy(message = "Saved: $name. It is in the downloads, folder “${GalleryPhone.FILES}”") } }
    }

    override fun saveLogs(clean: Boolean, send: Boolean) = job("Collecting the logs", quiet = true) {
        val v = looked(); val s = state.value
        trace.step("Collecting the logs")
        val l = Files.logs(v); val had = OnCard.installed(v)
        val cam = if (s.practice) Cameras.PRACTICE else s.camera ?: cameraFor(null, v, had)
        val about = buildString {
            append("LOGS FROM A CARD\nCollected by Magic Lantern Mobile ${BuildConfig.VERSION_NAME}\n\n")
            append("Camera: ${cam?.name ?: "not known"}\nFirmware: ${s.card?.firmware ?: "not known"}\nInstalled: ${had?.let { "${it.name} (${it.id})" } ?: "not by this app"}\nCard: ${v.javaClass.simpleName}, ${v.clusterBytes} bytes per cluster, ${v.freeClusters().toLong() * v.clusterBytes / 1_000_000} MB free\nCrash records: ${l.count { it.crash }}\nLogs: ${l.size}\n")
        }
        hand("logs-${cam?.id?.let { "$it-" } ?: ""}${stamp()}.zip", "application/zip", send) { o -> Files.packLogs(v, l, about, clean, o) { trace.check() } }
        keep(l); trace.say("OK", "${l.size} logs")
    }

    override fun saveFile(path: String, dir: Boolean, send: Boolean) {
        job("Copying ${path.substringAfterLast('/')}", quiet = true) {
            val v = looked(); trace.step("Copying $path")
            if (dir) {
                val all = Files.tree(v, path); val sum = all.sumOf { it.size }
                if (all.isEmpty()) throw CardError("There are no files in this folder")
                if (sum > Files.MOST) throw CardError("This folder is too large for one zip: ${Trace.size(sum)}. Take single files, or copy photos on their own page")
                hand("${plain(path.replace('/', '-'))}-${stamp()}.zip", "application/zip", send) { o -> Files.pack(v, all, o) { i -> trace.check(); bar(i / all.size.toFloat()) } }
            } else {
                val n = v.find(path) ?: throw CardError("This file isn't on the card any more")
                hand(plain(n.name), if (n.name.substringAfterLast('.').lowercase() in setOf("log", "txt", "csv", "cfg", "lua")) "text/plain" else "application/octet-stream", send) { o ->
                    // what goes to somebody else says nothing about whose camera it is. What is saved is the file as it is
                    if (send && n.size <= Files.SHOWN && Files.isText(v.bytes(n, 0, 4096))) o.write(Start.clean(String(v.bytes(n), Charsets.ISO_8859_1)).toByteArray(Charsets.ISO_8859_1))
                    else Files.copy(v, path, o) { at -> trace.beat(at, n.size, tag = "COPY"); bar(at.toFloat() / n.size) } }
            }
        }
    }

    // ---- two sets of logs

    private fun sets() = logsets.listFiles { f -> f.name.endsWith(".zip") }.orEmpty().map { Backup(it.name.dropLast(4), prefs.getString("logs ${it.name.dropLast(4)}", null) ?: "Logs", "", it.name.dropLast(4).toLongOrNull() ?: 0, 0) }.sortedByDescending { it.time }
    override fun keepLogs(name: String) = job("Keeping these logs", quiet = true) {
        val v = looked(); trace.step("Reading the logs"); val l = Files.logs(v)
        val id = "%015d".format(System.currentTimeMillis()); val part = File(logsets, "new.part")
        part.outputStream().use { o -> Files.packLogs(v, l, "", false, o) { trace.check() } }
        if (!part.renameTo(File(logsets, "$id.zip"))) throw IOException("The phone can't keep the logs")
        prefs.edit().putString("logs $id", name.trim().take(60)).apply()
        state.update { it.copy(sets = sets(), message = "Kept on this phone as “${name.trim()}”") }
    }
    override fun dropLogs(id: String) { if (state.value.sets.any { it.id == id }) { File(logsets, "$id.zip").delete(); prefs.edit().remove("logs $id").apply(); state.update { it.copy(sets = sets()) } } }

    private var compared: Pair<List<Any?>, Compare>? = null
    override suspend fun compare(a: String, b: String, loose: Boolean): Result<Compare>? {
        val key = listOf(a, b, loose, state.value.disk, state.value.sets.size); compared?.let { if (it.first == key) return Result.success(it.second) }
        suspend fun set(x: String): LogSet {
            if (x == CARD) return look { LogSet.of(looked(), "On the card now", System.currentTimeMillis()) }?.getOrThrow() ?: throw Again()
            val s = state.value.sets.firstOrNull { it.id == x } ?: throw IOException("These logs aren't on the phone any more")
            return withContext(Dispatchers.IO) { LogSet.read(File(logsets, "$x.zip"), s.name) }
        }
        return try { val x = set(a); val y = set(b); withContext(Dispatchers.Default) { Result.success(Compare(x, y, loose).also { compared = key to it }) } }
        catch (_: Again) { null } catch (e: IOException) { Result.failure(e) }
    }
    private class Again : Exception()

    // ---- a test of the card

    override fun test(full: Boolean) {
        if (state.value.busy != null) return
        state.update { it.copy(test = CardTest(full, emptyList(), 0, 0)) }
        job(if (full) "Reading the whole card" else "Testing the card") {
            val w = watched ?: throw CardGone(); w.forgive(); w.lenient = true
            // not through the memory of what was read before: it is the card that is timed
            val v = now?.takeIf { state.value.card?.readable == true }
            trace.step(if (full) "Reading every place on the card" else "Reading samples from all over the card")
            val r = Probe(w, v, full).run({ c, read, total -> trace.beat(read, total, tag = "READ"); state.update { it.copy(test = CardTest(full, c, read, total)) } }, { trace.stopping })
            w.lenient = false; w.forgive()
            trace.say(if (r.good) "OK" else "BAD", "${Trace.size(r.read)} read, ${Trace.size(r.speed)}/s, ${r.bad} places can't be read", "slowest part ${Trace.size(r.slowest)}/s" + (r.real?.let { ", real size ${Trace.size(it)}" } ?: ""))
            state.update { it.copy(test = it.test?.copy(cells = r.cells, result = r)) }
        }
    }

    // ---- films

    private val shipped by lazy {
        val a = context.assets; val order = a.open("lab/films/list.txt").use { it.readBytes() }.decodeToString().lines().map { it.trim().uppercase() }
        Films.sort(a.list("lab/films").orEmpty().filter(Films::isFilm).mapNotNull { n -> Film.read(n, a.open("lab/films/$n").use { it.readBytes() }) }, order)
    }
    private val known by lazy { context.assets.open("lab/films/shipped.txt").use { Films.known(it.readBytes().decodeToString()) } }
    /** [draft]: null: as they are on the card. */
    private fun lay(v: Volume?, draft: List<Film>?) {
        val on = v?.takeIf { state.value.card?.filmback == true }?.let(Films::list); val own = films.list(); val all = shipped; val once = known
        val new = state.value.developed?.let { d -> own.firstOrNull { it.file == d.file } }
        val first = draft ?: on.orEmpty().let { l -> if (on == null || new == null) l else if (l.any { it.file.equals(new.file, true) }) l.map { if (it.file.equals(new.file, true)) new else it } else listOf(new) + l }
        state.update { it.copy(shelf = Shelf(on, first, own, all, Films.most(if (on == null) null else it.camera?.id, it.card?.release), once)) }
    }
    override fun openFilms() {
        if (state.value.shelf != null && (state.value.shelf!!.card != null || state.value.card?.filmback != true)) return
        if (state.value.card?.filmback == true) job("Reading the films", quiet = true) { lay(looked(), null) }
        else scope.launch(Dispatchers.IO) { lay(null, null) }
    }
    override fun arrange(l: List<Film>) = state.update { it.copy(shelf = it.shelf?.copy(draft = l)) }
    override fun writeFilms() {
        val s = state.value.shelf ?: return; if (!s.changed) return
        if (s.draft.isEmpty()) { state.update { it.copy(message = "Leave at least one film on the card") }; return }
        if (s.draft.size > s.most) { state.update { it.copy(message = "This camera reads ${s.most} films. Take off ${s.draft.size - s.most}") }; return }
        change("Putting the films on the card", "changing the films", {
            state.update { it.copy(developed = null, message = "The films are on the card, in this order") }; lay(looked(), null)
        }) { v ->
            // one's own film that goes off the card stays on the phone
            for (f in s.card.orEmpty()) if (s.draft.none { it.file.equals(f.file, true) } && s.isOwn(f)) films.keep(f.bytes, f.file, shipped.map { it.file })
            Films.set(v, s.draft, kitOf(v))
        }
    }
    override fun dropFilm(file: String) { films.drop(file); File(cans, file.substringBeforeLast('.') + ".webp").delete(); state.update { it.copy(shelf = it.shelf?.copy(own = films.list())) } }
    override fun shareFilm(file: String) {
        val f = state.value.shelf?.find(file) ?: return
        val out = File(File(context.cacheDir, "shared").apply { deleteRecursively(); mkdirs() }, f.file); out.writeBytes(f.bytes); share(out, f.name, "application/octet-stream")
    }
    override fun keepFilm(text: ByteArray, file: String, note: String, can: ByteArray?) {
        scope.launch {
            val f = try { withContext(Dispatchers.IO) { films.keep(text, file.uppercase(), shipped.map { it.file })?.also { f -> if (can != null) File(cans, f.file.substringBeforeLast('.') + ".webp").writeBytes(can) } } } catch (e: IOException) { log("films", "$e"); null }
            if (f == null) { state.update { it.copy(message = "The phone can't keep this film") }; return@launch }
            state.update { s ->
                // on top of the shelf, or in the place of the one that it was before
                val x = s.shelf?.let { x -> val had = x.draft.indexOfFirst { it.file.equals(f.file, true) }; x.copy(own = films.list(), draft = if (x.card == null) x.draft else if (had >= 0) x.draft.toMutableList().also { it[had] = f } else listOf(f) + x.draft) }
                s.copy(shelf = x, developed = Fresh(f.file, f.name, note), message = if (can == null) "“${f.name}” is on this phone, with your films" else s.message)
            }
        }
    }
    override suspend fun can(file: String): Bitmap? = withContext(Dispatchers.IO) {
        val n = file.substringBeforeLast('.') + ".webp"
        try { File(cans, n).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) } ?: context.assets.open("lab/cans/${n.uppercase().removeSuffix(".WEBP")}.webp").use { BitmapFactory.decodeStream(it) } } catch (_: IOException) { null }
    }
    override fun develop(file: String?) { lab.first = file?.let { state.value.shelf?.find(it) }; state.update { it.copy(developed = null) } }
    internal fun say(text: String) = state.update { it.copy(message = text) }

    // ---- "it doesn't start", and settings

    override fun diagnose() = job("Looking for what keeps it from starting", quiet = true) {
        val v = Opening(Overlay(card ?: throw CardGone())).volume ?: throw CardError("There is no file system on this card that the app knows")
        val s = state.value; val had = OnCard.installed(v)
        val cam = s.camera ?: cameraFor(null, v, had)
        val steps = Start.check(v, cam, s.card?.firmware, packFor(had, v)?.let { library.kit(it.id) })
        for (x in steps) trace.say(when (x.ok) { true -> "OK"; false -> "WARN"; null -> "INFO" }, x.what)
        state.update { it.copy(start = steps) }
    }

    override fun safe(on: Boolean) {
        val rest = state.value.resting; var was = emptySet<String>()
        change(if (on) "Switching all modules off" else "Switching the modules on again", if (on) "switching all modules off" else "switching the modules on again", {
            state.update { it.copy(resting = if (on) was else emptySet(), card = it.card?.copy(installed = now?.let { v -> on(v) })) }; readModules()
        }) { v -> if (on) was = Start.allOff(v) else Start.allOn(v, rest) }
    }

    private fun backups() = sets.listFiles { f -> f.name.endsWith(".zip") }.orEmpty().mapNotNull { f ->
        try { java.util.zip.ZipFile(f).use { z -> val l = z.comment.orEmpty().lines(); Backup(f.name.dropLast(4), l[0], l[1], f.lastModified(), z.size()) } } catch (_: Exception) { null }
    }.sortedByDescending { it.time }

    override fun saveSettings(name: String) = job("Saving the settings", quiet = true) {
        val v = Opening(Overlay(card ?: throw CardGone())).volume ?: throw CardGone()
        val all = OnCard.settings(v)
        if (all.isEmpty()) throw CardError("Magic Lantern has no settings on this card yet")
        val f = File(sets, "%015d.zip".format(System.currentTimeMillis())); val part = File(sets, f.name + ".part")
        java.util.zip.ZipOutputStream(part.outputStream()).use { z ->
            z.setComment("${name.replace(Regex("\\s+"), " ").trim().take(60)}\n${state.value.camera?.id ?: ""}")
            for ((p, b) in all) { z.putNextEntry(java.util.zip.ZipEntry(p)); z.write(b); z.closeEntry() }
        }
        if (!part.renameTo(f)) throw IOException("The phone can't keep the settings")
        state.update { it.copy(backups = backups(), message = "The settings are saved on this phone") }
    }
    override fun restoreSettings(id: String) {
        val b = backups().firstOrNull { it.id == id } ?: return
        val cam = state.value.camera
        if (cam != null && b.camera.isNotEmpty() && b.camera != cam.id) { state.update { it.copy(message = "These settings are from the ${Cameras.byId(b.camera)?.name ?: "other camera"}. They could confuse the ${cam.name}") }; return }
        change("Putting the settings back", "putting the settings back", { glance(); state.update { it.copy(message = "“${b.name}” is on the card") } }) { v ->
            val all = java.util.zip.ZipFile(File(sets, "$id.zip")).use { z -> z.entries().asSequence().associate { e -> e.name to z.getInputStream(e).use { it.readBytes() } } }
            OnCard.restore(v, all)
        }
    }
    override fun deleteSettings(id: String) { backups().firstOrNull { it.id == id }?.let { File(sets, "${it.id}.zip").delete() }; state.update { it.copy(backups = backups()) } }
    override fun shareText(title: String, text: String) { screen?.open(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, title).putExtra(Intent.EXTRA_TEXT, text.takeLast(200_000)), title)) }

    // ---- the library

    private fun made(p: Pack) = state.update { it.copy(made = p.id, packs = library.all()) }
    override fun opened() = state.update { it.copy(made = null) }
    private fun shelf() { val all = library.all(); state.update { it.copy(packs = all, pack = it.pack?.let { p -> all.firstOrNull { x -> x.id == p.id } }) } }

    /** The zip that somebody chose with an older version of the app. */
    private fun moveIn() {
        val own = File(context.filesDir, "own.zip")
        if (!own.exists()) return
        try { (library.inspect(own, prefs.getString("own", null) ?: "Your own.zip") as? Incoming.Build)?.takeIf { it.pack != null }?.let { library.add(own, it) } } catch (e: IOException) { log("library", "$e"); return } catch (e: Exception) { log("library", "$e") }
        own.delete(); prefs.edit().remove("own").remove("load").apply()
    }

    /** Something in the library that may take a moment. It never waits for the card. */
    private fun shelve(what: String, does: () -> Unit) {
        if (state.value.shelving != null) { state.update { it.copy(message = "Still busy with the last file. Try again in a moment") }; return }
        state.update { it.copy(shelving = what) }
        scope.launch {
            val said = withContext(Dispatchers.IO) {
                try { does(); shelf(); null } catch (e: IllegalArgumentException) { e.message } catch (e: IOException) { log("library", "$e"); "That didn't work: ${e.message}" }
                catch (e: RuntimeException) { log("library", e.stackTraceToString().take(2000)); "The app made a mistake with that file. Please send a report" } catch (_: OutOfMemoryError) { "The phone has too little free memory for that file" }
            }
            if (said != null) withContext(Dispatchers.IO) { try { shelf() } catch (_: Exception) {} }
            state.update { it.copy(shelving = null, message = said ?: it.message) }
        }
    }

    private var target: String? = null
    private var came: Incoming? = null
    override fun file(into: String?) { target = into; screen?.pickFile(into != null && into != CARD) }

    /** Files that somebody chose, or that another app has sent. */
    fun arrived(files: List<Pair<Uri, String>>, sent: Boolean) {
        val into = if (sent) null else target; target = null
        if (files.isEmpty()) return
        if (into != null && into != CARD) return shelve("Adding to the setup") { for ((u, n) in files) library.addFile(into, n, bytes(u)) }
        val (uri, name) = files[0]
        if (name.endsWith(".flm", true)) return shelve("Looking at $name") { val b = bytes(uri); if (Film.read("X.FLM", b) == null) throw IllegalArgumentException("“$name” isn't a film"); scope.launch { keepFilm(b, name, "", null) } }
        shelve("Looking at $name") {
            came = null; state.update { it.copy(arrival = null) }
            open(uri).use { i -> parcel.outputStream().use { o -> val b = ByteArray(1 shl 16); var n = 0L; while (true) { val k = i.read(b); if (k < 0) break; n += k; if (n > 300_000_000) throw IllegalArgumentException("“$name” is too large to be Magic Lantern"); o.write(b, 0, k) } } }
            if (name.endsWith(".fir", true)) {
                val ok = keepInstaller(parcel.readBytes().also { if (it.size > 5_000_000) throw IllegalArgumentException("“$name” isn't Magic Lantern's installer") }); parcel.delete()
                if (!ok) throw IllegalArgumentException("“$name” isn't the installer that is known for the EOS 5D. The app doesn't put other .fir files on a card: they could change the camera's firmware")
                state.update { it.copy(message = "The installer is on this phone, and is the right one") }; return@shelve
            }
            val had = takeInstaller(parcel); val x = library.inspect(parcel, name)
            log("arrived", "$name: ${x.javaClass.simpleName}")
            if (had && (x is Incoming.No || (x as? Incoming.Build)?.pack?.filmback == false)) { parcel.delete(); state.update { it.copy(message = "Magic Lantern's installer for the EOS 5D is on this phone now") }; return@shelve }
            show(x, name)
            // what is there already is only replaced after both were shown
            if (into == CARD && x is Incoming.Module) scope.launch { if (version(x.name)?.size == 0L) keep(null, CARD) }
        }
    }
    private fun show(x: Incoming, name: String) {
            came = x
            state.update { it.copy(arrival = when (x) {
                is Incoming.Build -> Arrival(x.name, Arrival.Kind.BUILD, x.pack, x.kit.modules.size, have = x.pack != null && library.find(x.pack!!.id) != null)
                is Incoming.Bundle -> Arrival(x.name, Arrival.Kind.BUNDLE, camera = x.camera, build = x.build)
                is Incoming.Module -> Arrival(x.name, Arrival.Kind.MODULE, version = Version(x.data.size.toLong(), Manifest.sum(x.data).crc, Notes.of(x.data).line))
                is Incoming.Films -> Arrival("Filmback's films", Arrival.Kind.FILMS, camera = x.camera, build = x.version, modules = Films.count(x.kit))
                is Incoming.No -> Arrival(name, Arrival.Kind.NO, why = x.why)
            }) }
    }
    private fun open(u: Uri) = try { context.contentResolver.openInputStream(u) } catch (e: SecurityException) { null } ?: throw IOException("the file can't be opened")
    private fun bytes(u: Uri) = open(u).use { i -> val o = java.io.ByteArrayOutputStream(); val b = ByteArray(1 shl 16); while (true) { val k = i.read(b); if (k < 0) break; o.write(b, 0, k); if (o.size() > 20_000_000) throw IllegalArgumentException("That file is too large") }; o.toByteArray() }

    override fun keep(c: CameraModel?, into: String?) {
        val x = came ?: return
        if (x is Incoming.Module && into == CARD) {
            if (state.value.card == null) { state.update { it.copy(message = "Put the card in the reader first") }; return }
            if (state.value.busy != null) { state.update { it.copy(message = "Wait until the card is ready") }; return }
            discard(); addModule(x.name, x.data); return
        }
        shelve("Keeping it on this phone") {
            when (x) {
                is Incoming.Build -> made(library.add(parcel, x, c))
                is Incoming.Bundle -> made(library.take(parcel, File(context.cacheDir, "build.bin")))
                is Incoming.Module -> library.addFile(into ?: throw IllegalArgumentException("Choose a setup first"), x.name + ".mo", x.data)
                is Incoming.No, is Incoming.Films -> {}
            }
            discard()
        }
    }
    override fun newsSeen() { prefs.edit().putString("news", NEWS).apply(); state.update { it.copy(news = false) } }
    override fun discard() { came = null; parcel.delete(); state.update { it.copy(arrival = null) } }
    override fun bundle(from: String, name: String) = shelve("Making the setup") { made(library.copy(from, name)) }
    override fun rename(id: String, name: String) = shelve("Renaming") { library.rename(id, name) }
    override fun delete(id: String) = shelve("Deleting") { library.delete(id); state.update { it.copy(pick = it.pick?.takeIf { p -> library.find(p) != null || p == NONE }) } }
    override fun moduleIn(id: String, module: String, on: Boolean) = shelve("Switching") { library.switch(id, module, on) }
    override fun dropFile(id: String, path: String) = shelve("Removing") { library.dropFile(id, path) }

    private var outgoing: File? = null
    override fun share(id: String, settings: Boolean, toFile: Boolean) {
        val p = state.value.packs?.firstOrNull { it.id == id } ?: return
        shelve("Packing ${p.name}") {
            val dir = File(context.cacheDir, "shared").apply { deleteRecursively(); mkdirs() }
            val f = File(dir, p.name.map { if (it.isLetterOrDigit() || it in " ._-") it else '-' }.joinToString("").trim().removeSuffix(".zip").ifEmpty { "Magic Lantern" } + ".zip")
            f.outputStream().use { library.export(id, it, settings) }
            scope.launch { if (toFile) { outgoing = f; screen?.makeFile(f.name) } else share(f, p.name, "application/zip") }
        }
    }
    /** Where [share] was told to put its file. */
    fun saveTo(u: Uri?) {
        val f = outgoing ?: run { if (u != null) state.update { it.copy(message = "The file is empty. Save it again") }; return }; outgoing = null
        if (u != null) shelve("Saving") { (context.contentResolver.openOutputStream(u, "wt") ?: throw IOException("the place can't be written to")).use { o -> f.inputStream().use { it.copyTo(o) } }; state.update { it.copy(message = "Saved") } }
    }

    // ---- help

    override fun detailed(on: Boolean) { record.detailed = on; state.update { it.copy(detailed = on) } }

    private fun share(f: File, title: String, type: String = "text/plain") {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", f)
        val send = Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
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

    override fun seen() = state.update { it.copy(message = null, done = null, changed = emptyList()) }
    override fun link(url: String) { screen?.open(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }

    private fun updated() = try { context.packageManager.getPackageInfo(context.packageName, 0).let { it.lastUpdateTime > it.firstInstallTime } } catch (_: Exception) { false }

    companion object {
        /** The version that [ui.NewsPage] is about. Raise it with the page. */
        private const val NEWS = "2.0"
        /** So many cards can get back what was on them before. */
        private const val CARDS = 8
        /** The sum of Magic Lantern's installer for the first 5D, as Filmback-5DC's docs/install.md has it. */
        private const val INSTALLER = "045f1f183d732741122aae70be5a6be6afcce854eb526fcc79bb64e0232da847"
        /** The only one that is in the app: files without a program in them, for the practice card. */
        val PRACTICE = listOf(Library.Built("practice", "", "Magic Lantern", "practice", "practice"))
    }
}
