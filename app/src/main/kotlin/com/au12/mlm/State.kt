package com.au12.mlm

import com.au12.mlm.core.Finding
import com.au12.mlm.core.Trace
import com.au12.mlm.core.Weight
import com.au12.mlm.core.Wish

enum class ReaderState { NONE, ASKING, REFUSED, STUCK, EMPTY, CARD }

/** A camera that the app has something for. */
enum class Camera(val id: String, val title: String, val zip: String, val models: List<String>, val about: String) {
    EOS_R("eosr", "EOS R", "eosr.zip", listOf("Canon EOS R", "Canon EOS Ra"), "Firmware 1.8.0, build 7.3.9"),
    EOS_5D("5d", "EOS 5D", "5d.zip", listOf("Canon EOS 5D"), "The first one, from 2005"),
}

/** What goes on a card. */
enum class Load { FILMBACK, LANTERN, OWN, NOTHING }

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
    /** Magic Lantern or Filmback is on it, whole or not. */
    val lantern: Boolean,
    val filmback: Boolean,
    val adopted: Boolean = false,
    val empty: Boolean = false,
    val report: Boolean = false,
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
) {
    val bytes get() = sectors * 512
    val readable get() = kind.isNotEmpty()
    /** Only Magic Lantern is missing: nothing is broken. */
    val fresh get() = readable && !lantern && !starts && !incomplete && !needsSearch && findings.filter { it.weight != Weight.SMALL }.all { it.id in SETUP }
    /** Everything is in order, only the boot flag is missing: somebody turned it off, or a phone or a computer did. */
    /** No photo in a folder, but photos in the free space. */
    val formatted get() = readable && !incomplete && !needsSearch && photos == 0 && older > 0
    val off get() = readable && lantern && issues.isNotEmpty() && issues.all { it.id == "flags" }
    /** Nothing is wrong with the card itself. */
    val sound get() = readable && !incomplete && !needsSearch && issues.all { it.id in SETUP }
    val issues get() = findings.filter { it.weight != Weight.SMALL }
    val fixable get() = findings.any { it.fixed } && !incomplete && !needsSearch
    val good get() = readable && !incomplete && !needsSearch && issues.isEmpty()
    companion object { val SETUP = setOf("autoexec", "ml-missing", "fb-missing", "flags", "full") }
}

/** What would be written: how much, in how many places, and how much of it is what. */
data class Plan(val sectors: Int = 0, val places: Int = 0, val lists: Int = 0)

/** The parts of a repair that can be left out one by one. The rest hangs together. */
enum class Part { FILES, RESTORE, RELEASE, PHONE, INSTALL, FLAG;
    companion object {
        fun of(f: Finding) = when (f.id) {
            "lost", "lost-folder", "phone-photos" -> RESTORE; "release" -> RELEASE; "phone" -> PHONE
            "autoexec", "ml-missing", "ml-other", "fb-missing", "fb-other", "stray", "full" -> INSTALL; "flags" -> FLAG; else -> FILES
        }
    }
}

/** What the reader says before anything on the card was looked at. */
data class Disk(val sectors: Long, val locked: Boolean) { val bytes get() = sectors * 512 }

/** How thorough the next check is. */
enum class Depth { QUICK, FULL }

/** [quiet]: something short that the page itself shows. */
data class Busy(val title: String, val progress: Float? = null, val writing: Boolean = false, val step: String = "", val quiet: Boolean = false, val stopping: Boolean = false)

/** What a job is at, right now. Asked for ten times a second while one is shown. */
data class Pulse(val step: String, val elapsed: Long, val left: Long?, val progress: Float?, val commands: Long, /** The command without an answer, and for how long. */ val waiting: String?, val since: Long, /** How long the phone has been working by itself. */ val thinking: Long)

data class PhotoItem(val path: String, val size: Long, val time: Long, val copied: Boolean = false) { val name get() = path.substringAfterLast('/') }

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
    val card: CardInfo? = null,
    val busy: Busy? = null,
    val camera: Camera? = null,
    val load: Load = Load.FILMBACK,
    val ownName: String? = null,
    val depth: Depth = Depth.QUICK,
    /** The camera that somebody has picked. Null: it is found out. */
    val asked: Camera? = null,
    /** What is to be done about the card, as far as it can be chosen. */
    val wish: Wish = Wish(phone = false),
    /** Lines in the log of the last job. */
    val logged: Int = 0,
    val battery: Int = 100,
    /** Android has a card or a disk open itself. */
    val mounted: Boolean = false,
    /** What was just finished. */
    val done: String? = null,
    val fixedNow: List<Finding> = emptyList(),
    val trouble: String? = null,
    /** A job that was cut off on this card. */
    val unfinished: Boolean = false,
    val undo: String? = null,
    val photos: List<PhotoItem>? = null,
    val modules: List<ModuleItem>? = null,
    val rescued: List<PhotoItem>? = null,
    val message: String? = null,
    val detailed: Boolean = false,
    /** The card can be taken out. */
    val released: Boolean = false,
) {
    val mood get() = when {
        busy?.writing == true -> Mood.WRITING
        busy != null && !busy.quiet -> Mood.CHECKING
        card == null -> Mood.UNKNOWN
        done != null -> Mood.VERIFIED
        !card.readable || trouble != null || card.incomplete -> Mood.UNREADABLE
        unfinished || card.needsSearch || (card.formatted && !wish.deleted) || (card.issues.isNotEmpty() && !card.fresh && !card.off) -> Mood.PROBLEMS
        else -> Mood.READY
    }
}

/** Everything a finger can ask for. */
interface Actions {
    fun allowReader() {}
    /** Checks the card. It is only read. */
    fun check() {}
    fun depth(d: Depth) {}
    /** Searches the space that belongs to no file: until so many bytes of it are free, or all of it. */
    fun search(bytes: Long) {}
    /** Searches the free space, and plans to put back what is there. */
    fun bringBack() {}
    fun wish(w: Wish) {}
    fun fix() {}
    fun finish(rest: Boolean) {}
    fun undo() {}
    fun camera(c: Camera?) {}
    fun load(l: Load) {}
    fun starts(on: Boolean) {}
    fun eject() {}
    fun practice(on: Boolean) {}
    fun openPhotos() {}
    fun copy(paths: Collection<String>) {}
    fun openModules() {}
    fun switchModule(name: String, on: Boolean) {}
    fun removeModule(name: String) {}
    fun addModule() {}
    fun ownZip() {}
    fun newCamera(what: String) {}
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
