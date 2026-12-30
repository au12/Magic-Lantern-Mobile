package com.au12.mlm.core

import java.util.zip.CRC32

/** What the app has put on a card, as it wrote it down there: which files, and what was in them. */
class Manifest(val id: String, val name: String, val camera: String, val files: Map<String, Sum>) {
    data class Sum(val size: Long, val crc: Long)

    fun text() = buildString {
        append(HEAD).append("\nid ").append(line(id)).append("\nname ").append(line(name)).append("\ncamera ").append(line(camera)).append('\n')
        for ((p, s) in files) append("%08x %d %s\n".format(s.crc, s.size, p))
        append("end\n")
    }
    private fun line(s: String) = s.replace(Regex("\\s+"), " ").trim()

    companion object {
        private const val HEAD = "Magic Lantern Mobile wrote these files. It needs this list to replace or remove them."
        fun sum(b: ByteArray) = Sum(b.size.toLong(), CRC32().apply { update(b) }.value)
        /** Settings aren't in it: they belong to the person. */
        fun of(k: Kit) = Manifest(k.id, k.name, k.camera, k.files.filterKeys { !Kit.personal(it) }.mapValues { sum(it.value) })

        fun read(b: ByteArray): Manifest? {
            val l = String(b, Charsets.UTF_8).lines()
            if (l.firstOrNull() != HEAD || "end" !in l) return null // damaged, or cut short
            fun word(w: String) = l.take(4).firstOrNull { it.startsWith("$w ") }?.substring(w.length + 1) ?: ""
            val files = LinkedHashMap<String, Sum>()
            for (x in l.drop(4)) {
                val p = x.split(' ', limit = 3)
                // nothing outside of its own folders is ever taken away because of a line in here
                if (p.size == 3 && OnCard.own(p[2])) files[p[2]] = Sum(p[1].toLongOrNull() ?: continue, p[0].toLongOrNull(16) ?: continue)
            }
            return Manifest(word("id"), word("name"), word("camera"), files)
        }
    }
}

/** Magic Lantern as it is on a card: put there, replaced, taken away, and read back from it. */
object OnCard {
    const val LIST = "ML/MLM.TXT"
    /** What a camera or the app puts beside the folders. */
    val STARTERS = listOf("autoexec.bin", "script.req", "extend.m", "CAM_INFO.XML", "ML-SETUP.FIR", "5dc.111.ML_INSTALL.fir")
    private const val SETTINGS = "ML/SETTINGS"
    private const val SMALL = 300_000

    fun inside(p: String) = p.startsWith("ML/", true) || p.startsWith("FILMBACK/", true)
    fun own(p: String) = p.split('/').let { l -> (l.size == 1 || l[0].uppercase() in setOf("ML", "FILMBACK")) && l.none { it.isEmpty() || it == ".." } } && !Kit.personal(p) && !Photos.isPhoto(p)

    fun installed(v: Volume): Manifest? = v.find(LIST)?.takeIf { !it.dir && it.size in 1..2_000_000 }?.let { try { Manifest.read(v.bytes(it)) } catch (e: CardError) { null } }

    /** What starts Magic Lantern 5.130 for the EOS R, as Filmback's test versions and 0.1.0 have it. */
    private val STARTS = setOf(Manifest.Sum(461312, 0xd652d923), Manifest.Sum(461344, 0xa80ebad3))

    enum class Whose { NOBODY, THIS, OTHER }

    /** Can this be on the card out of another release than the rest? See [Update]. */
    private fun part(k: Kit, p: String) = if (k.hasMl) Kit.isFilmback(p) else p.startsWith("${Films.FOLDER}/", true)
    /** Is what is on the card this [kit]? Only then may a repair replace what differs. */
    fun whose(v: Volume, kit: Kit, had: Manifest?, s: Kit.State = kit.compare(v)): Whose {
        val start = v.find("autoexec.bin")?.takeIf { !it.dir && it.size > 0 }
        if (had != null) {
            val m = had.files.mapKeys { it.key.uppercase() }
            // a newer Filmback may have been put into the same Magic Lantern
            val both = Manifest.of(kit).files.filterKeys { it.uppercase() in m && !(had.id == kit.id && part(kit, it)) }
            return if (both.keys.any { it.equals("autoexec.bin", true) } && both.all { m[it.key.uppercase()] == it.value }) Whose.THIS else Whose.OTHER
        }
        if (start == null) return Whose.NOBODY
        // from before there was a list, or put there by a computer. A whole one of another version isn't a damaged one
        if (STARTS.any { it.size == start.size } && s.other.any { it.equals("autoexec.bin", true) } && Manifest.sum(v.bytes(start)) in STARTS) return Whose.OTHER
        if (s.other.none { it.equals("autoexec.bin", true) }) return Whose.THIS
        val there = kit.files.count { (p, b) -> b.isNotEmpty() && !Kit.personal(p) } - s.missing.count { kit.files.getValue(it).isNotEmpty() }
        return if (there - s.other.size > s.other.size) Whose.THIS else Whose.OTHER
    }

    /** Modules that are on, but shouldn't be in this [k], or the other way round. */
    fun flips(v: Volume, k: Kit): Map<String, Boolean> {
        if (!k.choice) return emptyMap()
        val now = Modules(v).list().associate { it.name to it.on }
        return k.modules.associateWith { k.on(it) }.filter { (m, on) -> (now[m] ?: false) != on }
    }

    /**
     * Puts [k] on the card. What [old] had and [k] doesn't goes, as long as nobody has changed it. [chosen]: somebody
     * asked for just this one, so the card has nothing of the old one afterwards, and the modules are on that [k] says.
     */
    fun install(v: Volume, k: Kit, old: Manifest?, state: Kit.State = k.compare(v), chosen: Boolean = false) {
        Scripts.clear(v)
        val now = Manifest.of(k)
        val have = now.files.keys.mapTo(HashSet()) { it.uppercase() }
        // a part of the same one, as Magic Lantern without Filmback: the rest stays, and stays on the list
        val same = old != null && !chosen && whose(v, k, old, state) == Whose.THIS
        val rest = old?.files.orEmpty().filterKeys { it.uppercase() !in have }
        // a film that never came with Filmback is somebody's own, also if it came along in a setup
        if (!same) take(v, rest.filter { (p, x) -> !(p.startsWith("${Films.FOLDER}/", true) && v.find(p)?.takeIf { it.size == x.size }?.let { k.own(p, v.bytes(it)) } == true) })
        // an older version's list of functions says nothing about this one
        if (chosen) for (n in v.find("ML/modules")?.takeIf { it.dir }?.let { v.list(it).nodes }.orEmpty()) if (!n.dir && n.name.endsWith(".sym", true) && "ML/MODULES/${n.name.uppercase()}" !in have) v.drop(n)
        k.install(v, state)
        // settings that came along go where there are none. Those on the card count more
        if (chosen) for ((p, b) in k.files) if (Kit.personal(p) && !p.endsWith(".en", true) && v.find(p) == null) v.write(p, b)
        // one module that asks for something which isn't there keeps all of them from loading
        if (chosen) for (m in Modules(v).list()) if (m.on && !m.fits && m.name !in k.modules) Modules(v).switch(m.name, false)
        if (chosen) for ((m, on) in flips(v, k)) Modules(v).switch(m, on)
        // a module that somebody has taken off stays off the list
        val written = (state.missing + state.other).mapTo(HashSet()) { it.uppercase() } + old?.files?.keys.orEmpty().map { it.uppercase() }
        val list = if (same && old!!.id == k.id) now.files.filterKeys { it.uppercase() in written } else now.files
        v.write(LIST, Manifest(now.id, now.name, now.camera, if (same) list + rest else list).text().toByteArray())
    }

    /** What of [missing] isn't there because somebody has taken that module off. */
    fun leftOut(k: Kit, had: Manifest?, missing: List<String>): Set<String> {
        if (had == null || had.id != k.id) return emptySet()
        val list = had.files.keys.mapTo(HashSet()) { it.uppercase() }
        return missing.filter { p -> p.uppercase() !in list && (p.endsWith(".mo", true) || Kit.isFilmback(p) || (Kit.personal(p) && p.endsWith(".en", true))) }.toSet()
    }

    /**
     * Puts another version of a module in the place of the one there, switched on or off as it was. From then on it is the
     * person's own, and no repair puts the old one back, unless it is just what [kit] has.
     */
    fun swap(v: Volume, module: String, data: ByteArray, kit: Kit?) {
        adopt(v, kit)
        Modules(v).add(module, data)
        mine(v, listOf("ML/modules/$module.mo"), kit)
    }
    /** A computer has put [kit] on the card: from now on there is a list of it, so that what the person changes can be told from what a phone has damaged. */
    internal fun adopt(v: Volume, kit: Kit?) {
        if (kit == null || installed(v) != null) return
        val s = kit.compare(v); if (whose(v, kit, null, s) != Whose.THIS) return
        val other = s.other.toSet(); val m = Manifest.of(kit)
        v.write(LIST, Manifest(m.id, m.name, m.camera, m.files.filterKeys { it !in other }).text().toByteArray())
    }
    /** What is at [paths] now is the person's own and goes off the list, unless [kit] has just the same. */
    internal fun mine(v: Volume, paths: Collection<String>, kit: Kit?) {
        val had = installed(v) ?: return
        val new = LinkedHashMap(had.files)
        for (path in paths) {
            val sum = v.find(path)?.takeIf { !it.dir }?.let { Manifest.sum(v.bytes(it)) }
            val same = had.id == kit?.id && sum != null && kit.files.entries.any { it.key.equals(path, true) && Manifest.sum(it.value) == sum }
            new.keys.filter { it.equals(path, true) }.forEach { new.remove(it) }
            if (same) new[path] = sum!!
        }
        if (new != had.files) v.write(LIST, Manifest(had.id, had.name, had.camera, new).text().toByteArray())
    }
    /** What of [other] differs because the person has put their own there. */
    fun theirs(k: Kit, had: Manifest?, other: List<String>): Set<String> {
        if (had == null || had.id != k.id) return emptySet()
        val list = had.files.keys.mapTo(HashSet()) { it.uppercase() }
        val sums = had.files.mapKeys { it.key.uppercase() }; val its = Manifest.of(k).files
        return other.filterTo(HashSet()) { it.uppercase() !in list || (part(k, it) && sums[it.uppercase()] != its[it]) }
    }

    /** Takes a module off, with everything that only it needs, and off the list. What it has made stays. */
    fun remove(v: Volume, module: String) {
        Modules(v).remove(module)
        val had = installed(v) ?: return
        val its = { p: String -> p.equals("ML/modules/$module.mo", true) || (module == "filmback" && Kit.isFilmback(p)) }
        take(v, had.files.filterKeys(its)); if (module == "filmback") clear(v, "FILMBACK")
        v.write(LIST, Manifest(had.id, had.name, had.camera, had.files.filterKeys { !its(it) }).text().toByteArray())
    }

    /** Drops those of [files] that are still as they were put there. */
    internal fun take(v: Volume, files: Map<String, Manifest.Sum>) {
        for ((p, s) in files) {
            val n = v.find(p)?.takeIf { !it.dir && it.size == s.size } ?: continue
            if (Manifest.sum(v.bytes(n)) == s) v.drop(n)
        }
    }

    /**
     * Takes Magic Lantern off the card, and its mark: a camera that is told to start from a card without anything to start
     * hangs. [m]: the files that may go, from the card's own list or of a build that is known. Null: only the one that starts.
     * What it gives back is what stays, because the app doesn't know it.
     */
    fun uninstall(v: Volume, m: Manifest?, keepSettings: Boolean): List<String> {
        Scripts.clear(v); Flags.write(v, Flags.State.NONE)
        take(v, m?.files.orEmpty())
        for (p in Kit.STRAY + "autoexec.bin" + "ML-SETUP.FIR" + LIST) v.find(p)?.takeIf { !it.dir }?.let { v.drop(it) }
        if (!keepSettings) fresh(v)
        val left = ArrayList<String>()
        for (d in listOf("ML", "FILMBACK")) { left += walk(v, d); clear(v, d) }
        return left.filter { !keepSettings || !Kit.personal(it) }
    }

    /** Empty folders go, the innermost first. */
    private fun clear(v: Volume, path: String, deep: Int = 0) {
        val d = v.find(path)?.takeIf { it.dir } ?: return
        if (deep < 16) for (n in v.list(d).nodes) if (n.dir) clear(v, "$path/${n.name}", deep + 1)
        val again = v.find(path) ?: return
        if (v.list(again).let { it.nodes.isEmpty() && it.troubles.isEmpty() }) v.drop(again)
    }

    private fun walk(v: Volume, path: String, deep: Int = 0): List<String> {
        val d = v.find(path)?.takeIf { it.dir } ?: return emptyList()
        return v.list(d).nodes.flatMap { if (!it.dir) listOf("$path/${it.name}") else if (deep < 16) walk(v, "$path/${it.name}", deep + 1) else emptyList() }
    }

    /** Magic Lantern's settings go, all of them. */
    fun fresh(v: Volume) { for (p in walk(v, SETTINGS)) if (!Photos.isPhoto(p)) v.drop(v.find(p) ?: continue) }

    /** Files that the camera's firmware menu offers to run, but that aren't Magic Lantern's as far as [m] and [kit] know. Canon's own would change the camera. */
    fun strangers(v: Volume, m: Manifest?, kit: Kit?): List<String> = v.list(v.root).nodes.filter { n -> !n.dir && n.name.endsWith(".fir", true) && !n.name.startsWith("._") && !(Kit.installer(n.name, n.size) &&
        (m?.files.orEmpty().keys + kit?.files.orEmpty().keys + "ML-SETUP.FIR" + INSTALLER).any { it.equals(n.name, true) }) }.map { it.name }
    /** Magic Lantern's installer for the first 5D. */
    const val INSTALLER = "5dc.111.ML_INSTALL.fir"
    /** Its installer has done its work, and would turn the camera's boot flag off if it ran again. */
    fun done(v: Volume) { v.find(INSTALLER)?.takeIf { !it.dir && Kit.installer(it.name, it.size) }?.let { v.drop(it) } }

    fun settings(v: Volume): Map<String, ByteArray> = walk(v, SETTINGS).mapNotNull { p -> v.find(p)?.takeIf { it.size < 4_000_000 }?.let { p to v.bytes(it) } }.toMap()

    /** Puts settings back, exactly those: a module that was off then is off again. */
    fun restore(v: Volume, s: Map<String, ByteArray>) {
        val all = s.filterKeys { Kit.personal(it) && ".." !in it.split('/') }
        val keep = all.keys.mapTo(HashSet()) { it.uppercase() }
        for (p in walk(v, SETTINGS)) if (p.uppercase() !in keep) v.find(p)?.let { v.drop(it) }
        for ((p, b) in all) v.write(p, b)
    }

    /** [files]: all that makes this Magic Lantern. [own]: those that no list knows, or that somebody has changed. */
    class Raw(val files: Map<String, ByteArray>, val own: Set<String>, val modules: Map<String, Boolean>, /** What is as [Manifest] says wasn't read. */ val part: Boolean = false)

    /** Reads it off the card, without settings, logs, photos and what Filmback has made. [quick]: a large file that is on the list with its length is taken for unchanged. A small one can be a script or a cropmark that somebody has edited. */
    fun read(v: Volume, m: Manifest? = installed(v), quick: Boolean = false): Raw {
        val known = m?.files.orEmpty().mapKeys { it.key.uppercase() }
        val files = LinkedHashMap<String, ByteArray>(); val own = LinkedHashSet<String>(); var sum = 0L
        // another .fir could be Canon's own firmware
        val root = v.list(v.root).nodes.filter { !it.dir && (it.name.equals("ML-SETUP.FIR", true) || (it.name.uppercase() in known && it.name.endsWith(".fir", true))) && Kit.installer(it.name, it.size) }.map { it.name }
        val all = listOf("autoexec.bin") + root + walk(v, "ML").filter { !Kit.personal(it) && !it.startsWith("ML/LOGS/", true) } +
            walk(v, "FILMBACK").filter { p -> p.uppercase() in known || p.startsWith("FILMBACK/FILMS/", true) || p.uppercase() in setOf("FILMBACK/FILMBACK.BIN", "FILMBACK/FILMS.PAK") }
        for (p in all) {
            if (p.equals(LIST, true) || Kit.STRAY.any { it.equals(p, true) } || Photos.isPhoto(p) || p.substringAfterLast('/').startsWith("._")) continue
            val n = v.find(p)?.takeIf { !it.dir } ?: continue
            if (quick && known[p.uppercase()]?.size == n.size && n.size > SMALL) continue
            sum += n.size; if (sum > 200_000_000) throw CardError("There is too much in Magic Lantern's folder to copy it")
            val b = v.bytes(n); files[p] = b
            if (known[p.uppercase()] != Manifest.sum(b)) own += p
        }
        return Raw(files, own, Modules(v).names(), quick)
    }
}
