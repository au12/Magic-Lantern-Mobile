package com.au12.mlm.core

/** One thing that has to be right for Magic Lantern to start. [ok] null: the card can't tell, so [help] says how to see it in the camera. */
class StartStep(val id: String, val ok: Boolean?, val what: String, val why: String, val help: String? = null, /** The app can put it right on the card. */ val fixable: Boolean = false)

/** A record that Magic Lantern has left on the card, after a crash for example. */
class CardLog(val name: String, val time: Long, val text: String, val crash: Boolean)

/** Why does Magic Lantern not start, or not behave? Everything that the card can say about it. */
object Start {
    private const val LOCK = "ML/modules/LOADING.LCK"
    /** They only know cards up to 32 GB, with FAT32. */
    private val OLD = setOf("5D", "5D2", "50D", "500D")
    private const val REPLACE = "Put Magic Lantern on the card again with this app. Photos and settings stay."

    /** The steps in the order in which a camera needs them. Nothing is written. */
    fun check(v: Volume, which: CameraModel?, firmware: String?, kit: Kit?): List<StartStep> {
        val out = ArrayList<StartStep>()
        val camera = which.takeIf { it !== Cameras.OTHER } // then only the files can say something
        fun step(id: String, ok: Boolean?, what: String, why: String, help: String? = null, fix: Boolean = false) { out += StartStep(id, ok, what, why, if (ok == true) null else help, fix && ok != true) }
        fun dir(p: String) = v.find(p)?.takeIf { it.dir }?.let { v.list(it).nodes }.orEmpty()
        val name = if (camera === Cameras.PRACTICE) "practice camera" else camera?.name ?: "camera"
        val had = OnCard.installed(v)
        val state = kit?.compare(v)
        val whose = if (kit == null) null else OnCard.whose(v, kit, had, state!!)
        // only then does a repair with this kit change files of Magic Lantern
        val mends = whose == OnCard.Whose.THIS || whose == OnCard.Whose.NOBODY
        fun gives(p: (String) -> Boolean) = mends && kit!!.files.keys.any(p)
        // Filmback for the first 5D starts by itself, and has no folder ML but for the app's list
        val alone = dir("ML").none { it.dir && it.name.lowercase() in setOf("modules", "fonts") } && (v.find("FILMBACK/FILMBACK.BIN") != null || camera?.id == "5D" || (kit != null && !kit.hasMl))
        val it = if (alone) "Filmback" else "Magic Lantern"

        val card = "The camera has to be able to read the card before anything on it can start."
        if (v is ExFat) when (camera?.id) {
            in OLD -> step("card", false, "This card is too large for the $name", card, "Its format is exFAT, which this camera doesn't know. Use a card of 32 GB or less, and format it in the camera. Formatting erases the card, so copy the photos first.")
            null, "7D" -> step("card", null, "The card has the format exFAT", card, "Older cameras can't read that. If the camera shows your photos in playback, it is fine. If not, use a card of 32 GB or less.")
            else -> step("card", true, "The $name can read this card", card)
        } else step("card", true, "The camera can read this card", card)

        val start = v.find("autoexec.bin")?.takeIf { !it.dir }
        val starter = start != null && start.size > 0
        val first = "This file is what the camera loads from the card. It has to be in the main folder, not in another one."
        val brings = gives { it.equals("autoexec.bin", true) }
        if (start == null) step("autoexec", false, "autoexec.bin isn't on the card", first, REPLACE, brings)
        else if (start.size !in 4096..20_000_000) step("autoexec", false, "autoexec.bin has the wrong size, so it can't be $it", first, REPLACE, brings)
        else step("autoexec", true, "autoexec.bin is on the card", first)

        val list = "One missing or damaged file can be enough to stop it."
        val bad = if (had != null) broken(v, had) else if (whose == OnCard.Whose.THIS) state!!.missing.filter { !Kit.personal(it) } + state.other else null
        if (bad == null) step("whole", null, "The app can't compare the files, because it didn't put them there", list, "If nothing else helps, replace it with a build from the library.")
        else if (bad.isEmpty()) step("whole", true, "All files are there and undamaged", list)
        else step("whole", false, "${if (bad.size == 1) "One file is" else "${bad.size} files are"} missing or damaged: " + some(bad.map { p -> p.substringAfterLast('/') }), list, REPLACE, bad.all { p -> gives { it.equals(p, true) } })

        val flag = "A few letters at the beginning of the card tell the camera to start from it. Formatting removes them."
        val set = Flags.read(v)
        if (set == Flags.State.START && starter) step("flag", true, "The card's boot flag is set", flag)
        else if (set == Flags.State.START) step("flag", false, "The boot flag is set, but there is nothing to start", "A camera can hang at the start with such a card. It works again without the card.", "Put $it on the card again, or remove it completely with this app.", brings)
        else step("flag", false, if (set == Flags.State.SCRIPT) "The card is marked for a script, not for $it" else "The card's boot flag isn't set", flag, "The app can set it.", starter || brings)

        // what this build is made for
        val all = dir("ML/modules").filter { !it.dir && !it.name.startsWith("._") }
        val syms = all.filter { it.name.endsWith(".sym", true) }.map { it.name to Cameras.byName(it.name) }
        val fits = syms.firstOrNull { it.second != null && (it.second!!.first.id == camera?.id || camera === Cameras.PRACTICE) }
        val made = fits?.second ?: syms.singleOrNull()?.second
        if (!alone) {
            val sym = "In ML/modules, a file that ends in .sym says which camera and firmware the build is for. The modules need it, too."
            val other = syms.mapNotNull { it.second }.map { (c, f) -> "the ${c.name} with firmware $f" }.distinct()
            if (syms.isEmpty()) { if (all.any { it.name.endsWith(".mo", true) }) step("build", false, "The .sym file is missing, so no module can load", sym, REPLACE, gives { it.endsWith(".sym", true) }) }
            else if (camera == null) step("build", null, if (other.isEmpty()) "The app can't tell which camera this build is for" else "This build is for ${other.joinToString(" or ")}", sym, "Compare it with the name on your camera.")
            else if (fits != null) step("build", true, "This build is for the $name", sym)
            else if (other.size == syms.size) step("build", false, "This build is for ${other.joinToString(" or ")}, not for the $name", sym, "Choose a build for the $name in the library, and replace this one.")
            else step("build", null, "The app doesn't know what ${syms[0].first} is for", sym, "Look on the page where you got the build.")
        }

        val now = firmware?.let { Regex("\\d+\\.\\d+\\.\\d+").find(it)?.value }
        val wants = made?.second?.let(::listOf) ?: camera?.firmware.orEmpty()
        val fw = "A build only runs with the version of Canon's software that it was made for."
        val look = "In the camera, in manual mode (M): MENU, the yellow tabs with the wrench, Firmware ver."
        val need = wants.joinToString(" or ")
        if (wants.isNotEmpty()) {
            if (now == null) step("firmware", null, "The camera needs firmware $need", fw, look)
            else if (now !in wants) step("firmware", false, "The card says that the camera has firmware $now, but $need is needed", fw, "Check it. $look If it has another version, you need a build for that one, or the right firmware from Canon.")
            else if ((made?.first ?: camera)?.id == "R" && camera !== Cameras.PRACTICE && "build 7.3.9" !in firmware) {
                if ("build" in firmware) step("firmware", false, "This camera has another build of firmware 1.8.0 than 7.3.9", fw, "Canon made two builds of 1.8.0, and Magic Lantern only runs on 7.3.9.")
                else step("firmware", null, "The camera has firmware 1.8.0. Its build has to be 7.3.9", fw, "Canon made two builds of 1.8.0, and the menu doesn't show which one it is. The app can make a card that finds out: Settings, Let it start from a card.")
            } else step("firmware", true, "The camera's firmware is $now, which is right", fw)
        }

        if (!alone) {
            val m = Modules(v); val on = m.list().filter { it.on }; val wrong = on.filter { !it.fits }; val gone = m.gone()
            val why = "Modules load at the start. One that is damaged or made for another build can keep all of them from loading."
            if (wrong.isNotEmpty()) step("modules", false, (if (wrong.size == 1) "A module that is on doesn't work" else "${wrong.size} modules that are on don't work") + " with this build: " + some(wrong.map { if (it.missing == listOf("(damaged)")) "${it.name} (damaged)" else it.name }), why, "Start with all modules off. If that works, switch the others on one by one.", true)
            else step("modules", true, if (on.isEmpty()) "No module is on" else if (on.size == 1) "The module that is on fits this build" else "The ${on.size} modules that are on fit this build", why)
            if (gone.isNotEmpty()) step("gone", null, "Switched on, but not on the card: ${some(gone)}", "The camera can't load what isn't there. The rest starts without it.", "Add the module if you want to use it.")
            if (v.find(LOCK) != null) step("lock", false, "Last time, the camera wasn't switched off properly", "After a crash, or if the battery was taken out, Magic Lantern may leave all modules out once, at the next start.", "Switch the camera on and off once, or let the app remove the mark.", true)
        }

        val n = logs(v).count { it.crash }
        val say = "When something goes badly wrong, a record is written to the card."
        if (n == 0) step("logs", true, "There are no crash records on the card", say)
        else step("logs", null, if (n == 1) "There is a crash record on the card" else "There are $n crash records on the card", say, "It may be from long ago, so look at the date. If it is new, switch off the module that you switched on last.")

        if (!alone) {
            val letters = "Magic Lantern draws its menu with letters from the folder ML/fonts."
            if (dir("ML/fonts").any { it.name.endsWith(".rbf", true) && it.size > 0 }) step("fonts", true, "The letters for the menu are there", letters)
            else step("fonts", false, "The letters for the menu are missing", letters, REPLACE, gives { it.startsWith("ML/fonts/", true) })
        } else {
            val films = "Filmback reads its films from the folder FILMBACK/FILMS."
            if (dir("FILMBACK/FILMS").any { !it.dir && it.size > 0 }) step("films", true, "The films are there", films)
            else step("films", false, "The films are missing", films, REPLACE, gives { it.startsWith("FILMBACK/FILMS/", true) })
            if (v.list(v.root).nodes.any { !it.dir && it.name.endsWith(".fir", true) && !it.name.startsWith("._") }) step("fir", null, "The installer is still on the card", "Running it a second time turns the camera's switch off again.", "Once Filmback starts, delete the file that ends in .fir.")
        }

        val free = v.freeClusters().toLong() * v.clusterBytes; val mb = free / 1_000_000
        val room = "Settings and photos need space, and some cameras save a copy of their firmware at the first start."
        step("space", if (mb < 10) false else if (mb < 100) null else true, if (mb < 100) "Only $mb MB are free on the card" else "There is enough free space", room, "Copy photos to the phone or a computer, then delete them in the camera.")

        step("switch", null, "The switch inside the camera has to be on", "It tells the camera to look for a boot flag on the card. It is set once for each camera, and no card can show it.", when (camera?.id) {
            "5D" -> "If $it has started in this camera before, it is on. If not, run Magic Lantern's installer once. Not twice: that turns it off again."
            "R" -> "If Magic Lantern has started in this camera before, it is on. If not, go to Settings, Let it start from a card."
            else -> "If Magic Lantern has started in this camera before, it is on. If not, do the first installation as the page of your build says."
        })
        return out
    }

    private fun some(l: List<String>) = l.take(4).joinToString() + if (l.size > 4) ", and ${l.size - 4} more" else ""

    /** What the list on the card says has to be there, and isn't. Scripts and films may have been changed by hand: those are only missing or not. */
    private fun broken(v: Volume, m: Manifest): List<String> {
        val lists = HashMap<String, Map<String, Node>>()
        return m.files.filter { (p, s) ->
            val n = lists.getOrPut(p.substringBeforeLast('/', "").uppercase()) { v.find(p.substringBeforeLast('/', ""))?.takeIf { it.dir }?.let { v.list(it).nodes }.orEmpty().filter { !it.dir }.associateBy { it.name.uppercase() } }[p.substringAfterLast('/').uppercase()]
            val fixed = p.substringAfterLast('.').lowercase() in setOf("bin", "mo", "sym", "rbf", "pak")
            n == null || fixed && (n.size != s.size || n.size < 4_000_000 && try { Manifest.sum(v.bytes(n)) != s } catch (e: CardError) { true })
        }.keys.toList()
    }

    // ---- records

    private const val MOST = 64 shl 10
    private val CRASH = Regex("(CRASH|ASSERT)[^.]*\\.(LOG|TXT)", RegexOption.IGNORE_CASE)

    /** The newest 20. Only files that are known to be records are opened, never a copy of the camera's firmware. */
    fun logs(v: Volume): List<CardLog> {
        fun of(p: String) = v.find(p)?.takeIf { it.dir }?.let { v.list(it).nodes }.orEmpty().filter { !it.dir && it.size > 0 && !it.name.startsWith("._") }
        val all = of("").filter { CRASH.matches(it.name) } + (of("ML") + of("ML/LOGS")).filter { it.name.endsWith(".log", true) || CRASH.matches(it.name) } + of("FILMBACK").filter { it.name.equals("REPORT.TXT", true) }
        return all.sortedByDescending { it.time }.asSequence().mapNotNull { n ->
            val b = try { v.bytes(n, 0, MOST) } catch (e: CardError) { return@mapNotNull null }
            // not text, whatever its name is
            if (b.count { it in 32..126 || it in 9..13 } < b.size * 0.7) return@mapNotNull null
            CardLog(n.path, n.time, clean(String(b, Charsets.ISO_8859_1)), CRASH.matches(n.name))
        }.take(20).toList()
    }

    private val PERSON = Regex("(?i)\\b(owner|artist|author|copyright|nick ?name|user ?name|serial|body ?id|camera ?id|s/n)([ _-]?(name|number|no|num|nr))?\\b\\.?\\s*[:=]?\\s*[^\\n]*")
    private val PLACE = Regex("[^\\s@]{1,64}@[^\\s@]+")
    /** The serial numbers of these cameras have ten digits or more. */
    private val NUMBER = Regex("(?<![0-9A-Za-z])\\d{10,}(?![0-9A-Za-z])")

    /** Only what can be read, without what could say whose camera it is. */
    internal fun clean(s: String) = s.replace("\r\n", "\n").replace('\r', '\n').filter { it == '\n' || it == '\t' || it in ' '..'~' || it >= '\u00a0' }
        .replace(PERSON) { m -> "${m.groupValues[1]}${m.groupValues[2]}: (left out)" }.replace(PLACE, "(left out)").replace(NUMBER, "(left out)")

    // ---- a safe start

    /** Switches every module off, and says which ones were on. */
    fun allOff(v: Volume): Set<String> { val m = Modules(v); val on = m.list().filter { it.on }.map { it.name }.toSet(); for (n in on) m.switch(n, false); unlock(v); return on }
    /** Switches those of [names] on again that are still there and fit, and says which. */
    fun allOn(v: Volume, names: Collection<String>): Set<String> {
        val want = names.mapTo(HashSet()) { it.lowercase() }; val m = Modules(v)
        val on = m.list().filter { it.name in want && it.fits }.map { it.name }.toSet(); for (n in on) m.switch(n, true); unlock(v); return on
    }
    /** With this mark, the next start would leave all modules out. */
    private fun unlock(v: Volume) { v.find(LOCK)?.takeIf { !it.dir }?.let { v.drop(it) } }
}
