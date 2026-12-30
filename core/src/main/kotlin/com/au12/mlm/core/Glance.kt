package com.au12.mlm.core

/** What can be said about a card at first sight. It only reads, changes nothing even in memory, and gives no verdict. */
class Glance(card: Blocks, trace: Trace = Trace()) {
    class Photo(val path: String, val size: Long, val time: Long)

    val opening = Opening(Overlay(card), trace)
    /** Null: nothing on it can be read as a camera's card. */
    val volume: Volume? = opening.volume?.takeIf { opening.other == null }
    /** Photos and clips, file by file, the newest first. */
    val photos: List<Photo>
    /** Magic Lantern as the app has put it there. Null: somebody else did, or there is none. */
    val installed: Manifest?
    /** All modules, and which are on. */
    val modules: Map<String, Boolean>
    /** Something is there that a camera could start. */
    val lantern: Boolean
    val filmback: Boolean
    val starts: Boolean
    val release: Release?
    /** What the build says about itself, if it does. */
    val says: String?
    /** For which camera and firmware the files beside the modules are made. */
    val madeFor: Pair<CameraModel, String>?
    /** The camera of the newest photo. */
    val newest: Photos.About?
    /** Files for the camera's firmware menu that aren't Magic Lantern's. */
    val strangers: List<String>
    val report: Boolean
    /** Files that are neither photos nor a camera's nor Magic Lantern's, and clips without a length: nobody copies them by himself. */
    val loose: List<String>
    /** A part of the card's lists can't be read or makes no sense: there may be more photos than [photos]. */
    val hidden: Boolean
    /** A script for an EOS R that the app has put there. */
    val script: Scripts.Job?
    /** What the camera has written down about its firmware. */
    val firmware: String?

    init {
        val v = volume
        if (v == null) {
            photos = emptyList(); installed = null; modules = emptyMap(); lantern = false; filmback = false; starts = false; release = null; says = null; madeFor = null; newest = null; strangers = emptyList(); report = false; loose = emptyList(); script = null; firmware = null; hidden = false
        } else {
            v.soft = true
            try {
                trace.step("Reading the folders", v.kind)
                photos = photos(v); trace.say("OK", "${photos.size} photos and clips in the camera's folders")
                installed = OnCard.installed(v); modules = Modules(v).names()
                lantern = Start.present(v); starts = Flags.read(v) == Flags.State.START
                // its folder stays when Filmback goes, for the prints in it
                filmback = v.find("FILMBACK") != null && (v.find("ML/modules") == null || v.find("ML/modules/filmback.mo") != null)
                release = Release.of(v); report = v.find("FILMBACK/REPORT.TXT") != null
                madeFor = v.find("ML/modules")?.takeIf { it.dir }?.let { d -> v.list(d).nodes.filter { it.name.endsWith(".sym", true) }.mapNotNull { Cameras.byName(it.name) }.distinct().singleOrNull() }
                says = if (installed != null) null else v.find("autoexec.bin")?.takeIf { !it.dir && it.size in 1..4_000_000 }?.let { try { says(v.bytes(it)) } catch (e: CardError) { null } }
                strangers = OnCard.strangers(v, installed, null)
                newest = newest(v, photos); script = try { Scripts.on(v) } catch (e: CardError) { null }; firmware = try { firmware(v) } catch (e: CardError) { null }
                val his = installed?.files.orEmpty().keys.mapTo(HashSet()) { it.uppercase() }
                loose = loose(v).filter { it.uppercase() !in his }
                hidden = v.unread.isNotEmpty() || torn(v)
                if (hidden) trace.say("WARN", "A part of the card's folders can't be read. There may be more photos on it")
            } finally { v.soft = false }
        }
    }

    companion object {
        private val CAMERAS = setOf("AUTOEXEC.BIN", "ML-SETUP.FIR", "SCRIPT.REQ", "EXTEND.M", "CAM_INFO.XML", OnCard.INSTALLER.uppercase(), OnCard.LIST.uppercase())
        /** Outside of the folders of the camera, of Magic Lantern and of a phone. */
        private fun loose(v: Volume): List<String> {
            val out = ArrayList<String>()
            fun walk(d: Node, deep: Int) { for (n in v.list(d).nodes) { if (n.name.startsWith(".") || out.size >= 500) continue
                if (n.dir) { if (deep < 8 && !(deep == 0 && n.name.uppercase() in setOf("MISC", "ML", "FILMBACK", "ANDROID", "LOST.DIR", "SYSTEM VOLUME INFORMATION", "EOSMISC")) && n.name.uppercase() !in setOf("CANONMSC", "EOSMISC")) walk(n, deep + 1) }
                else if ((!Photos.isPhoto(n.name) || n.size == 0L) && !(deep == 0 && n.name.uppercase() in CAMERAS)) out += n.path } }
            walk(v.root, 0); return out
        }

        /** Is something in the folders with photos that can't be read as a name? */
        private fun torn(v: Volume): Boolean {
            fun walk(d: Node, deep: Int): Boolean { val l = v.list(d)
                return l.troubles.any { it !is EntryTrouble.Sum } || l.nodes.any { n -> n.dir && deep < 8 && !n.name.startsWith(".") && !(deep == 0 && n.name.uppercase() in setOf("ML", "FILMBACK", "ANDROID", "LOST.DIR", "SYSTEM VOLUME INFORMATION")) && walk(n, deep + 1) } }
            return walk(v.root, 0)
        }

        /** From CAM_INFO.XML, which a camera writes when it is asked to. */
        fun firmware(v: Volume): String? = v.find("CAM_INFO.XML")?.takeIf { !it.dir }?.let { n ->
            val t = v.bytes(n, 0, 200_000).let { it.text(0, it.size) }
            when { "7.3.9" in t -> "1.8.0, build 7.3.9"; "7.4.0" in t -> "1.8.0, build 7.4.0"; else -> Regex("<FirmwareVer[^>]*>([^<]{1,40})<").find(t)?.groupValues?.get(1) ?: "unknown" }
        }

        /** Everything that is a photo or a clip, wherever a camera or a person has put it. Magic Lantern's own pictures don't count. */
        fun photos(v: Volume): List<Photo> {
            val out = ArrayList<Photo>()
            fun walk(d: Node, deep: Int) { for (n in v.list(d).nodes)
                if (n.dir) { if (deep < 8 && !n.path.equals("ML", true) && !n.name.startsWith(".")) walk(n, deep + 1) }
                else if (Photos.isPhoto(n.name) && n.size > 0 && !n.name.startsWith("._")) out += Photo(n.path, n.size, Volume.fromDos(n.time)) }
            walk(v.root, 0)
            return out.sortedByDescending { it.time }
        }

        fun newest(v: Volume): Photos.About? = newest(v, v.find("DCIM")?.let { d -> v.list(d).nodes.filter { it.dir }.flatMap { v.list(it).nodes }.filter { !it.dir && Photos.isPhoto(it.name) }.sortedByDescending { it.time }.take(5).map { Photo(it.path, it.size, 0) } }.orEmpty())
        private fun newest(v: Volume, l: List<Photo>): Photos.About? {
            for (p in l.asSequence().filter { it.path.startsWith("DCIM/", true) }.take(5)) try { val n = v.find(p.path) ?: continue; Photos.about(v.source(n), n.size)?.let { if (it.model != null) return it } } catch (e: CardError) {}
            return null
        }

        /** Magic Lantern writes into itself what it is called: “Nightly.2018Jul03.5D3113”, or “2025-06-20.6D.116”. */
        fun says(b: ByteArray): String? = String(b, Charsets.ISO_8859_1).let { t -> val day = "20\\d\\d(?:[A-Z][a-z]{2}\\d\\d|-\\d\\d-\\d\\d)"
            (Regex("Magic Lantern ((?:[A-Za-z][\\w.-]{0,40})?$day[\\w.-]{0,40})").find(t)?.groupValues?.get(1) ?: Regex("[A-Za-z][\\w.-]{0,40}\\.$day[\\w.-]{0,40}").find(t)?.value)?.trim('.', '-', '_') }
    }
}
