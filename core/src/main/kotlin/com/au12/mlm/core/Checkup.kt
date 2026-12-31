package com.au12.mlm.core

import java.io.File
import java.util.BitSet

/**
 * Everything there is to know about a card, and what would have to change on it. The card is only read here.
 * [change]: something else to do on it, once it is in order. It gets the same proof as a repair.
 * [wish]: what is to be done about it. With another wish, a new one is made; [seen] keeps it from reading things twice.
 */
class Checkup(private val card: Blocks, private val choose: (model: String?, v: Volume) -> Kit?, val wish: Wish = Wish(), val seen: Searched = Searched(), private val trace: Trace = Trace(), private val change: ((Volume) -> Unit)? = null) {
    constructor(card: Blocks, kit: Kit?, wish: Wish = Wish(), seen: Searched = Searched(), trace: Trace = Trace(), change: ((Volume) -> Unit)? = null) : this(card, { _, _ -> kit }, wish, seen, trace, change)

    /** What was chosen to go on the card. */
    var kit: Kit? = null; private set

    val overlay = Overlay(card)
    var opening: Opening; private set
    var volume: Volume? = null; private set
    val findings = ArrayList<Finding>()
    var photos = 0; private set
    var files = 0; private set
    var state: Kit.State? = null; private set
    /** [change] was made, in memory. */
    var changed = false; private set
    var flags = Flags.State.NONE; private set
    /** The camera that took the newest photo. */
    var camera: String? = null; private set
    /** The version of Canon's firmware that this camera had then. */
    var firmware: String? = null; private set
    /** Parts of the card's own lists can't be read. Nothing may be changed on it. */
    var incomplete = false; private set
    /** There is much on the card, but nothing on it could be recognized: nothing is repaired then. */
    var strange = false; private set
    /** Nothing can be repaired before the space that belongs to no file has been searched. */
    var needsSearch = false; private set
    /** Bytes that belong to no file, and that nobody has looked at. */
    var unseen = 0L; private set
    /** Bytes that are marked as used, but hold nothing that could be found. */
    var spare = 0L; private set
    /** The largest of these is what a camera sees as free. */
    var free = 0L; private set
    /** Empty folders that a phone has left. */
    var leftovers = 0; private set
    /** Photos that lie in the free space: deleted, or left from before the card was formatted. */
    var older = 0; private set
    /** Where the files and folders begin that are in a folder now, before anything is changed. */
    var placed = BitSet(); private set
    private var before: List<Pair<Node, IntArray>> = emptyList()
    private var guard = BitSet()

    init {
        trace.step("Finding the file system", "${card.sectors} sectors, ${Trace.size(card.sectors * SECTOR)}")
        opening = Opening(overlay, trace)
        if (opening.other == null) opening.volume?.let { v ->
            try {
                val d = opening.shift()
                if (d != 0L && !anyPhoto(v)) {
                    besides = d.takeIf { opening.moveBy(it) } ?: 0
                    // FAT32 has shown a photo already, exFAT only a main folder
                    if (besides != 0L && opening.volume.let { it is ExFat && !anyPhoto(it) } || besides == 0L) { besides = 0; overlay.forget(); opening = Opening(overlay, trace) }
                }
                // new photos have been taken since: then both can't be right, and neither is given up
                else if (d != 0L) findings += Finding("two", Weight.HARMS, "Folders from before lie $d sectors beside this file system. The camera doesn't see the photos in them", "Copy them with \"Recover deleted photos\", then format the card in the camera", false)
            } catch (e: BadPlace) {}
        }
        findings += opening.findings
        val v = opening.volume
        if (v != null && opening.other != null) leave(v, emptyList())
        else if (v == null) trace.say("WARN", "No file system that a camera knows")
        else {
            trace.say("OK", "${v.kind}, clusters of ${v.clusterBytes / 1024} KB", "starts at lba ${v.start}, data at ${v.heap}, clusters 2 to ${v.last}")
            if (opening.unread.isNotEmpty()) leave(v, opening.unread)
            // a repair needed something that can't be read: then there is no repair
            else try { examine(v) } catch (e: BadPlace) { leave(v, listOf(e.lba)) }
        }
        for (f in findings) trace.say(if (f.weight == Weight.SMALL) "NOTE" else "FOUND", f.what, f.tech)
    }

    private var besides = 0L
    /** The card as it is, for reading only. */
    private fun plain(): Volume? { val o = Opening(overlay); if (besides != 0L) o.moveBy(besides); return o.volume.also { overlay.forget() } }

    private fun anyPhoto(v: Volume): Boolean {
        fun walk(d: Node, deep: Int): Boolean = v.list(d).nodes.let { l -> l.any { !it.dir && Photos.isPhoto(it.name) } || (deep < 3 && l.any { it.dir && walk(it, deep + 1) }) }
        return walk(v.root, 0)
    }

    /** Nothing is repaired. What can be read of the card can still be copied. */
    private fun leave(v: Volume, where: Collection<Long>) {
        incomplete = true
        overlay.forget()
        findings.clear()
        if (opening.other != null) findings += opening.findings.filter { it.id == "other" }
        else if (strange) findings += Finding("strange", Weight.STOPS, "Much of the card is in use, but the app can't make out one photo or folder in it, so nothing will be changed on it", "Copy the photos with a search first", false)
        else findings += Finding("unread", Weight.STOPS, "A part of the card's own lists can't be read, so nothing will be changed on it",
            "Check again. If it stays like this, copy your photos to the phone and replace the card", false, "lba " + where.take(8).joinToString())
        volume = plain()?.also { it.soft = true } ?: v
    }

    private fun examine(first: Volume) {
        var v = first
        val d = Doctor(v, trace, wish, seen)
        d.run()
        photos = d.photos; files = d.files
        unseen = d.unseen; spare = d.spare; leftovers = d.leftovers; older = d.older
        if (d.incomplete) return leave(v, v.unread)
        // neither the lists nor a single photo bear out where the app takes the files to be
        if (d.strange || (!d.known && !opening.agrees())) { strange = true; return leave(v, emptyList()) }
        placed = d.placed
        before = d.before.filter { it.second.firstOrNull() !in d.moved }
        guard = d.guard
        findings += d.findings
        if (d.needs) {
            needsSearch = true
            overlay.forget()
            findings.removeAll { it.id == "unmarked" }
            findings += Finding("map", Weight.STOPS, "The card's map of used space is wrong, so new photos could overwrite old ones", "Search the space that belongs to no file, then draw the map again")
            volume = plain()
            return
        }
        // What one repair uncovers, the next one finds
        if (!overlay.isClean) trace.step("Checking the repaired state, still in memory")
        for (round in 0 until 5) {
            val again = Opening(overlay)
            v = again.volume ?: throw CardError("The repair didn't work out. Nothing on the card was changed")
            for (c in 2..v.last) if (guard.get(c) && !v.used(c)) v.doubt.set(c)
            val more = Doctor(v, trace, wish, seen, true)
            more.run()
            guard.andNot(more.released)
            if (more.incomplete) return leave(v, v.unread)
            photos = more.photos; files = more.files
            val new = (again.findings + more.findings).filter { it.fixed }
            if (new.isEmpty()) break
            for (f in new) if (findings.none { it.id == f.id }) findings += f
            if (round == 4) throw CardError("The repair didn't come to an end (${new.joinToString { it.id }}). Nothing on the card was changed")
        }
        // from here on, on a card that is in order
        v = Opening(overlay).volume!!
        for (c in 2..v.last) if (guard.get(c) && !v.used(c)) v.doubt.set(c)
        volume = v
        camera = newestCamera(v)
        flags = Flags.read(v)
        kit = choose(camera, v)
        starting(v, kit)
        free = v.freeClusters().toLong() * v.clusterBytes
        if (!overlay.isClean) { trace.step("Proving that no photo is touched"); prove(v); trace.say("OK", "None of the ${overlay.dirtySectors.size} sectors to write belongs to a photo") }
    }

    private fun newestCamera(v: Volume): String? = Glance.newest(v)?.let { firmware = it.firmware; it.model }

    /** What the app has put on this card before. */
    var had: Manifest? = null; private set

    private fun starting(v: Volume, kit: Kit?) {
        had = OnCard.installed(v)
        if (kit != null && wish.install) files(v, kit)
        change?.let { it(v); changed = true }
        // a camera that is told to start from the card, and finds nothing to start, only hangs
        val starter = v.find("autoexec.bin").let { it != null && !it.dir && it.size > 0 }
        if (flags != Flags.State.START && wish.flags && starter) {
            findings += Finding("flags", Weight.STOPS, "The card isn't bootable: the camera won't start Magic Lantern from it", "Mark it as bootable")
            Flags.write(v, Flags.State.START)
        }
        if (!overlay.isClean) v.finish()
    }

    private fun files(v: Volume, kit: Kit) {
        trace.step("Comparing the files of Magic Lantern", "${kit.files.size} files")
        val all = kit.compare(v, seen.same)
        val out = if (wish.replace) emptySet() else OnCard.leftOut(kit, had, all.missing)
        val theirs = if (wish.replace) emptySet() else OnCard.theirs(kit, had, all.other)
        val s = Kit.State(all.missing.filter { it !in out }, all.other.filter { it !in theirs }, all.stray)
        val whose = OnCard.whose(v, kit, had, s)
        if (whose == OnCard.Whose.OTHER && !wish.replace) {
            findings += if (had != null && had!!.id == kit.id) Finding("ml-own", Weight.SMALL, "${kit.name} on this card isn't the same as the one on this phone. It stays as it is", "Choose it again to bring it up to date", false)
                else Finding("ml-own", Weight.SMALL, "${had?.name ?: "A Magic Lantern that the app doesn't know"} is on this card. It stays as it is", "Choose to replace it, if you want ${kit.name} instead", false)
            return
        }
        state = s
        val need = s.missing + s.other
        val swap = wish.replace && (had == null || had!!.id != kit.id || !wish.settings || wish.films.isNotEmpty() || OnCard.flips(v, kit).isNotEmpty())
        fun some(l: List<String>) = l.take(6).joinToString() + if (l.size > 6) ", and ${l.size - 6} more" else ""
        if (need.isNotEmpty() || s.stray.isNotEmpty() || swap) {
            val room = (2..v.last).count { !v.used(it) && !v.doubt.get(it) }.toLong() * v.clusterBytes
            val bytes = need.sumOf { (kit.files.getValue(it).size + v.clusterBytes - 1L) / v.clusterBytes * v.clusterBytes } + 12L * v.clusterBytes
            if (bytes > room) findings += Finding("full", Weight.STOPS, "The card is too full for Magic Lantern", "Delete something on it: ${(bytes - room) / 1_000_000 + 1} MB are needed", false)
            else {
                val start = need.filter { it.equals("autoexec.bin", true) }
                if (start.isNotEmpty()) findings += if (start[0] in s.missing) Finding("autoexec", Weight.STOPS, "The file that starts Magic Lantern isn't on the card", "Put it there")
                    else Finding("autoexec", Weight.STOPS, "The file that starts Magic Lantern isn't the one from ${kit.name}", "Replace it with the right one")
                val rest = { l: List<String> -> l.filter { !it.equals("autoexec.bin", true) } }
                val ml = { l: List<String> -> rest(l).filter { !Kit.isFilmback(it) } }; val fb = { l: List<String> -> rest(l).filter { Kit.isFilmback(it) } }
                for ((what, id, pick) in listOf(Triple("Magic Lantern", "ml", ml), Triple("Filmback", "fb", fb))) {
                    if (pick(s.missing).isNotEmpty()) findings += Finding("$id-missing", Weight.STOPS, if (pick(s.missing).size == pick(kit.files.keys.toList()).size) "$what isn't on the card" else "Files of $what are missing", "Put them on the card", detail = some(pick(s.missing)))
                    if (pick(s.other).isNotEmpty()) findings += Finding("$id-other", Weight.HARMS, "Files of $what aren't those from ${kit.name}", "Replace them. Your settings and films stay", detail = some(pick(s.other)))
                }
                if (s.stray.isNotEmpty()) findings += Finding("stray", Weight.HARMS, "Something from an earlier start keeps Magic Lantern from loading", "Take it away", detail = some(s.stray))
                if (swap && (whose == OnCard.Whose.OTHER || had != null)) findings += Finding("swap", Weight.SMALL, "${had?.name ?: "The Magic Lantern on this card"} makes room for ${kit.name}", "Put ${kit.name} on the card. Photos stay", true)
                if (wish.replace && !wish.settings) OnCard.fresh(v)
                for (f in wish.films) if (wish.replace) v.find("${Films.FOLDER}/$f")?.takeIf { !it.dir && Films.isFilm(it.name) }?.let { v.drop(it) }
                OnCard.install(v, kit, had, if (wish.replace && !wish.settings) kit.compare(v, seen.same).let { Kit.State(it.missing, it.other, it.stray) } else s, wish.replace)
            }
        }
    }

    /**
     * Nothing may be written where a photo lies, and every photo has to be in a folder afterwards, with the very same
     * place and length. If that isn't so, there is a mistake in here, and the card stays as it is.
     */
    private fun prove(v: Volume) {
        // a repair may only replace what the app itself puts there. A change of modules or settings was asked for
        val mine = (kit?.files?.keys.orEmpty() + had?.files?.keys.orEmpty() + Kit.STRAY + OnCard.LIST + OnCard.STARTERS).mapTo(HashSet()) { it.uppercase() }
        val ours = { p: String -> p.uppercase() in mine || (wish.replace && p.startsWith("ML/", true) && (p.endsWith(".sym", true) || p.endsWith(".en", true) || (!wish.settings && Kit.personal(p)))) || (wish.replace && wish.films.any { p.equals("${Films.FOLDER}/$it", true) }) || (change != null && (p.startsWith("ML/", true) || p.startsWith("FILMBACK/", true))) || p.startsWith("Android/", true) || p.startsWith("LOST.DIR/", true) || p.startsWith("LOST+FOUND/", true) || p.substringAfterLast('/').lowercase() in Doctor.MARKS }
        val holds = { n: Node -> !ours(n.path) || (Photos.isPhoto(n.name) && !(n.path.uppercase() in mine && OnCard.inside(n.path))) }
        val keep = BitSet()
        for ((n, c) in before) if (holds(n)) for (x in c) keep.set(x)
        for (s in overlay.dirtySectors) if (s >= v.heap) {
            val c = ((s - v.heap) / v.clusterSectors).toInt() + 2
            if (keep.get(c) || guard.get(c)) trace.say("FAIL", "A sector of a photo would have been written", "lba $s, cluster $c, ${if (keep.get(c)) before.firstOrNull { c in it.second }?.first?.path else "in the free space"}")
            if (keep.get(c) || guard.get(c)) throw CardError("This repair would have touched a photo. Nothing on the card was changed", s)
        }
        val after = HashMap<Int, IntArray>()
        fun walk(d: Node, deep: Int) { for (n in v.list(d).nodes) if (n.dir) { if (deep < 24) walk(n, deep + 1) } else if (n.first != 0) after[n.first] = v.chain(n).clusters }
        walk(v.root, 0)
        var lost = 0
        for ((n, c) in before) if (c.isNotEmpty() && holds(n) && after[c[0]]?.let { a -> a.size >= c.size && c.indices.all { a[it] == c[it] } } != true) lost++
        if (lost > 0) throw CardError("This repair would have lost $lost files. Nothing on the card was changed")
    }

    val issues get() = findings.filter { it.weight != Weight.SMALL }
    val changes get() = overlay.changes()
    val healthy get() = !incomplete && !needsSearch && overlay.isClean && findings.none { it.weight != Weight.SMALL }

    fun plan(file: File, label: String, files: Boolean = false): Journal = Journal.plan(card, changes, volume?.heap ?: 0, label, file, files = files)
}

/** Searches the whole card for photos, when no folder leads to them any more. Only reads. */
class Rescue(private val card: Blocks) {
    class Hit(val ending: String, val at: Long, val size: Long)

    /** Goes through the card. [found] is called for every photo; when [stop] says so, it ends. */
    fun search(from: Long = 0, found: (Hit) -> Unit, progress: (Float) -> Unit = {}, stop: () -> Boolean = { false }, /** For the practice card, which knows where it is empty. */ next: (Long) -> Long = { it }) {
        val n = 256
        val b = ByteArray(n * SECTOR)
        var s = from
        while (s < card.sectors && !stop()) {
            s = next(s); if (s >= card.sectors) break
            val k = minOf(n.toLong(), card.sectors - s).toInt()
            try { card.read(s, k, b) } catch (e: CardError) { s += k; continue }
            var skip = 0L
            for (i in 0 until k) {
                val o = i * SECTOR
                val hit = Photos.starts(b, o)
                if (!hit) continue
                val left = (card.sectors - s - i) * SECTOR
                val m = try { Photos.measure(source(s + i), left) } catch (e: CardError) { null } ?: continue
                if (m.size < 4096) continue
                found(Hit(m.ending, s + i, m.size))
                skip = i + (m.size + SECTOR - 1) / SECTOR
                break
            }
            s += if (skip > 0) skip else k.toLong()
            progress(s.toFloat() / card.sectors)
        }
    }

    fun source(lba: Long) = Photos.Source { at, n ->
        val a = lba + at / SECTOR; val skip = (at % SECTOR).toInt()
        val k = minOf((skip + n + SECTOR - 1L) / SECTOR, card.sectors - a).toInt()
        if (k <= 0) ByteArray(0) else card.read(a, k).let { it.copyOfRange(skip, minOf(it.size, skip + n)) }
    }
}
