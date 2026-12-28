package com.au12.mlm

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.net.Uri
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
    private var checkup: Checkup? = null
    private var asked: Camera? = null
    /** The files as they are now: as repaired in memory, or as read again after a change. */
    private var now: Volume? = null
    @Volatile private var stopped = false
    /** Asks the screen for something only an activity can do. */
    var screen: Screen? = null
    interface Screen { fun pickModule(); fun pickZip(); fun open(i: Intent); fun askForNotes() }

    init {
        state.update { it.copy(possible = ports.possible, detailed = record.detailed,
            load = Load.entries.firstOrNull { l -> l.name == prefs.getString("load", null) } ?: Load.FILMBACK, ownName = prefs.getString("own", null)) }
        ports.listen({ d, here -> if (here) plugged(d, false) else unplugged(d) }, { d -> if (ports.allowed(d)) plugged(d, false) else if (pipe == null) state.update { it.copy(reader = ReaderState.REFUSED) } })
        ports.find()?.let { plugged(it, true) }
        scope.launch { while (true) { delay(if (state.value.reader == ReaderState.EMPTY) 600 else 2000); watch() } }
    }

    private fun log(what: String, text: String) = record.add(what, text)

    // ---- the reader

    /** Android asks by itself when a reader is plugged in, and then opens the app with it. The app only [ask]s for one that was there before. */
    private fun plugged(d: Port, ask: Boolean) {
        if (state.value.practice || pipe != null) return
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
                    val r = Reader(p) { m -> log("reader", m) }
                    pipe = p; reader = r; port = d; away = false
                    val name = r.name()
                    log("reader", "$name, ${d.about}, ${r.slots} slots")
                    state.update { it.copy(reader = ReaderState.EMPTY, readerName = name, released = false, trouble = null) }
                } catch (e: IOException) { log("reader", "$e"); gone() }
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
        away = true
        if (!state.value.practice) scope.launch { withContext(work) { gone() } }
    }
    /** The reader is out, whatever its pipe still says. */
    @Volatile private var away = false
    private val there get() = !away && pipe?.alive == true

    private fun gone() {
        pipe?.let { ports.close(it) }; pipe = null; reader = null; port = null; card = null; checkup = null; now = null; stopped = true
        state.update { it.copy(reader = ReaderState.NONE, readerName = "", card = null, busy = null, photos = null, modules = null, rescued = null, trouble = null, done = null, unfinished = false, undo = null, released = false) }
    }

    /** Has a card been put in, or taken out? */
    private suspend fun watch() {
        val s = state.value
        if (s.practice || s.busy != null || reader == null) return
        withContext(work) {
            val r = reader ?: return@withContext
            try {
                if (card == null) {
                    for (slot in 0 until r.slots) if (r.ready(slot)) {
                        val c = r.card(slot)
                        log("card", "slot $slot, ${c.sectors} sectors${if (c.locked) ", locked" else ""}")
                        disk = c; card = Cache(c)
                        state.update { it.copy(reader = ReaderState.CARD) }
                        return@withContext
                    }
                } else if ((0 until r.slots).none { r.ready(it) } || disk?.gone == true) out()
            } catch (e: CardGone) { if (!there) gone() else out() } catch (e: IOException) {
                log("card", "$e"); state.update { it.copy(trouble = e.message) }
            }
        }
        if (state.value.reader == ReaderState.CARD && state.value.card == null && state.value.trouble == null && !state.value.released) look()
    }

    private fun out() {
        log("card", "taken out")
        card = null; checkup = null; now = null
        state.update { it.copy(reader = ReaderState.EMPTY, card = null, photos = null, modules = null, rescued = null, trouble = null, done = null, unfinished = false, undo = null, released = false) }
    }

    // ---- work

    /** Runs [what] on the card's thread, with a sign that something is going on. */
    private fun job(title: String, writing: Boolean = false, what: suspend () -> Unit) {
        if (state.value.busy != null) return
        stopped = false
        state.update { it.copy(busy = Busy(title, writing = writing), released = false, trouble = null, done = null, message = null) }
        val real = !state.value.practice
        if (real) screen?.askForNotes()
        if (real) WorkService.start(context, title)
        val t = SystemClock.elapsedRealtime()
        scope.launch {
            try { withContext(work) { what() }; log("done", "$title, ${SystemClock.elapsedRealtime() - t} ms") }
            catch (e: CardGone) {
                log("gone", "$title: $e")
                if (!there) gone() else out()
                state.update { it.copy(message = if (writing) "The card went away while it was being written. Put it back in: the app remembers where it was" else "The card went away") }
            }
            catch (e: IOException) { log("failed", "$title: ${e.stackTraceToString().take(1500)}"); state.update { it.copy(trouble = e.message ?: "The card could not be read") } }
            catch (e: RuntimeException) { log("failed", "$title: ${e.stackTraceToString().take(3000)}"); state.update { it.copy(trouble = "Something in the app went wrong. The card was not changed. Please send a report") } }
            catch (e: OutOfMemoryError) { log("failed", "$title: out of memory"); state.update { it.copy(trouble = "The phone has too little memory free for this") } }
            state.update { it.copy(busy = null) }
            record.save()
            if (real) WorkService.stop(context)
        }
    }

    private fun step(text: String) { log("step", text); state.update { it.copy(busy = it.busy?.copy(step = text, progress = null)) } }
    private var shown = 0L
    private fun progress(p: Float) {
        val now = SystemClock.elapsedRealtime()
        if (now - shown < 40 && p < 1f) return
        shown = now
        state.update { it.copy(busy = it.busy?.copy(progress = p.coerceIn(0f, 1f))) }
        if (!state.value.practice) WorkService.progress(context, p)
    }

    // ---- looking

    private val kits = HashMap<String, Kit>()
    private fun kit(c: Camera): Kit? {
        val load = state.value.load
        if (load == Load.NOTHING) return null
        if (load == Load.OWN && ownFile.exists()) return Kit.read("own", state.value.ownName ?: "Your own", c.title, ownFile.inputStream())
        val k = kits.getOrPut(c.id) { Kit.read(c.id, "Filmback", c.title, context.assets.open(c.zip)) }
        return if (load == Load.LANTERN && k.hasMl) k.mlOnly() else k
    }

    private fun cameraFor(model: String?, v: Volume): Camera? = asked
        ?: Camera.entries.firstOrNull { c -> c.models.any { it.equals(model, true) } }
        ?: when {
            v.find("ML/modules/R_180.sym") != null -> Camera.EOS_R
            v.find("FILMBACK/FILMBACK.BIN") != null -> Camera.EOS_5D
            model != null -> null
            else -> Camera.entries.firstOrNull { it.id == prefs.getString("camera", null) }
        }

    override fun look() = job("Looking at the card") { examine() }

    private fun examine() {
        val c = card ?: throw CardGone()
        c.drop()
        // Was something cut off on this card?
        val open = files().filter { it.state == Journal.State.WRITING && it.sectors == c.sectors }
        if (open.any { it.match(c) != Journal.Match.OTHER }) {
            log("journal", "a job was cut off")
            state.update { it.copy(unfinished = true, card = CardInfo(c.sectors, "?", 0, 0, 0, 0, 0, null, c.locked, emptyList(), false, true, true)) }
            return
        }
        var cam: Camera? = null
        val up = Checkup(c, { model, v -> cameraFor(model, v).also { cam = it }?.let { kit(it) } }, ::step)
        checkup = up
        val v = up.volume
        now = v
        face = face(c, v)
        val was = Opening(Overlay(c)).volume // as it is on the card now
        val info = if (v == null) CardInfo(c.sectors, "", 0, 0, 0, 0, 0, null, c.locked, up.findings, false, false, false, up.opening.adopted, up.opening.empty)
        else CardInfo(c.sectors, v.kind, v.start, v.clusterBytes, v.freeClusters().toLong() * v.clusterBytes, up.photos, up.files, up.camera, c.locked, up.findings,
            was != null && Flags.read(was) == Flags.State.START,
            was?.let { it.find("autoexec.bin") != null || it.find("ML") != null || it.find("FILMBACK") != null } ?: false,
            was?.find("FILMBACK") != null,
            report = v.find("FILMBACK/REPORT.TXT") != null, firmware = firmware(v))
        for (f in up.findings) log("found", "[${f.weight}] ${f.id}: ${f.what}${if (f.detail.isEmpty()) "" else " (${f.detail})"}")
        log("card", "${info.kind.ifEmpty { "unreadable" }}, ${info.photos} photos, ${up.changes.sumOf { it.count }} sectors to change, for ${cam?.title}")
        state.update { it.copy(card = info, camera = cam, unfinished = false, photos = null, modules = null, undo = undoable()?.label?.substringAfter('|')) }
    }

    private fun firmware(v: Volume): String? = v.find("CAM_INFO.XML")?.let { n ->
        val t = v.bytes(n, 0, 200_000).let { it.text(0, it.size) }
        when { "7.3.9" in t -> "1.8.0, build 7.3.9"; "7.4.0" in t -> "1.8.0, build 7.4.0"; else -> Regex("<FirmwareVer[^>]*>([^<]{1,40})<").find(t)?.groupValues?.get(1) ?: "unknown" }
    }

    override fun camera(c: Camera) { asked = c; prefs.edit().putString("camera", c.id).apply(); look() }
    override fun load(l: Load) { state.update { it.copy(load = l) }; prefs.edit().putString("load", l.name).apply(); if (card != null) look() }

    // ---- changing

    private fun files() = journals.listFiles { f -> f.name.endsWith(".mlm") }.orEmpty().sortedByDescending { it.name }.mapNotNull { Journal.read(it) }
    /** Tells cards apart, without writing down their serial number. */
    private fun id(c: Blocks, v: Volume?): String = "%08x".format(("${c.sectors}/${v?.serial}").hashCode())
    private fun undoable(): Journal? { val c = card ?: return null; val i = id(c, checkup?.volume); return files().firstOrNull { it.label.startsWith("$i|") }?.takeIf { it.state == Journal.State.DONE } }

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
        if (journals.usableSpace < need) throw IOException("The phone needs ${need / 1_000_000} MB of free space for a safety copy first")
        step("Keeping a safety copy on the phone")
        val j = Journal.plan(c, changes, v?.heap ?: 0, "${id(c, v)}|$title", f)
        step("Writing, and reading it back")
        log("write", "$title: ${changes.size} pieces, ${changes.sumOf { it.count }} sectors")
        j.write(c, { c.drop() }, ::progress)
        for (old in journals.listFiles().orEmpty().sortedByDescending { it.name }.drop(4)) if (Journal.read(old)?.state != Journal.State.WRITING) old.delete()
    }

    override fun fix() {
        val before = state.value.card ?: return
        job(if (before.fresh) "Setting up the card" else "Repairing the card", writing = true) {
            val up = checkup ?: throw CardGone()
            commit(up.overlay, up.volume, if (before.fresh) "setting up the card" else "repairing the card")
            step("Checking once more")
            examine()
            val now = state.value.card
            state.update { it.copy(done = if (now?.good == true) (if (before.fresh) "Ready for your camera" else "All fixed") else null, fixedNow = before.findings.filter { it.fixed }) }
        }
    }

    override fun finish(rest: Boolean) = job(if (rest) "Finishing what was cut off" else "Taking it back", writing = true) {
        val c = card ?: throw CardGone()
        for (j in files().filter { it.state == Journal.State.WRITING }) when (j.match(c)) {
            Journal.Match.OTHER -> {}
            else -> if (rest) j.write(c, { c.drop() }, ::progress) else j.undo(c, { c.drop() }, ::progress)
        }
        examine()
        if (state.value.card?.good == true) state.update { it.copy(done = "All there again") }
    }

    override fun undo() = job("Taking back the last change", writing = true) {
        val c = card ?: throw CardGone()
        val j = undoable() ?: return@job
        if (j.match(c) != Journal.Match.ALL_NEW) throw CardError("The camera has written to the card since then, so the last change can't be taken back any more")
        j.undo(c, { c.drop() }, ::progress)
        examine()
        state.update { it.copy(message = "The card is as it was before") }
    }

    /** A change to a card that is in order. */
    private fun change(title: String, label: String, after: () -> Unit = {}, what: (Volume) -> Unit) {
        val s = state.value.card ?: return
        if (!s.sound) { state.update { it.copy(message = "Fix the card first") }; return }
        job(title, writing = true) {
            val c = card ?: throw CardGone()
            val o = Overlay(c)
            val v = Opening(o).volume ?: throw CardError("The card can't be read")
            what(v); v.finish()
            commit(o, v, label)
            face = face(c, v)
            now = Opening(Overlay(c)).volume
            after()
        }
    }

    override fun starts(on: Boolean) = change(if (on) "Marking the card" else "Taking the mark away", if (on) "marking the card" else "taking the mark away", { examine() }) {
        Flags.write(it, if (on) Flags.State.START else Flags.State.NONE)
    }

    override fun newCamera(what: String) {
        val c = state.value.card ?: return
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
        job("Letting go of the card") {
card?.flush(); checkup = null; now = null
            state.update { it.copy(card = null, photos = null, modules = null, rescued = null, undo = null, released = true) }
        }
    }

    override fun practice(on: Boolean) {
        asked = null
        if (on) {
            state.update { it.copy(practice = true, reader = ReaderState.CARD, readerName = "Practice", card = null, released = false, message = null) }
            job("Making a practice card") {
                pipe?.let { ports.close(it) }; pipe = null; reader = null; port = null
                card = Cache(Practice.card(kits.getOrPut("eosr") { Kit.read("eosr", "Filmback", "EOS R", context.assets.open("eosr.zip")) }, true))
                state.update { it.copy(busy = it.busy?.copy(title = "Looking at the card")) }
                examine()
            }
        } else {
            card = null; checkup = null; now = null
            state.update { UiState(possible = it.possible, load = it.load, ownName = it.ownName, detailed = it.detailed) }
            ports.find()?.let { plugged(it, true) }
        }
    }

    // ---- photos

    private val copied = File(context.filesDir, "copied.txt")
    private fun key(p: PhotoItem) = "${p.name}:${p.size}:${p.time}"

    override fun openPhotos() {
        if (state.value.photos != null || state.value.busy != null) return
        job("Looking for photos") {
            val v = now ?: throw CardError("The card can't be read")
            val had = if (copied.exists()) copied.readLines().toHashSet() else HashSet()
            val out = ArrayList<PhotoItem>()
            fun walk(d: Node, deep: Int) {
                for (n in v.list(d).nodes) if (n.dir) { if (deep < 8 && !n.path.equals("ML", true)) walk(n, deep + 1) }
                else if (Photos.isPhoto(n.name) && n.size > 0) out += PhotoItem(n.path, n.size, Volume.fromDos(n.time)).let { it.copy(copied = key(it) in had) }
            }
            walk(v.root, 0)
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
            val total = all.sumOf { it.size }.toFloat(); var done = 0L; var worn = 0; var n = 0; var down = 0
            val v = now
            for (p in all) {
                if (stopped) break
                step("${n + 1} of ${all.size}: ${p.name}")
                progress(done / total)
                v?.soft = true; v?.bad?.clear()
                try {
                    val (src, size) = source(p.path) ?: continue
                    val shown = Gallery.save(context, p.name, p.time) { out ->
                        var a = 0L
                        while (a < size) {
                            if (stopped) throw Stopped()
                            val b = src.get(a, minOf(1 shl 20, (size - a).toInt()))
                            if (b.isEmpty()) break
                            out.write(b); a += b.size; done += b.size; progress(done / total)
                        }
                    }
                    if (!shown) down++
                    if (v != null && v.bad.isNotEmpty()) { worn++; log("photo", "${p.name}: ${v.bad.size} sectors can't be read") }
                    n++
                    copied.appendText(key(p) + "\n")
                    state.update { st -> st.copy(photos = st.photos?.map { if (it.path == p.path) it.copy(copied = true) else it }, rescued = st.rescued?.map { if (it.path == p.path) it.copy(copied = true) else it }) }
                } catch (_: Stopped) { break } finally { v?.soft = false }
            }
            val place = "“${Gallery.ALBUM}”"
            val where = when (down) { 0 -> "In the gallery, album $place"; n -> "In the downloads, folder $place"; else -> "In the gallery, album $place, and $down raws in the downloads, folder $place" }
            state.update { it.copy(message = (if (n == 1) "1 photo is on the phone. " else "$n photos are on the phone. ") + where + if (worn > 0) ". Parts of $worn of them can't be read on the card" else "") }
        }
    }
    private class Stopped : IOException()
    override fun stop() { stopped = true }

    override fun rescue() = job("Searching the whole card") {
        val c = card ?: throw CardGone()
        val r = Rescue(c)
        val out = ArrayList<PhotoItem>()
        state.update { it.copy(rescued = emptyList()) }
        r.search(found = { h ->
            out += PhotoItem("@${h.at}/FOUND_%04d.${h.ending}".format(out.size + 1), h.size, 0)
            state.update { it.copy(rescued = out.toList(), busy = it.busy?.copy(step = if (out.size == 1) "1 photo found" else "${out.size} photos found")) }
        }, progress = ::progress, stop = { stopped })
        log("rescue", "${out.size} photos found")
    }

    // ---- modules

    private fun readModules() {
        val c = card ?: throw CardGone()
        val v = Opening(Overlay(c)).volume ?: return
        state.update { it.copy(modules = Modules(v).list().map { m -> ModuleItem(m.name, m.on, m.size, m.fits, m.missing) }) }
    }
    override fun openModules() { if (state.value.modules == null) job("Reading the modules") { readModules() } }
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

    override fun shareReport() {
        scope.launch {
            val f = withContext(work) { record.save(); record.report(state.value) { lba, n -> try { card?.read(lba, n) } catch (_: IOException) { null } } }
            share(f, "Report")
        }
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
