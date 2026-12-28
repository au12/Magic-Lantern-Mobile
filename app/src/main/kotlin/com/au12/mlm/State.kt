package com.au12.mlm

import com.au12.mlm.core.Finding
import com.au12.mlm.core.Weight

enum class ReaderState { NONE, ASKING, REFUSED, EMPTY, CARD }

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
) {
    val bytes get() = sectors * 512
    val readable get() = kind.isNotEmpty()
    /** Only Magic Lantern is missing: nothing is broken. */
    val fresh get() = readable && !lantern && !starts && findings.filter { it.weight != Weight.SMALL }.all { it.id in SETUP }
    /** Everything is in order, only the mark is missing: somebody turned it off, or a phone or a computer did. */
    val off get() = readable && lantern && issues.isNotEmpty() && issues.all { it.id == "flags" }
    /** Nothing is wrong with the card itself. */
    val sound get() = readable && issues.all { it.id in SETUP }
    val issues get() = findings.filter { it.weight != Weight.SMALL }
    val fixable get() = findings.any { it.fixed }
    val good get() = readable && issues.isEmpty()
    companion object { val SETUP = setOf("autoexec", "ml-missing", "fb-missing", "flags", "full") }
}

data class Busy(val title: String, val step: String = "", val progress: Float? = null, val writing: Boolean = false)

data class PhotoItem(val path: String, val size: Long, val time: Long, val copied: Boolean = false) { val name get() = path.substringAfterLast('/') }

data class ModuleItem(val name: String, val on: Boolean, val size: Long, val fits: Boolean, val missing: List<String>)

enum class Mood { SLEEPY, LOOKING, HAPPY, WORRIED, WORKING, DIZZY, PROUD }

data class UiState(
    val reader: ReaderState = ReaderState.NONE,
    val readerName: String = "",
    val possible: Boolean = true,
    val practice: Boolean = false,
    val card: CardInfo? = null,
    val busy: Busy? = null,
    val camera: Camera? = null,
    val load: Load = Load.FILMBACK,
    val ownName: String? = null,
    /** What was just finished, to be celebrated once. */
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
        busy?.writing == true -> Mood.WORKING
        busy != null -> Mood.LOOKING
        card == null || card.off -> Mood.SLEEPY
        done != null -> Mood.PROUD
        !card.readable || trouble != null -> Mood.DIZZY
        unfinished || (card.issues.isNotEmpty() && !card.fresh && !card.off) -> Mood.WORRIED
        else -> Mood.HAPPY
    }
}

/** Everything a finger can ask for. */
interface Actions {
    fun allowReader() {}
    fun look() {}
    fun fix() {}
    fun finish(rest: Boolean) {}
    fun undo() {}
    fun camera(c: Camera) {}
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
    fun link(url: String) {}
    suspend fun thumb(path: String): android.graphics.Bitmap? = null
}
