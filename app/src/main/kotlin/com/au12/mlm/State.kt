package com.au12.mlm

import com.au12.mlm.core.CameraModel
import com.au12.mlm.core.CardFile
import com.au12.mlm.core.Compare
import com.au12.mlm.core.Film
import com.au12.mlm.core.Hunt
import com.au12.mlm.core.Kept
import com.au12.mlm.core.Probe
import com.au12.mlm.core.Inside
import com.au12.mlm.core.StartStep
import com.au12.mlm.core.Finding
import com.au12.mlm.core.Pack
import com.au12.mlm.core.Photos
import com.au12.mlm.core.Trace
import com.au12.mlm.core.Weight
import com.au12.mlm.core.Wish

enum class ReaderState { NONE, ASKING, REFUSED, STUCK, EMPTY, CARD }

/** What is on the card, as far as Magic Lantern goes. [id]: the pack in the library that it came from, if the app put it there. */
data class OnIt(val id: String?, val name: String, val modules: Int, val on: Int)

/** What is known about a card. [checked]: its lists were gone through, not only read. */
data class CardInfo(
    val sectors: Long,
    val kind: String,
    val start: Long,
    val clusterBytes: Int,
    val free: Long,
    val photos: Int,
    val files: Int,
    val model: String?,
    val locked: Boolean,
    val findings: List<Finding>,
    val starts: Boolean,
    /** Something that a camera can start is on it, whole or not. */
    val lantern: Boolean,
    val filmback: Boolean,
    val adopted: Boolean = false,
    val empty: Boolean = false,
    val report: Boolean = false,
    /** The version of its Filmback, if it says so. */
    val release: String? = null,
    /** From CAM_INFO.XML, which a camera writes when it is asked to. */
    val firmware: String? = null,
    /** A part of the card's lists can't be read: nothing may be written to it. */
    val incomplete: Boolean = false,
    val strange: Boolean = false,
    /** Nothing can be repaired before the space without a file has been searched. */
    val needsSearch: Boolean = false,
    /** Bytes that belong to no file and weren't searched. */
    val unseen: Long = 0,
    /** Bytes that are marked as used, but where nothing was found. */
    val spare: Long = 0,
    /** Empty folders that a phone has left. */
    val leftovers: Int = 0,
    /** Lost photos and folders that were found, and how large they are. */
    val lost: Int = 0,
    val lostBytes: Long = 0,
    val lostFolders: Int = 0,
    /** Photos in the free space: deleted, or from before the card was formatted. At least so many. */
    val older: Int = 0,
    /** What would be written, as it is planned now. */
    val plan: Plan = Plan(),
    val installed: OnIt? = null,
    /** The camera of the newest photo, if it isn't the one that something was picked for. */
    val otherCamera: String? = null,
    /** Why what was picked can't run in this camera. Then it isn't installed. */
    val refused: String? = null,
    val checked: Boolean = false,
    /** Files for the camera's firmware menu that aren't Magic Lantern's. With one of them, that menu may change the camera's firmware. */
    val strangers: List<String> = emptyList(),
    /** What a build that the app doesn't know says about itself. */
    val says: String? = null,
    /** Files that nobody copies by himself: no photos, and not a camera's or Magic Lantern's. */
    val loose: List<String> = emptyList(),
    /** Magic Lantern's installer for the first 5D is on it. */
    val installer: Boolean = false,
    /** A script for the EOS R that the app has put there. */
    val script: com.au12.mlm.core.Scripts.Job? = null,
    /** A part of its folders can't be read: there may be more photos than those that are shown. */
    val hidden: Boolean = false,
    /** Modules of somebody's own that are on, and that wouldn't load with what is planned: they stay, but are switched off. */
    val clash: List<String> = emptyList(),
) {
    val bytes get() = sectors * 512
    val readable get() = kind.isNotEmpty()
    /** Only Magic Lantern is missing: nothing is broken. */
    val fresh get() = readable && !lantern && !starts && !incomplete && !needsSearch && findings.filter { it.weight != Weight.SMALL }.all { it.id in SETUP }
    /** Everything is in order, only the boot flag is missing: somebody turned it off, or a phone or a computer did. */
    /** No photo in a folder, but photos in the free space. */
    val formatted get() = readable && !incomplete && !needsSearch && photos == 0 && older > 0
    val off get() = readable && lantern && !starts
    /** Nothing is wrong with the card itself. */
    val sound get() = readable && !incomplete && !needsSearch && issues.all { it.id in SETUP }
    val issues get() = findings.filter { it.weight != Weight.SMALL }
    val fixable get() = findings.any { it.fixed } && !incomplete && !needsSearch
    val good get() = readable && !incomplete && !needsSearch && issues.isEmpty()
    companion object { val SETUP = setOf("autoexec", "ml-missing", "fb-missing", "flags", "full", "swap") }
}

/** What would be written: how much, in how many places, and how much of it is what. */
data class Plan(val sectors: Int = 0, val places: Int = 0, val lists: Int = 0)

/** The parts of a repair that can be left out one by one. The rest hangs together. */
enum class Part { FILES, RESTORE, RELEASE, PHONE, INSTALL, FLAG;
    companion object {
        fun of(f: Finding) = when (f.id) {
            "lost", "lost-folder", "phone-photos" -> RESTORE; "release" -> RELEASE; "phone" -> PHONE
            "autoexec", "ml-missing", "ml-other", "fb-missing", "fb-other", "stray", "full", "swap", "ml-own" -> INSTALL; "flags" -> FLAG; else -> FILES
        }
    }
}

/** What the reader says before anything on the card was looked at. */
data class Disk(val sectors: Long, val locked: Boolean) { val bytes get() = sectors * 512 }

/** [quiet]: something short that the page itself shows. */
data class Busy(val title: String, val progress: Float? = null, val writing: Boolean = false, val step: String = "", val quiet: Boolean = false, val stopping: Boolean = false)

/** What a job is at, right now. Asked for ten times a second while one is shown. */
data class Pulse(val step: String, val elapsed: Long, val left: Long?, val progress: Float?, val commands: Long, /** The command without an answer, and for how long. */ val waiting: String?, val since: Long, /** How long the phone has been working by itself. */ val thinking: Long)

/** [copied]: a copy that was compared is on the phone, now. [sure]: the card was read a second time for it. [hurt]: why no whole copy was possible, just now. */
data class PhotoItem(val path: String, val size: Long, val time: Long, val copied: Boolean = false, val sure: Boolean = false, val hurt: String? = null) { val name get() = path.substringAfterLast('/'); val key get() = "$name:$size:$time" }

/** What somebody counts as one: a photo, a raw with its JPG, or a clip with all its parts. */
class Shot(val files: List<PhotoItem>) {
    val path get() = files[0].path; val name get() = files[0].name; val time get() = files[0].time
    val size = files.sumOf { it.size }; val copied = files.all { it.copied }; val sure = files.all { it.sure }; val hurt = files.firstNotNullOfOrNull { it.hurt }
    val clip = files.any { Photos.isClip(it.name) && !it.name.endsWith(".lrv", true) }
    /** Reading it twice takes minutes. */
    val large get() = clip && size >= LARGE
    val kinds get() = files.map { it.name.substringAfterLast('.').uppercase() }.let { k -> if (clip) k.first() + if (k.size > 1) ", ${k.size} parts" else "" else k.sortedBy { it != "CR3" && it != "CR2" }.joinToString(" + ") }
    companion object { const val LARGE = 1_000_000_000L }
}
/** All photos and clips of a card, the newest first. */
class Roll private constructor(files: List<PhotoItem>) {
    val shots: List<Shot> = files.associateBy { it.path }.let { by -> Photos.shots(by.keys).map { l -> Shot(l.map(by::getValue)) } }.sortedByDescending { it.time }
    val new = shots.filter { !it.copied }
    /** Copied, compared, and read twice from the card. Only then may the card be formatted. */
    val safe = shots.all { it.sure }
    val hurt = shots.filter { it.hurt != null && !it.copied }
    companion object {
        private var last: Pair<List<PhotoItem>, Roll>? = null
        fun of(l: List<PhotoItem>): Roll = last?.takeIf { it.first === l }?.second ?: Roll(l).also { last = l to it }
        fun count(l: List<Shot>): String { val c = l.count { it.clip }; val p = l.size - c; return listOfNotNull(if (p > 0 || c == 0) "%,d photo%s".format(p, if (p == 1) "" else "s") else null, if (c > 0) "%,d clip%s".format(c, if (c == 1) "" else "s") else null).joinToString(" and ") }
    }
}
/** A photo that isn't whole on the phone, and why. [kept]: what could be read of it is there, apart from the others. */
data class Hurt(val name: String, val why: String, val kept: Boolean, /** Of the shot, to try it again. */ val path: String = "")
/** A copy to the phone, while it runs and as it ended. Counted in shots. */
data class Haul(val total: Int, val bytes: Long, val done: Int = 0, val safe: Int = 0, /** They were there already, and are the same. */ val had: Int = 0, val hurt: List<Hurt> = emptyList(), val now: String = "",
    val over: Boolean = false, val stopped: Boolean = false, /** The reader or the card went away. */ val lost: Boolean = false, /** Why the phone takes no more. */ val halt: String? = null,
    /** Not in the gallery, but in the downloads. */ val aside: Int = 0, /** Large clips that were read only once. */ val once: Int = 0, /** Files that are still to be copied, as [PhotoItem.key]. */ val rest: Set<String> = emptySet(), /** The last one that was kept, to show it. */ val last: String? = null, /** A search has found them, and the card's folders may not know them. */ val found: Boolean = false) {
    val whole get() = over && !stopped && !lost && halt == null && hurt.isEmpty()
}

/** The way from a camera to Magic Lantern's menu on its screen. [ran]: it has run in this camera before. Null: nobody has said. */
data class Guide(val camera: String? = null, val ran: Ran? = null, val at: Stop = Stop.CAMERA, val pack: String? = null, /** EOS R: how far the scripts are. */ val script: Int = 0, /** What somebody has read in the camera. */ val firmware: String? = null) {
    enum class Ran { YES, NO, UNSURE }
    enum class Stop(val title: String) { CAMERA("Your camera"), FIRMWARE("Its firmware"), BUILD("The build"), CARD("The card"), SCRIPT("The camera's boot flag"), PLAN("Look, then install"), START("In the camera") }
    /** The stops on this way, in order. */
    val stops get() = Stop.entries.filter { it != Stop.SCRIPT || camera == "R" && ran != Ran.YES }
    val number get() = stops.indexOf(at) + 1
    fun text() = listOf(camera.orEmpty(), ran?.name.orEmpty(), at.name, pack.orEmpty(), "$script", firmware.orEmpty()).joinToString(";")
    companion object { fun read(t: String?): Guide? = try { t?.split(';')?.let { Guide(it[0].ifEmpty { null }, it[1].ifEmpty { null }?.let(Ran::valueOf), Stop.valueOf(it[2]), it[3].ifEmpty { null }, it[4].toInt(), it.getOrNull(5)?.ifEmpty { null }) } } catch (_: RuntimeException) { null } }
}

data class ModuleItem(val name: String, val on: Boolean, val size: Long, val fits: Boolean, val missing: List<String>)

/** How the card is doing. */
enum class Mood { UNKNOWN, CHECKING, READY, PROBLEMS, WRITING, VERIFIED, UNREADABLE }

data class UiState(
    val reader: ReaderState = ReaderState.NONE,
    val readerName: String = "",
    val possible: Boolean = true,
    val practice: Boolean = false,
    /** The card in the reader. It is there before anything on it was read. */
    val disk: Disk? = null,
    /** What was seen on it at first sight. Null: it is still being looked at. */
    val card: CardInfo? = null,
    /** What a thorough look has found, for a plan or a repair. Only when somebody has asked for one. */
    val check: CardInfo? = null,
    /** Something was written to this card since it went in. */
    val written: Boolean = false,
    val busy: Busy? = null,
    /** The camera that the card is for: found out, or said. */
    val camera: CameraModel? = null,
    /** The camera that somebody has chosen as theirs. It is kept, and a card that says something else goes before it. */
    val mine: CameraModel? = null,
    /** All builds and bundles. Null: they are still being looked at. */
    val packs: List<Pack>? = null,
    /** What the plan compares the card with, and puts on it. */
    val pack: Pack? = null,
    /** What was picked for this card by hand: the id of a pack, or [NONE]. Null: what is on it already, or what this camera had before. */
    val pick: String? = null,
    /** A file that came from outside, looked at but not kept. */
    val arrival: Arrival? = null,
    /** Cameras that have run Magic Lantern from a card before, so that they don't need to be told again. */
    val ran: Set<String> = emptySet(),
    /** Magic Lantern was just put on the card with [fix], for the first time or in place of another one. */
    val justSet: Boolean = false,
    /** What the look into "it doesn't start" has found. */
    val start: List<StartStep>? = null,
    /** Magic Lantern's settings, kept on this phone. */
    val backups: List<Backup> = emptyList(),
    /** Modules that [Actions.safe] has switched off on this card, to switch them on again. */
    val resting: Set<String> = emptySet(),
    /** The bundle or build that was just made, to open it. */
    val made: String? = null,
    /** This is a new version for somebody who had an older one. */
    val news: Boolean = false,
    /** The library works on something. */
    val shelving: String? = null,
    /** What is to be done about the card, as far as it can be chosen. */
    val wish: Wish = Wish(phone = false),
    /** Films on this card that are neither in what is planned nor in the app, by their file names. */
    val ownFilms: Map<String, String> = emptyMap(),
    /** For a card without Magic Lantern: what was on this camera's card the last time. */
    val again: Pack? = null,
    /** What was on this card before the last change of the build. */
    val before: Pack? = null,
    val guide: Guide? = null,
    val haul: Haul? = null,
    /** Large clips are read from the card a second time as well. */
    val twice: Boolean = true,
    /** Bytes that the phone has room for. */
    val room: Long = Long.MAX_VALUE,
    /** Magic Lantern's installer for the first 5D is on this phone. */
    val installer: Boolean = false,
    /** Bytes that the last copy has read in a second. */
    val speed: Long = 30_000_000,
    /** Lines in the log of the last job. */
    val logged: Int = 0,
    val battery: Int = 100,
    /** Android has a card or a disk open itself. */
    val mounted: Boolean = false,
    /** What was just finished. */
    val done: String? = null,
    /** After an install, in a few lines: what is new, what went, what stayed. */
    val changed: List<String> = emptyList(),
    val fixedNow: List<Finding> = emptyList(),
    val trouble: String? = null,
    /** A job that was cut off on this card. */
    val unfinished: Boolean = false,
    val undo: String? = null,
    /** When that was. */
    val undone: Long = 0,
    /** Setups of other cards of this camera that wait to go back on, after [again]. */
    val others: List<Pack> = emptyList(),
    val photos: List<PhotoItem>? = null,
    val modules: List<ModuleItem>? = null,
    val rescued: List<PhotoItem>? = null,
    /** What a search has found, but the card's folders have as well. */
    val known: Int = 0,
    /** Why what is on the card now can't be kept on the phone. It is only replaced if somebody says so. */
    val unkept: String? = null,
    /** The card went away while the app was writing to it. */
    val torn: Boolean = false,
    val message: String? = null,
    val detailed: Boolean = false,
    /** A search for the module that makes trouble, begun on this card. */
    val hunt: Hunt? = null,
    /** Modules that made room for another version. */
    val kept: List<Kept.One> = emptyList(),
    /** Logs kept on this phone, to compare others with them. */
    val sets: List<Backup> = emptyList(),
    val test: CardTest? = null,
    /** A download from GitHub is under way. */
    val fetching: Fetching? = null,
    /** Why the last download came to nothing. It stays on the page until the next one. */
    val unfetched: String? = null,
    val shelf: Shelf? = null,
    /** The film that was just made, by its file. */
    val developed: Fresh? = null,
) {
    /** Null: not known yet. */
    val roll get() = photos?.let(Roll::of)
    /** The plan is for what goes on the card, and not a repair. */
    val planning get() = pick != null && pick != NONE
    /** Films are only spoken of if they can be of use: this card has Filmback, or it is there for the camera that was chosen. */
    val filmy get() = card?.filmback == true || (mine?.id in FILMY && (card == null || card.lantern.not() || camera?.id == mine?.id))
    /** The card's camera, if it may be called by its name: no camera is spoken of before somebody has chosen one. */
    val named get() = camera?.takeIf { mine != null || practice }
    /** What the list of cameras shows as chosen. */
    val chosen get() = named ?: mine
    /** Modules that could be added to the Magic Lantern on this card. */
    val optional get() = if (camera?.id == "R" && (card?.installed?.modules ?: 0) > 0 && modules?.none { it.name == "filmback" } == true) listOf("filmback") else emptyList()
    /** Builds and bundles for [cam]. */
    fun fits(cam: String?) = packs.orEmpty().filter { it.camera == cam }

    /** Filmback on this card can be replaced by the one in [p], or be added to its Magic Lantern. */
    fun updates(p: Pack) = (card?.filmback == true || p.camera == "R" && (card?.installed?.modules ?: 0) > 0) && p.filmback && !p.bundle && p.camera == camera?.id
    /** A newer Filmback than the card's, in the library. */
    val newer get() = if (card?.filmback != true) null else packs.orEmpty().filter { updates(it) && it.release != null && com.au12.mlm.core.Release.compare(it.release, card.release) > 0 }.maxWithOrNull { a, b -> com.au12.mlm.core.Release.compare(a.release, b.release) }

    val mood get() = when {
        busy?.writing == true -> Mood.WRITING
        disk == null -> Mood.UNKNOWN
        card == null -> if (trouble != null) Mood.UNREADABLE else if (unfinished) Mood.PROBLEMS else Mood.CHECKING
        busy != null && !busy.quiet -> Mood.CHECKING
        !card.readable -> Mood.UNREADABLE
        unfinished -> Mood.PROBLEMS
        done != null -> Mood.VERIFIED
        else -> Mood.READY
    }
}

data class Backup(val id: String, val name: String, val camera: String, val time: Long, val files: Int)

val FILMY = setOf("R", "5D")

/** [version]: null as long as GitHub hasn't answered. */
data class Fetching(val camera: String, val version: String? = null, val got: Long = 0, val size: Long = 0)

/** A test of the card. [cells]: a hundred parts of it, in order. */
data class CardTest(val full: Boolean, val cells: List<Probe.Cell>, val read: Long, val total: Long, val result: Probe.Result? = null)

/** Films: [card]: on the card, in its order. Null: no card was looked at. [draft]: as somebody has put them, not written yet. [own]: on this phone. [most]: a camera reads no more. */
data class Shelf(val card: List<Film>?, val draft: List<Film>, val own: List<Film>, val shipped: List<Film>, val most: Int, /** Films as they once came with Filmback. */ val known: Set<Long> = emptySet()) {
    /** For films in the draft that nobody has changed: how they come now. */
    val newer by lazy { com.au12.mlm.core.Films.newer(draft, shipped, known) }
    val changed get() = card != null && card.map { it.file to it.sum } != draft.map { it.file to it.sum }
    /** What could be added. */
    val rest get() = (own + shipped).filter { x -> draft.none { it.file.equals(x.file, true) } }.distinctBy { it.file.uppercase() }
    fun find(file: String) = draft.firstOrNull { it.file.equals(file, true) } ?: own.firstOrNull { it.file.equals(file, true) } ?: shipped.firstOrNull { it.file.equals(file, true) }
    fun isOwn(f: Film) = shipped.none { it.file.equals(f.file, true) }
}
/** [note]: what a camera's Filmback may not know about it yet. */
data class Fresh(val file: String, val name: String, val note: String)

/** One version of a module. [line]: what it says about itself. */
data class Version(val size: Long, val sum: Long, val line: String, val on: Boolean = false)

/** Somebody chose this file, or another app sent it. [why]: it can't be used. [pack]: a build, and for which camera, if that could be found out. */
data class Arrival(val name: String, val kind: Kind, val pack: Pack? = null, val modules: Int = 0, val why: String? = null, val have: Boolean = false, /** Of a bundle: for which camera, and of which build. */ val camera: String? = null, val build: String? = null, /** Of a module. */ val version: Version? = null) {
    enum class Kind { BUILD, BUNDLE, MODULE, FILMS, NO }
}

/** [UiState.pick]: only the file system is looked after. */
const val NONE = "none"
const val CARD = "card"

/** What is in a folder, or all logs. [trouble]: why there is nothing. [new]: the [CardFile.key] of logs that weren't saved yet, once some were. */
class Listing(val files: List<CardFile> = emptyList(), val new: Set<String> = emptySet(), val trouble: String? = null)

/** Everything a finger can ask for. */
interface Actions {
    /** These three only read, also from a card that nobody has checked. Null: something else is going on, ask again after it. */
    suspend fun folder(path: String): Listing? = null
    suspend fun logs(): Listing? = null
    suspend fun inside(path: String): Result<Inside>? = null
    /** All logs, the settings and what is on the card, in one zip. */
    fun saveLogs(clean: Boolean, send: Boolean) {}
    /** One file, or a folder as a zip. What is saved is as it is; a text that is shared goes without names and serial numbers. */
    fun saveFile(path: String, dir: Boolean, send: Boolean) {}
    /** A module as it is on the card. Null: ask again. [Version.size] 0: it isn't there. */
    suspend fun version(module: String): Version? = null
    /** One of [UiState.kept] takes the place of the module on the card. */
    fun putBack(id: String) {}
    fun dropKept(id: String) {}
    /** Begins a search for the module that makes trouble: all of them go off. */
    fun hunt() {}
    /** How the camera did with what was on. */
    fun hunted(bad: Boolean) {}
    /** Ends the search. [back]: everything is as it was before. */
    fun huntOver(back: Boolean) {}
    fun keepLogs(name: String) {}
    fun dropLogs(id: String) {}
    /** [a], [b]: of [UiState.sets], or [CARD]. [loose]: times and addresses don't count. */
    suspend fun compare(a: String, b: String, loose: Boolean): Result<Compare>? = null
    fun test(full: Boolean) {}
    fun openFilms() {}
    /** How the films should be. Nothing is written yet. */
    fun arrange(l: List<Film>) {}
    fun writeFilms() {}
    fun dropFilm(file: String) {}
    fun shareFilm(file: String) {}
    /** Keeps a film from the film creator. [can]: a picture of its cartridge. */
    fun keepFilm(text: ByteArray, file: String, note: String, can: ByteArray?) {}
    /** A picture of a film's cartridge. */
    suspend fun can(file: String): android.graphics.Bitmap? = null
    /** The recipe that the film creator opens with, once. */
    fun develop(file: String?) {}
    fun allowReader() {}
    /** Looks at the card once more, as when it went in. Only reads. */
    fun look() {}
    /** Goes through all of the card's lists, for a repair. Only reads. */
    fun check() {}
    /** Forgets what was planned. Nothing of it was written. */
    fun unplan() {}
    /** Searches the space that belongs to no file: until so many bytes of it are free, or all of it. */
    fun search(bytes: Long) {}
    /** Searches the free space, and plans to put back what is there. */
    fun bringBack() {}
    fun wish(w: Wish) {}
    /** [anyway]: also if what is on the card now can't be kept on the phone. */
    fun fix(anyway: Boolean = false) {}
    fun finish(rest: Boolean) {}
    fun undo() {}
    /** Are the copies still on the phone? Somebody may have been in the gallery. */
    fun recount() {}
    /** This is the camera: from now on, and for the card that is looked at. */
    fun camera(c: CameraModel?) {}
    /** Plans to put just this on the card, in place of what is there. Null: back to what the app finds out. Nothing is written yet. */
    fun pick(id: String?) {}
    /** Plans to put back what was on this card before the last change. */
    fun goBack() {}
    /** Keeps what is on the card on this phone, with its settings, to put it back after it was formatted. */
    fun remember() {}
    /** Where somebody is on the way to the first start. Null: done with it. */
    fun guide(g: Guide?) {}
    /** Puts Magic Lantern's installer for the first 5D beside it, from this phone. */
    fun addInstaller() {}
    /** Magic Lantern's installer for the first 5D has done its work. */
    fun installerDone() {}
    /** Takes Magic Lantern off the card. */
    fun uninstall(keepSettings: Boolean) {}
    /** Keeps what is on the card as a bundle. */
    fun saveCard(name: String, settings: Boolean) {}
    /** Goes through everything that Magic Lantern needs to start. Only reads. */
    fun diagnose() {}
    /** Switches all modules off, or those that were on before on again. */
    fun safe(on: Boolean) {}
    fun saveSettings(name: String) {}
    fun restoreSettings(id: String) {}
    fun deleteSettings(id: String) {}
    fun shareText(title: String, text: String) {}
    /** [UiState.made] was opened. */
    fun opened() {}
    fun ran(c: CameraModel, yes: Boolean) {}

    /** Lets somebody choose a file. [into]: null for the library, [CARD] for the card, or the id of a bundle. */
    fun file(into: String? = null) {}
    /** Keeps what arrived. [c]: for which camera, if the file doesn't say. [into] as in [file], for a module. */
    fun keep(c: CameraModel? = null, into: String? = null) {}
    fun discard() {}
    fun newsSeen() {}
    /** A bundle of one's own, from a build or from another bundle. */
    fun bundle(from: String, name: String) {}
    fun rename(id: String, name: String) {}
    fun delete(id: String) {}
    fun moduleIn(id: String, module: String, on: Boolean) {}
    fun dropFile(id: String, path: String) {}
    /** [toFile]: into a file on the phone, and not to another app. */
    fun share(id: String, settings: Boolean, toFile: Boolean) {}
    fun starts(on: Boolean) {}
    fun practice(on: Boolean) {}
    fun openPhotos() {}
    /** Copies them to the phone, each with all that belongs to it, and compares. */
    fun copy(paths: Collection<String>) {}
    /** Reads what was read only once from the card a second time, and compares it with the phone. */
    fun sure() {}
    /** Tries those once more that weren't whole. */
    fun again() {}
    /** Shows where the copies are, in the phone's gallery or in its downloads. */
    fun showCopies() {}
    /** Goes on where a copy was cut off. */
    fun copyRest() {}
    fun twice(on: Boolean) {}
    /** The receipt was read. */
    fun copied() {}
    fun openModules() {}
    fun switchModule(name: String, on: Boolean) {}
    fun removeModule(name: String) {}
    /** Gets the newest Filmback for this camera from GitHub into the library. */
    fun fetch(camera: String) {}
    fun stopFetch() {}
    /** What the Filmback out of build [id] would change on the card. Null: the films that have just arrived. Only reads. */
    suspend fun changes(id: String?): com.au12.mlm.core.Update.Look? = null
    /** Puts these parts of it on the card. */
    fun update(id: String?, pieces: Set<com.au12.mlm.core.Piece>) {}
    /** Writes one of the scripts for an EOS R on the card. Null: takes them off. */
    fun script(j: com.au12.mlm.core.Scripts.Job?) {}
    /** A file from the Magic Lantern team's page, which is open in the app. */
    fun download(link: String, name: String, agent: String, cookies: String?) {}
    fun rescue() {}
    fun stop() {}
    fun shareReport() {}
    fun shareFilmback() {}
    fun detailed(on: Boolean) {}
    fun seen() {}
    /** The log of the job that runs, or of the last one. */
    fun log(): List<Trace.Line> = emptyList()
    fun pulse(): Pulse? = null
    fun shareLog() {}
    fun link(url: String) {}
    suspend fun thumb(path: String): android.graphics.Bitmap? = null
}
