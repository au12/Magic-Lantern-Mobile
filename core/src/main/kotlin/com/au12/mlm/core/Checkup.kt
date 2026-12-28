package com.au12.mlm.core

import java.io.File
import java.util.BitSet

/** Everything there is to know about a card, and what has to change on it. The card is only read here. */
class Checkup(private val card: Blocks, private val choose: (model: String?, v: Volume) -> Kit?, private val step: (String) -> Unit = {}) {
    constructor(card: Blocks, kit: Kit?, step: (String) -> Unit = {}) : this(card, { _, _ -> kit }, step)

    /** What was chosen to go on the card. */
    var kit: Kit? = null; private set

    val overlay = Overlay(card)
    val opening: Opening
    var volume: Volume? = null; private set
    val findings = ArrayList<Finding>()
    var photos = 0; private set
    var files = 0; private set
    var state: Kit.State? = null; private set
    var flags = Flags.State.NONE; private set
    /** The camera that took the newest photo. */
    var camera: String? = null; private set
    private var before: List<Pair<Node, IntArray>> = emptyList()

    init {
        step("Finding the card's files")
        opening = Opening(overlay)
        findings += opening.findings
        opening.volume?.let { examine(it) }
    }

    private fun examine(first: Volume) {
        var v = first
        val d = Doctor(v, step)
        d.run()
        before = d.before.filter { it.second.firstOrNull() !in d.moved }
        findings += d.findings
        photos = d.photos; files = d.files
        // What one repair uncovers, the next one finds
        for (round in 0 until 5) {
            val again = Opening(overlay)
            v = again.volume ?: throw CardError("The repair didn't work out. Nothing on the card was changed")
            val more = Doctor(v)
            more.run()
            photos = more.photos; files = more.files
            val new = (again.findings + more.findings).filter { it.fixed }
            if (new.isEmpty()) break
            for (f in new) if (findings.none { it.id == f.id }) findings += f
            if (round == 4) throw CardError("The repair didn't come to an end (${new.joinToString { it.id }}). Nothing on the card was changed")
        }
        // from here on, on a card that is in order
        v = Opening(overlay).volume!!
        volume = v
        camera = newestCamera(v)
        flags = Flags.read(v)
        kit = choose(camera, v)
        kit?.let { starting(v, it) }
        step("Making sure that no photo changes")
        prove(v)
    }

    private fun newestCamera(v: Volume): String? {
        val dcim = v.find("DCIM") ?: return null
        val all = v.list(dcim).nodes.filter { it.dir }.flatMap { v.list(it).nodes }.filter { !it.dir && Photos.isPhoto(it.name) }.sortedByDescending { it.time }
        for (n in all.take(5)) try { Photos.about(v.source(n), n.size)?.model?.let { return it } } catch (e: CardError) {}
        return null
    }

    private fun starting(v: Volume, kit: Kit) {
        step("Comparing Magic Lantern and Filmback")
        val s = kit.compare(v)
        state = s
        val need = s.missing + s.other
        fun some(l: List<String>) = l.take(6).joinToString() + if (l.size > 6) ", and ${l.size - 6} more" else ""
        if (need.isNotEmpty() || s.stray.isNotEmpty()) {
            val room = v.freeClusters().toLong() * v.clusterBytes
            val bytes = need.sumOf { (kit.files.getValue(it).size + v.clusterBytes - 1L) / v.clusterBytes * v.clusterBytes } + 12L * v.clusterBytes
            if (bytes > room) findings += Finding("full", Weight.STOPS, "The card is too full for Magic Lantern", "Delete something on it: ${(bytes - room) / 1_000_000 + 1} MB are needed", false)
            else {
                val start = need.filter { it.equals("autoexec.bin", true) }
                if (start.isNotEmpty()) findings += if (start[0] in s.missing) Finding("autoexec", Weight.STOPS, "The file that starts Magic Lantern isn't on the card", "Put it there")
                    else Finding("autoexec", Weight.STOPS, "The file that starts Magic Lantern is damaged or from another version", "Replace it with the right one")
                val rest = { l: List<String> -> l.filter { !it.equals("autoexec.bin", true) } }
                val ml = { l: List<String> -> rest(l).filter { !Kit.isFilmback(it) } }; val fb = { l: List<String> -> rest(l).filter { Kit.isFilmback(it) } }
                for ((what, id, pick) in listOf(Triple("Magic Lantern", "ml", ml), Triple("Filmback", "fb", fb))) {
                    if (pick(s.missing).isNotEmpty()) findings += Finding("$id-missing", Weight.STOPS, if (pick(s.missing).size == pick(kit.files.keys.toList()).size) "$what isn't on the card" else "Files of $what are missing", "Put them on the card", detail = some(pick(s.missing)))
                    if (pick(s.other).isNotEmpty()) findings += Finding("$id-other", Weight.HARMS, "Files of $what are damaged or from another version", "Replace them. Your settings and films stay", detail = some(pick(s.other)))
                }
                if (s.stray.isNotEmpty()) findings += Finding("stray", Weight.HARMS, "Something from an earlier start keeps Magic Lantern from loading", "Take it away", detail = some(s.stray))
                kit.install(v, s)
            }
        }
        if (flags != Flags.State.START) {
            findings += Finding("flags", Weight.STOPS, "The card isn't marked as one that a camera may start from", "Mark it")
            Flags.write(v, Flags.State.START)
        }
        if (!overlay.isClean) v.finish()
    }

    /**
     * Nothing may be written where a photo lies, and every photo has to be in a folder afterwards, with the very same
     * place and length. If that isn't so, there is a mistake in here, and the card stays as it is.
     */
    private fun prove(v: Volume) {
        val ours = { p: String -> p.startsWith("ML/", true) || p.startsWith("FILMBACK/", true) || !p.contains('/') || p.startsWith("Android/", true) || p.startsWith("LOST.DIR/", true) || p.startsWith("LOST+FOUND/", true) }
        val keep = BitSet()
        for ((n, c) in before) if (Photos.isPhoto(n.name) || !ours(n.path)) for (x in c) keep.set(x)
        for (s in overlay.dirtySectors) if (s >= v.heap) {
            val c = ((s - v.heap) / v.clusterSectors).toInt() + 2
            if (keep.get(c)) throw CardError("This repair would have touched a photo. Nothing on the card was changed", s)
        }
        val after = HashMap<Int, IntArray>()
        fun walk(d: Node, deep: Int) { for (n in v.list(d).nodes) if (n.dir) { if (deep < 24) walk(n, deep + 1) } else if (n.first != 0) after[n.first] = v.chain(n).clusters }
        walk(v.root, 0)
        var lost = 0
        for ((n, c) in before) if (c.isNotEmpty() && (Photos.isPhoto(n.name) || !ours(n.path)) && after[c[0]]?.let { a -> a.size >= c.size && c.indices.all { a[it] == c[it] } } != true) lost++
        if (lost > 0) throw CardError("This repair would have lost $lost files. Nothing on the card was changed")
    }

    val issues get() = findings.filter { it.weight != Weight.SMALL }
    val changes get() = overlay.changes()
    val healthy get() = overlay.isClean && findings.none { it.weight != Weight.SMALL }

    fun plan(file: File, label: String): Journal = Journal.plan(card, changes, volume?.heap ?: 0, label, file)
}

/** Searches the whole card for photos, when no folder leads to them any more. Only reads. */
class Rescue(private val card: Blocks) {
    class Hit(val ending: String, val at: Long, val size: Long)

    /** Goes through the card. [found] is called for every photo; when [stop] says so, it ends. */
    fun search(from: Long = 0, found: (Hit) -> Unit, progress: (Float) -> Unit = {}, stop: () -> Boolean = { false }) {
        val n = 256
        val b = ByteArray(n * SECTOR)
        var s = from
        while (s < card.sectors && !stop()) {
            val k = minOf(n.toLong(), card.sectors - s).toInt()
            try { card.read(s, k, b) } catch (e: CardError) { s += k; continue }
            var skip = 0L
            for (i in 0 until k) {
                val o = i * SECTOR
                val hit = b.text(o + 4, 4) == "ftyp" || b.be32(o) ushr 8 == 0xFFD8FFL || (b.text(o, 4) == "II*\u0000" && b.text(o + 8, 2) == "CR")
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
