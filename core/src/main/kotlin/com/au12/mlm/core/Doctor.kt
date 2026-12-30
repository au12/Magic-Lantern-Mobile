package com.au12.mlm.core

/** What somebody wants done about a card. The file system itself is always repaired as a whole: its parts hang together. */
data class Wish(
    /** How much space without a file is searched for lost photos, in bytes that turn out to be free. 0: only a quick look. */
    val search: Long = 0,
    /** Put the photos back that were found in no folder. If not, their place stays reserved. */
    val restore: Boolean = true,
    /** Take away the empty folders that a phone has left. */
    val phone: Boolean = true,
    /** Make space free that is marked as used, but where nothing was found. */
    val release: Boolean = false,
    /** Put back photos from the free space as well: deleted ones, or everything from before the card was formatted. Needs [search]. */
    val deleted: Boolean = false,
    val install: Boolean = true,
    val flags: Boolean = true,
    /** Put the chosen Magic Lantern on the card even if another one is there. Never done by a repair. */
    val replace: Boolean = false,
    /** Together with [replace]: Magic Lantern's settings on the card stay as they are. If not, the new one brings its own, or starts fresh. */
    val settings: Boolean = true,
    /** Together with [replace]: films that go off the card, by their file names. */
    val films: Set<String> = emptySet(),
) { companion object { const val ALL = Long.MAX_VALUE } }

/** What was seen in space that belongs to no file. Kept from one plan to the next, so that nothing is read twice. */
class Searched {
    class Hit(val clusters: IntArray, val size: Long, val ending: String, val deleted: Boolean = false)
    /** Clusters whose beginning was read, or that belong to something that was found. */
    val looked = java.util.BitSet()
    /** They may be a part of something that can't be measured. They stay reserved. */
    val kept = java.util.BitSet()
    /** What begins like a photo or a folder, but perhaps couldn't be put together. */
    val odd = java.util.BitSet()
    /** They belong to a photo or a folder that was found. */
    val covered = java.util.BitSet()
    val hits = ArrayList<Hit>()
    val folders = ArrayList<Int>()
    /** The [folders] that lay in free space. */
    val deleted = java.util.BitSet()
    var bytes = 0L
    /** Clusters that are in use, but hold nothing the app knows. */
    var unknown = 0
    /** Photos in free space: deleted in the camera, or dropped by a phone or by formatting. Null: nobody has looked yet. */
    var old: ArrayList<IntArray>? = null
    /** Files of a kit that were read and are as they should be: which one, and where it lies. */
    val same = HashSet<String>()
}

/**
 * Finds what is wrong with a card's file system and repairs it, in the overlay: the card itself is not touched here.
 *
 * What it never does: change a photo's content, throw away an entry that still leads to something, or guess in a way
 * that could cost a photo. Where two files claim the same place, both get what is there. Where a piece of the card's
 * own lists can't be read, it repairs nothing.
 *
 * [again]: it is only making sure that nothing is left to do.
 */
class Doctor(private val v: Volume, private val trace: Trace = Trace(), private val wish: Wish = Wish(), private val seen: Searched = Searched(), private val again: Boolean = false) {
    /** A list or a folder couldn't be read completely. */
    var incomplete = false; private set
    /** Much is on the card, but not one thing on it could be recognized. Then it is the app that is wrong about it. */
    var strange = false; private set
    /** At least one photo or folder is really there, where the lists say. */
    var known = false; private set
    /** The list of used space is so wrong that it can only be made anew, and that needs a search first. */
    var needs = false; private set
    /** Bytes that belong to no file and weren't looked at. */
    var unseen = 0L; private set
    /** Bytes that are marked as used, but where nothing was found. */
    var spare = 0L; private set
    /** Empty folders that a phone has left. */
    var leftovers = 0; private set
    /** Clusters that belong to nobody and may hold something. None of them may be written to. */
    val guard = java.util.BitSet()
    /** A folder that came back, and what in it isn't a photo: it isn't free space any more, and can be written to. */
    val released = java.util.BitSet()
    private var back = false
    val findings = ArrayList<Finding>()
    private val owner = IntArray(v.last + 1)
    private val nodes = ArrayList<Node?>().apply { add(null) }
    private val chains = ArrayList<IntArray>().apply { add(IntArray(0)) }
    private val short = ArrayList<Int>()
    private val longer = ArrayList<Int>()
    private val crossed = ArrayList<Int>()
    private val folders = ArrayList<Node>()
    var files = 0; private set
    var photos = 0; private set
    var orphans = 0; private set
    /** The files as they were found: where each lies on the card. */
    val before = ArrayList<Pair<Node, IntArray>>()
    /** Where the files and folders begin that are in a folder now. */
    val placed = java.util.BitSet()
    /** First clusters of files that got a place of their own, because another file claimed theirs too. */
    val moved = HashSet<Int>()

    private fun note(id: String, w: Weight, what: String, fix: String, fixed: Boolean = true, detail: String = "") {
        findings += Finding(id, w, what, fix, fixed, detail)
    }

    fun run() {
        v.soft = true
        try { all() } finally { v.soft = false }
    }

    private fun all() {
        val x = v as? ExFat
        if (!again) trace.step("Reading the folders", "${v.kind}, ${v.last - 1} clusters of ${v.clusterBytes / 1024} KB")
        if (v is Fat32) {
            val d = v.tablesDiffer()
            if (d > 0) { v.levelTables(); note("tables", Weight.HARMS, "The card's two lists of what lies where don't agree", "Use the better one for both", detail = "$d sectors") }
        }
        if (v.table[v.root.first].let { it == 0 || it == BAD || it == TORN }) {
            suspect(v.root.first)
            v.link(v.root.first, END)
            note("root", Weight.STOPS, "The main folder has lost its end", "Close it properly")
        }
        val guessed = x?.mapGuessed == true
        if (x != null && guessed) note("map", Weight.STOPS, "The card has lost the map of which parts are taken", "It is still there: enter it again")
        walk(v.root)
        grow()
        if (x != null && guessed) x.enterMap() // not before the main folder is in order, or it goes with the junk around it
        for ((i, n) in nodes.withIndex()) if (n != null) chains[i].firstOrNull()?.let { if (it > 0) placed.set(it) }
        for ((i, n) in nodes.withIndex()) if (n != null && !n.dir) before += n to chains[i]
        if (v.unread.isNotEmpty()) { incomplete = true; return }
        if (!again) { trace.say("OK", "$files files in ${folders.size} folders, $photos of them photos"); trace.step("Following every file") }
        // the main folder is lost, and the map says that the card is as good as empty: more likely both are damaged
        val bare = x != null && guessed && (2..v.last).count { v.used(it) && owner[it] == 0 } < 64
        val gone = x != null && !x.mapGood
        val lies = x != null && guessed && !gone && !bare && mapLies()
        if (x != null && !gone) syncMap(x)
        val owned = owner.count { it != 0 && it != SYSTEM }
        val wrong = gone || bare || lies || (x != null && unmarked * 20 > owned)
        mendShort()
        if (x != null && !gone) syncMap(x)
        uncut()
        squatters()
        for ((dir, n) in broken) if (n != null) stillThere(dir, n)?.let { (cl, _) -> for (c in cl) { seen.looked.set(c); seen.covered.set(c) } }
        search(wrong)
        if (!again && files == 0 && seen.hits.isEmpty() && seen.folders.isEmpty() && seen.unknown >= 64) { strange = true; return }
        known = seen.hits.isNotEmpty() || seen.folders.isNotEmpty() || before.any { (n, c) -> c.isNotEmpty() && Photos.isPhoto(n.name) && Photos.headFits(n.name, head(c[0])) }
        if (needs) return
        if (x != null && wrong) redraw(x, gone)
        else settle()
        if (x != null) capitals(x)
        for (c in 2..v.last) if (owner[c] == 0 && (v.used(c) || v.doubt.get(c))) guard.set(c)
        if (!again) olderPhotos()
        if (!again) trace.step("Planning the repairs")
        restore()
        mendCrossed()
        mendLonger()
        if (x != null) syncMap(x)
        phoneFolders()
        doubles()
        if (v.unread.isNotEmpty()) { incomplete = true; return }
        val empty = nodes.filter { it != null && !it.dir && it.size == 0L && Photos.isPhoto(it.name) }
        if (empty.isNotEmpty()) note("empty", Weight.SMALL, "${empty.size} photos in the list have no content any more", "Search for deleted photos, under Photos, finds them if they are still on the card", false, empty.take(6).joinToString { it!!.path })
        if (!v.tidy) note("untidy", Weight.SMALL, "The card was pulled out while something was still using it", "Mark it as put away properly")
        if (v is Fat32 && !v.infoGood()) note("info", Weight.SMALL, "The note about free space is damaged", "Write it again")
        if (findings.any { it.fixed }) v.finish()
    }

    /** The main folder is lost: is the map still right? Not if it calls a folder free, but not the files in it. */
    private fun mapLies(): Boolean {
        fun free(c: Int) = v.valid(c) && owner[c] == 0 && !v.used(c)
        fun held(c: Int) = v.valid(c) && owner[c] == 0 && v.used(c)
        return (2..minOf(v.last, 3000)).any { c -> free(c) && head(c).let { h -> when {
            h.isEmpty() -> false
            v.looksLikeFolder(h.copyOf(SECTOR)) -> v.list(node(c)).nodes.any { held(it.first) && (it.dir || Photos.headFits(it.name, head(it.first))) }
            startsPhoto(h) -> held(c + 1) && !startsSomething(head(c + 1)) && !blank(head(c + 1))
            else -> false
        } } }
    }

    // ---- exFAT's own two files

    /** Draws the map anew. What wasn't looked at is marked as taken: nobody can say that it is free. */
    private fun redraw(x: ExFat, gone: Boolean) {
        val near = x.root.first
        if (gone) x.newMap { c -> owner[c] == 0 && !seen.covered.get(c) && !seen.kept.get(c) &&
            // where cameras put it: right at the beginning, before the main folder
            (seen.looked.get(c) || (c < near && near < 600 && !startsSomething(head(c)))) }
        for (c in x.mapOwn()) owner[c] = SYSTEM
        val t = java.util.BitSet()
        for (c in 2..v.last) if (owner[c] != 0 || seen.covered.get(c) || seen.kept.get(c) || !seen.looked.get(c)) t.set(c)
        x.setMap(t)
        if (gone) x.enterMap()
        findings.removeAll { it.id == "unmarked" }
        val free = v.freeClusters().toLong() * v.clusterBytes
        note("map", Weight.STOPS, "The map of which parts of the card are taken is ${if (gone) "gone" else "wrong"}, so new photos could have overwritten old ones",
            "Draw it again from the files that are there" + (if (unseen > 0) ". ${Trace.size(free)} become free, the rest stays reserved until it was searched" else ""),
            detail = if (gone) "" else "$unmarked clusters of files were marked as free")
    }

    /** The map is right, or there is none: only single places need a decision. */
    private fun settle() {
        var n = 0L
        for (c in 2..v.last) {
            if (owner[c] != 0) continue
            val used = v.used(c)
            if (!used && !doubtful.get(c)) continue
            if (seen.covered.get(c)) { if (!used) v.doubt.set(c); continue }
            if (!seen.looked.get(c)) { if (!used) { if (v is Fat32 && many) v.mark(c, true) else v.doubt.set(c) }; continue }
            if (seen.kept.get(c)) { if (!used) v.mark(c, true); continue }
            if (used) { n++; if (wish.release) v.mark(c, false) }
        }
        spare = n * v.clusterBytes
        if (wish.release && n > 0) note("release", Weight.HARMS, "${Trace.size(spare)} are marked as used, but no file is there", "Make them free")
    }

    /** After everything that is used is known: a new table must not land on a photo. */
    private fun capitals(x: ExFat) {
        if (!x.capsGood()) {
            if (v.unread.isNotEmpty()) return
            x.newCaps(); for (c in x.capsOwn()) owner[c] = SYSTEM; note("caps", Weight.STOPS, "The table that the card reads names with is damaged", "Put the standard one in its place")
        }
        else if (!x.systemChained()) { x.chainUp(x.mapOwn()); x.chainUp(x.capsOwn()); note("system-chain", Weight.STOPS, "The way to the card's own two files is broken", "Join it again") }
    }

    /** Clusters that look free, but lie in a part of the card's list that was damaged. */
    private val doubtful = java.util.BitSet()
    private val suspects = java.util.BitSet()
    private var many = false
    private val per = if (v is ExFat) 8 * SECTOR else SECTOR / 4
    /** The sector of the list that says something about [c] can't be believed. */
    private fun suspect(c: Int) { if (v.valid(c)) suspects.set(if (v is ExFat) (c - 2) / per else c / per) }
    private fun group(s: Int): IntRange { val from = s * per + if (v is ExFat) 2 else 0; return maxOf(2, from)..minOf(v.last, from + per - 1) }

    private var unmarked = 0
    // what was put back once, and perhaps taken away again as a phone's leftover, isn't put back in the next round
    private val oldFolders = if (again) seen.folders.size else 0
    private val oldHits = if (again) seen.hits.size else 0
    private fun syncMap(x: ExFat) {
        var n = 0
        for (c in 2..v.last) if (owner[c] != 0 && !v.used(c)) { if (owner[c] != SYSTEM) suspect(c); v.mark(c, true); n++ }
        unmarked += n
        if (n > 0 && findings.none { it.id == "unmarked" }) note("unmarked", Weight.HARMS, "Parts of your files were marked as free space, so new photos could have overwritten them", "Mark them as taken", detail = "$n clusters")
    }

    // ---- through all folders

    private fun claim(n: Node): Int {
        val id = nodes.size
        val ch = v.chain(n)
        nodes += n; chains += ch.clusters
        var cross = false
        var own = ch.clusters
        for (i in own.indices) if (owner[own[i]] == id) { own = own.copyOf(i); break } else if (owner[own[i]] != 0) cross = true else owner[own[i]] = id
        chains[id] = own
        if (n.dir || !Photos.isPhoto(n.name)) for (c in own) { guard.clear(c); if (back) released.set(c) } // Magic Lantern's own files may be replaced
        if (v is Fat32 && !ch.whole) suspect(if (own.isEmpty()) n.first else own.last())
        if (cross) crossed += id
        else if (!ch.whole || own.size < ch.clusters.size) short += id
        else if (ch.longer) longer += id
        return id
    }

    private fun walk(from: Node) {
        if (from.parent == null) {
            if (v is ExFat) for (c in v.mapOwn() + v.capsOwn()) owner[c] = SYSTEM
            val ch = v.chain(from)
            for (c in ch.clusters) if (owner[c] == 0) owner[c] = SYSTEM
        }
        through(ArrayDeque(listOf(from)))
    }

    private fun through(todo: ArrayDeque<Node>) {
        while (todo.isNotEmpty()) {
            val d = todo.removeFirst()
            trace.check()
            folders += d
            val l = v.list(d)
            var fresh = l
            if (l.troubles.isNotEmpty()) { mendFolder(d, l.troubles); fresh = v.list(d) }
            // one wrong bit makes a file of a folder, or a folder of a photo. What is in it knows better
            val turned = fresh.nodes.filter { n -> v.valid(n.first) && if (n.dir) Photos.isPhoto(n.name) && ((v is ExFat && n.size % v.clusterBytes != 0L) || Photos.headFits(n.name, head(n.first))) else '.' !in n.name && n.size > 0 && head(n.first).let { it.isNotEmpty() && v.looksLikeFolder(it.copyOf(SECTOR)) } }
            if (turned.isNotEmpty()) {
                for (n in turned) { v.turn(n, !n.dir); once("kind", Weight.STOPS, "The card calls a folder a file, or a photo a folder", "Say again what it is", n.path) }
                fresh = v.list(d)
            }
            for (n in fresh.nodes) {
                if (v is ExFat && n.dir && n.size % v.clusterBytes != 0L) { // a folder is as long as its clusters
                    n.size = v.clustersFor(n.size).toLong() * v.clusterBytes; n.valid = n.size; v.update(n)
                    once("kind", Weight.STOPS, "The card calls a folder a file, or a photo a folder", "Say again what it is", n.path)
                }
                take(n, todo)
            }
        }
    }

    private fun take(n: Node, todo: ArrayDeque<Node>): Int {
                if (!n.dir && n.size == 0L && n.first != 0) { // what it leads to is looked at with everything else that no folder knows
                    n.first = 0; n.contiguous = false; v.update(n)
                    once("nothing", Weight.HARMS, "An empty file claims a place on the card", "Take the claim away", n.path)
                }
                val id = claim(n)
                if (n.dir) { if (id !in crossed && chains[id].isNotEmpty() && depth(n) < 24) todo += n }
                else { files++; if (Photos.isPhoto(n.name)) photos++ }
                return id
    }

    /**
     * When a card is plugged into a phone, Android runs a repair of its own (fsck.exfat -y). Where it takes a chain for
     * broken, it cuts the file or the folder there and calls the rest free space. What was in the rest is still there.
     * A folder that was cut is full to its last entry, and goes on in the next cluster.
     */
    private fun grow() {
        if (v !is ExFat) return
        for (d in folders.toList()) {
            val had = v.chain(d).clusters
            var end = (had.lastOrNull() ?: continue); var more = 0
            while (more < 64 && end + 1 <= v.last && !taken(end + 1)) {
                if (try { v.dev.read(v.lba(end) + v.clusterSectors - 1).u8(SECTOR - 32) == 0 } catch (e: CardError) { true }) break
                if (!goesOn(head(end + 1))) break
                if (!d.contiguous) v.link(end, end + 1)
                end++; more++
                if (!d.contiguous) v.link(end, END)
                v.mark(end, true)
            }
            if (more == 0) continue
            val id = if (d.parent == null) SYSTEM else owner[had[0]]
            for (c in end - more + 1..end) { owner[c] = id; guard.clear(c) }
            if (id != SYSTEM) { chains[id] = chains[id] + IntArray(more) { end - more + 1 + it }; d.size = chains[id].size.toLong() * v.clusterBytes; d.valid = d.size; v.update(d) }
            var l = v.list(d)
            if (l.troubles.isNotEmpty()) { mendFolder(d, l.troubles); l = v.list(d) }
            val todo = ArrayDeque<Node>(); val was = files; val from = nodes.size
            for (n in l.nodes) if (n.slot + n.slots > had.size * v.clusterBytes / 32) take(n, todo)
            through(todo)
            // it called their clusters free, too
            for (i in from until nodes.size) if (nodes[i] != null && i !in crossed) for (c in chains[i]) v.mark(c, true)
            once("cut-folder", Weight.STOPS, "A folder was cut short, so the camera doesn't see all photos in it", "Give it back its other part", "${d.path.ifEmpty { "/" }}, ${files - was} files")
        }
    }
    private fun goesOn(h: ByteArray): Boolean {
        if (h.isEmpty() || h.u8(0) and 0x80 == 0) return false
        for (i in 0 until 16) { val t = h.u8(i * 32); if (t == 0) return (i * 32 until SECTOR).all { h[it] == 0.toByte() }; if (t and 0x7f !in listOf(0x05, 0x40, 0x41)) return false }
        return true
    }

    /** A phone's own repair puts photos there, under a number. */
    private fun rescued(n: Node) = n.parent?.parent?.parent == null && n.parent?.name.orEmpty().uppercase().let { it in RESCUED || FOUND.matches(it) }

    /** Photos that were cut the same way end exactly with a cluster, but say themselves that they are longer. */
    private fun uncut() {
        for ((id, n) in nodes.withIndex()) {
            if (n == null || n.dir || n.size <= 0 || n.size % v.clusterBytes != 0L || id in crossed || !(Photos.isPhoto(n.name) || rescued(n))) continue
            val have = chains[id]
            if (have.size != v.clustersFor(n.size) || have.indices.any { have[it] != have[0] + it }) continue
            val most = if (Photos.isClip(n.name)) v.last else (300_000_000L / v.clusterBytes).toInt()
            var k = have.size
            while (k < most && have[0] + k <= v.last && !taken(have[0] + k)) k++
            if (k == have.size) continue
            val row = IntArray(k) { have[0] + it }; val room = k.toLong() * v.clusterBytes
            val m = measure(Node("", false, row[0], room, Long.MAX_VALUE, false, null, 0, 0), row, room) ?: continue
            if (m.size <= n.size) continue
            val whole = row.copyOf(v.clustersFor(m.size))
            for (c in whole) { owner[c] = id; v.mark(c, true) }
            chains[id] = whole; n.size = m.size; n.valid = m.size; n.contiguous = false
            v.chainUp(whole); v.update(n)
            once("cut-photo", Weight.HARMS, "Photos were cut short, but the rest of them is still there", "Give them back their full length", n.path)
        }
    }

    /**
     * Are there photos in the free space? They begin where another file ends. On a card without any photo, its
     * beginning is looked at too: it may have been formatted by mistake. Nothing is written over what is found.
     */
    private fun olderPhotos() {
        val l = seen.old ?: ArrayList<IntArray>().also { l ->
            seen.old = l
            trace.step("Looking for older photos in the free space")
            fun free(c: Int) = owner[c] == 0 && !v.used(c) && !seen.covered.get(c)
            var reads = 0; var c = 2; val most = if (photos == 0) 4500 else 1500
            while (c <= v.last && reads < most) {
                if (!free(c) || !(c == 2 || !free(c - 1) || (photos == 0 && reads < 3000) || l.lastOrNull()?.last() == c - 1)) { c++; continue }
                val h = head(c); reads++
                if (startsPhoto(h)) {
                    var k = 1; val room = (4_000_000_000L / v.clusterBytes).toInt()
                    while (k < room && c + k <= v.last && owner[c + k] == 0 && !seen.covered.get(c + k)) k++
                    val row = IntArray(k) { c + it }
                    val m = measure(Node("", false, c, k.toLong() * v.clusterBytes, Long.MAX_VALUE, false, null, 0, 0), row, k.toLong() * v.clusterBytes)
                    if (m != null) { l += row.copyOf(v.clustersFor(m.size)); c += l.last().size; continue }
                }
                c++
            }
            if (l.isEmpty()) trace.say("OK", "None found", "$reads places looked at") else trace.say("INFO", "${l.size}${if (reads >= most) " or more" else ""} deleted photos are still there. Nothing will be written over them", "$reads places looked at")
        }
        for (p in l) if (p.all { owner[it] == 0 }) { older++; for (c in p) { guard.set(c); if (!v.used(c)) v.doubt.set(c) } }
    }
    /** Photos in free space, as far as somebody has looked. */
    var older = 0; private set
    private fun depth(n: Node): Int { var d = 0; var p = n.parent; while (p != null) { d++; p = p.parent }; return d }

    private fun mendFolder(d: Node, troubles: List<EntryTrouble>) {
        val gone = ArrayList<EntryTrouble.Broken>()
        for (t in troubles) when (t) {
            is EntryTrouble.Sum -> { v.mendSum(d, t); once("sum", Weight.STOPS, "Some files' names and sizes don't match their check sums", "Work the sums out again", t.node.path) }
            is EntryTrouble.Gap -> { v.fillGap(d, t.at, t.count); once("gap", Weight.STOPS, "A piece of a folder was wiped, which hides the files behind it", "Close the gap, so that the camera sees all of them again", d.toString()) }
            is EntryTrouble.Broken -> gone += t
        }
        if (gone.isEmpty()) { v.clearTail(d); return }
        // the entries go first: what they lead to is put in again under a proper name, if it isn't lost already
        for (t in gone) v.blank(d, t.at, t.count)
        v.clearTail(d)
        once("entry", Weight.STOPS, "Some entries of a folder can't be read", "Take them out, and keep every file that they still lead to", "$d: ${gone.size}")
        for (t in gone) broken += Triple(d, t.node, t)
    }
    private val broken = ArrayList<Triple<Node, Node?, EntryTrouble.Broken>>()

    private val counted = HashMap<String, Int>()
    private fun once(id: String, w: Weight, what: String, fix: String, where: String, fixed: Boolean = true) {
        counted[id] = (counted[id] ?: 0) + 1
        val i = findings.indexOfFirst { it.id == id }
        if (i < 0) note(id, w, what, fix, fixed, where)
        else if (findings[i].detail.length < 300) findings[i] = Finding(id, findings[i].weight, what, fix, fixed && findings[i].fixed, findings[i].detail + ", " + where)
    }

    private fun taken(c: Int) = owner[c] != 0

    // ---- chains

    private fun mendShort() {
        for (id in short) {
            val n = nodes[id]!!
            val have = chains[id]
            if (n.dir) {
                if (v is Fat32) { // a folder ends where its chain does
                    if (have.isEmpty()) { gone(id, n); continue }
                    v.link(have.last(), END)
                    once("chain", Weight.STOPS, CHAIN, CHAIN_FIX, n.path); continue
                }
                if (have.isEmpty()) { gone(id, n); continue }
                n.size = have.size.toLong() * v.clusterBytes; n.valid = n.size
                v.update(n); if (!n.contiguous) v.link(have.last(), END)
                once("chain", Weight.STOPS, CHAIN, CHAIN_FIX, n.path)
                continue
            }
            val want = v.clustersFor(n.size)
            val at = if (have.isNotEmpty()) have[0] else n.first
            // Cameras write a photo in one piece: where the chain breaks, it goes on right behind
            var k = have.size; var marked = true
            val row = have.indices.all { have[it] == at + it }
            if (row && v.valid(at)) while (k < want && at + k <= v.last && !taken(at + k) && (v is ExFat || v.table[at + k].let { it <= 0 || it == at + k + 1 })) { if (!v.used(at + k) || (v is ExFat && !v.mapGood)) marked = false; k++ }
            val whole = IntArray(want) { at + it }
            val sure = { measure(n, whole, n.size)?.size == n.size }
            if (row && k == want && (if (marked && have.isNotEmpty()) true else if (marked) Photos.headFits(n.name, head(at)) else sure())) {
                for (c in whole) owner[c] = id
                chains[id] = whole
                n.contiguous = false; n.first = at
                for (c in whole) v.mark(c, true)
                v.chainUp(whole); v.update(n)
                once("chain", Weight.STOPS, CHAIN, CHAIN_FIX, n.path)
            } else {
                n.first = if (have.isEmpty()) 0 else have[0]; n.size = minOf(n.size, have.size.toLong() * v.clusterBytes); n.valid = minOf(n.valid, n.size)
                if (have.isNotEmpty()) v.link(have.last(), END)
                v.update(n)
                once("cut", Weight.STOPS, "Some files stop before their end. The missing part is not on the card any more", "Keep the part that is there and say its true length", n.path)
            }
        }
    }

    private fun gone(id: Int, n: Node) {
        v.drop(n, false); nodes[id] = null; folders.remove(n)
        once("folder", Weight.STOPS, "An entry leads to a folder that isn't there", "Take it out, and look for the folder's files", n.path)
    }

    private fun mendLonger() {
        for (id in longer) {
            val n = nodes[id] ?: continue
            if (chains[id].isEmpty()) continue
            v.link(chains[id].last(), END)
            once("chain", Weight.STOPS, CHAIN, CHAIN_FIX, n.path)
        }
    }

    /** A small file that points at a whole photo which has no entry of its own: the photo keeps the place. */
    private fun squatters() {
        val busy = crossed.flatMapTo(HashSet()) { id -> chains[id].map { owner[it] } }
        // Android's repair leaves a place that two files claim to the first one, and says that the other is empty
        val empty = nodes.withIndex().filter { (_, n) -> n != null && !n.dir && n.size == 0L && Photos.isPhoto(n.name) }.toMutableList()
        for ((id, n) in nodes.toList().withIndex()) {
            if (n == null || n.dir || n.first == 0 || Photos.isPhoto(n.name) || rescued(n) || id in crossed || id in busy || !v.valid(n.first)) continue
            val h = head(n.first)
            val own = empty.filter { (_, p) -> Photos.headFits(p!!.name, h) }
            if (own.isEmpty() && !Photos.headFits("a.cr3", h) && !Photos.headFits("a.cr2", h)) continue
            var k = 0
            while (n.first + k <= v.last && owner[n.first + k].let { it == 0 || it == id }) k++
            val row = IntArray(k) { n.first + it }
            val m = measure(Node("", false, n.first, k.toLong() * v.clusterBytes, Long.MAX_VALUE, false, null, 0, 0), row, k.toLong() * v.clusterBytes) ?: continue
            if (m.size <= n.size && own.isEmpty()) continue
            for (c in chains[id]) if (owner[c] == id) owner[c] = 0
            chains[id] = IntArray(0); n.first = 0; n.size = 0; n.valid = 0; n.contiguous = false
            v.update(n)
            val whole = row.copyOf(v.clustersFor(m.size))
            for (c in whole) v.mark(c, true)
            if (own.size == 1) { // only one photo has lost its place: it was here
                val (at, p) = own[0]; empty.remove(own[0])
                for (c in whole) owner[c] = at
                chains[at] = whole; p!!.first = whole[0]; p.size = m.size; p.valid = m.size; p.contiguous = false
                v.chainUp(whole); v.update(p)
            } else if (again && wish.restore) { // by now it is known what is free
                val put = v.attach(found(), nextLost(m.ending), false, whole, m.size)
                claimNew(put); files++; photos++
            }
            once("squatter", Weight.HARMS, "Another file has taken a photo's place in the list", "Give the photo its place back", n.path)
        }
    }

    private var copied = 0L
    private fun mendCrossed() {
        for (id in crossed) {
            val n = nodes[id]!!
            val mine = chains[id]
            val other = nodes.getOrNull(owner[mine[0]])
            val same = other != null && other !== n && chains[owner[mine[0]]].contentEquals(mine)
            if (n.dir || (same && other!!.name.equals(n.name, true) && other.parent === n.parent)) {
                // the same thing listed twice
                v.drop(n, false); nodes[id] = null
                if (!n.dir) { files--; if (Photos.isPhoto(n.name)) photos-- }
                once("twice", Weight.STOPS, "Something is listed twice", "Keep it once", n.path)
                continue
            }
            val want = v.clustersFor(n.size)
            val whole = v.chain(n).clusters
            // a photo stays where it is, and it is the other file that moves
            val others = whole.map { owner[it] }.filter { it != id && it != 0 }.distinct()
            if (Photos.isPhoto(n.name) && others.all { o -> nodes.getOrNull(o)?.let { !it.dir && !Photos.isPhoto(it.name) } == true && chains[o].size < 1000 }) try {
                for (o in others) {
                    val from = chains[o]; val c = v.allocate(from.size); val x = nodes[o]!!
                    for (i in c.indices) { v.dev.write(v.lba(c[i]), v.clusterSectors, v.dev.read(v.lba(from[i]), v.clusterSectors)); owner[c[i]] = o }
                    for (y in from) if (owner[y] == o) owner[y] = LOST
                    if (from.isNotEmpty()) moved += from[0]
                    chains[o] = c; x.first = c.firstOrNull() ?: 0; x.contiguous = false; v.update(x)
                }
                for (y in whole) owner[y] = id
                chains[id] = whole; n.contiguous = false; v.chainUp(whole); v.update(n)
                once("crossed", Weight.STOPS, "Two files claim the same place on the card", "Give each its own copy of what is there", n.path)
                continue
            } catch (e: CardFull) { }
            copied += whole.size.toLong() * v.clusterBytes
            if (copied > 120_000_000) {
                once("crossed-many", Weight.STOPS, "Many files claim the same places on the card", "Too much for one repair. Copy your photos to the phone first", n.path, false)
                continue
            }
            try {
                val c = v.allocate(whole.size)
                for (i in c.indices) { v.dev.write(v.lba(c[i]), v.clusterSectors, v.dev.read(v.lba(whole[i]), v.clusterSectors)); owner[c[i]] = id }
                for (x in whole) if (owner[x] == id) owner[x] = LOST
                chains[id] = c
                n.first = c[0]; n.contiguous = false; if (whole.size < want) { n.size = whole.size.toLong() * v.clusterBytes; n.valid = minOf(n.valid, n.size) }
                v.update(n); moved += whole[0]
                once("crossed", Weight.STOPS, "Two files claim the same place on the card", "Give each its own copy of what is there", n.path)
            } catch (e: CardError) {
                once("crossed", Weight.STOPS, "Two files claim the same place on the card", "They can't be separated. Copy your photos to the phone, delete some on the card, and try again", n.path, false)
            }
        }
    }

    // ---- what belongs to nobody

    private fun found(): Node {
        foundFolder?.let { return it }
        val dcim = dcim()
        val have = v.list(dcim).nodes
        have.firstOrNull { it.dir && it.name.endsWith("FOUND", true) }?.let { foundFolder = it; return it }
        val n = (100..999).first { k -> have.none { it.name.startsWith("$k") } }
        return v.mkdir(dcim, "${n}FOUND").also { claimNew(it); foundFolder = it }
    }
    private var foundFolder: Node? = null
    private fun dcim(): Node {
        val n = v.list(v.root).nodes.firstOrNull { it.name.equals("DCIM", true) }
        if (n?.dir == true) return n
        // a file has the name that the camera wants for its folder
        if (n != null) { val c = v.chain(n).clusters; v.drop(n, false); v.attach(v.root, "DCIM-FILE", false, c, n.size); once("names", Weight.STOPS, "Two files in a folder have the same name", "Give one of them a new name", n.path) }
        return v.mkdir(v.root, "DCIM").also { claimNew(it) }
    }
    private fun claimNew(n: Node) { nodes += n; chains += v.chain(n).clusters; for (c in chains.last()) owner[c] = nodes.size - 1 }

    private var lostNames: HashSet<String>? = null
    private var lostAt = 0
    private fun nextLost(ending: String): String {
        val have = lostNames ?: v.list(found()).nodes.mapTo(HashSet()) { it.name.uppercase().substringBeforeLast('.') }.also { lostNames = it }
        while (true) { val a = "LOST%04d".format(++lostAt); if (have.add(a)) return "$a.$ending" }
    }

    /** The first 4 KB of a cluster. Empty: it can't be read. */
    private fun head(c: Int): ByteArray = try { ByteArray(minOf(8, v.clusterSectors) * SECTOR).also { v.dev.peek(v.lba(c), it.size / SECTOR, it) } } catch (e: CardError) { ByteArray(0) }
    private fun blank(h: ByteArray) = h.isNotEmpty() && (h[0] == 0.toByte() || h[0] == (-1).toByte()) && h.all { it == h[0] }
    /** A photo or a clip begins here. */
    private fun startsPhoto(h: ByteArray) = Photos.starts(h)
    private fun startsSomething(h: ByteArray) = h.isEmpty() || startsPhoto(h) || v.looksLikeFolder(h.copyOf(SECTOR))

    /** How long is the photo there? Null as well if a part of it that says so can't be read. */
    private fun measure(n: Node, clusters: IntArray, max: Long): Photos.Found? {
        v.soft = false
        return try { Photos.measure(v.source(n, clusters), max) } catch (e: CardError) { null } finally { v.soft = true }
    }

    /**
     * Looks at what belongs to nobody, one cluster after the other, for photos and folders. A quick look is always
     * taken, and mostly it is all there is to do. More than that only if somebody has asked for it, because on a
     * large card it takes many minutes.
     */
    private fun search(wrong: Boolean) {
        val todo = java.util.BitSet(); val free = java.util.BitSet()
        if (!wrong) { var s = suspects.nextSetBit(0); while (s >= 0) { for (c in group(s)) if (owner[c] == 0 && !v.used(c)) doubtful.set(c); s = suspects.nextSetBit(s + 1) } }
        for (c in 2..v.last) if (owner[c] == 0 && v.table[c] != BAD && !seen.looked.get(c)) {
            val used = v.used(c) && !(v is ExFat && !v.mapGood)
            if (used || wrong || doubtful.get(c)) { todo.set(c); if (!used) free.set(c) }
        }
        val gone = java.util.BitSet() // what is free, and only looked at because somebody wants deleted photos back
        if (wish.deleted && !again) for (c in 2..v.last) if (owner[c] == 0 && v.table[c] != BAD && !seen.looked.get(c) && !todo.get(c)) { gone.set(c); todo.set(c) }
        val once = java.util.BitSet()
        // something was in the way of these, perhaps a folder that is gone by now
        if (again) { var n = 0; var c = seen.odd.nextSetBit(2); while (c in 2..v.last && n++ < 2000) { if (owner[c] == 0 && !seen.covered.get(c)) { seen.looked.clear(c); seen.kept.clear(c); todo.set(c); once.set(c) }; c = seen.odd.nextSetBit(c + 1) } }
        many = v is Fat32 && doubtful.cardinality() > LITTLE
        val total = todo.cardinality().toLong()
        orphans = total.toInt()
        if (total == 0L) return
        val rest = if (again && total > 500) total - once.cardinality() else 0L
        if (rest > 0) { unseen = rest * v.clusterBytes; if (once.isEmpty) return; todo.and(once) }
        if (!again) trace.step("Looking for lost photos", "${Trace.size(total * v.clusterBytes)} belong to no file")
        var reads = 0; var passed = 0L; var freed = 0L; var tail = false; var blanks = 0; var ended = false
        val enough = if (wish.search == 0L || wish.search == Wish.ALL) Long.MAX_VALUE else wish.search / v.clusterBytes
        var c = todo.nextSetBit(2)
        var before = c
        while (c >= 0) {
            if (seen.covered.get(c)) { tail = false; todo.clear(c); passed++; before = c + 1; c = todo.nextSetBit(c + 1); continue }
            if (if (wish.search == 0L) reads >= LITTLE else (reads >= LITTLE && freed >= enough)) { ended = true; break }
            if (c != before) tail = false // somebody's file lies in between
            (if (enough < total) trace.beat(freed, enough, { "$it, ${seen.hits.size + seen.folders.size} found" }) { "cluster $c of ${v.last}, lba ${v.lba(c)}" } else trace.beat(passed, total, { "$it, ${seen.hits.size + seen.folders.size} found" }) { "cluster $c of ${v.last}, lba ${v.lba(c)}" })
            val h = head(c); reads++
            seen.looked.set(c); passed++
            var next = c + 1
            if (h.isNotEmpty() && v.looksLikeFolder(h.copyOf(SECTOR))) seen.odd.set(c)
            when {
                h.isEmpty() -> { if (!gone.get(c)) seen.kept.set(c); tail = false }
                v.looksLikeFolder(h.copyOf(SECTOR)) && credible(c, wrong || gone.get(c)) -> { tail = false; if (gone.get(c)) seen.deleted.set(c) }
                startsPhoto(h) -> {
                    tail = true; blanks = 0
                    // the last one: a part of it is marked as taken, and another part as free
                    for (run in listOf(run(c), row(c) { todo.get(it) && !seen.covered.get(it) }, row(c) { !seen.covered.get(it) }).sortedByDescending { if (gone.get(c)) it.size else 0 }) {
                        val room = run.size.toLong() * v.clusterBytes
                        val m = measure(Node("", false, c, room, Long.MAX_VALUE, false, null, 0, 0), run, room) ?: continue
                        val cl = run.copyOf(v.clustersFor(m.size))
                        for (x in cl) { seen.looked.set(x); seen.covered.set(x) }
                        seen.hits += Searched.Hit(cl, m.size, m.ending, gone.get(c)); seen.bytes += m.size
                        trace.say("FOUND", "A lost photo, ${m.ending}, ${Trace.size(m.size)}", "cluster $c")
                        tail = false
                        break
                    }
                    if (tail && !gone.get(c)) seen.kept.set(c)
                    if (tail) seen.odd.set(c)
                }
                blank(h) -> { if (++blanks >= 3) tail = false; if (free.get(c)) freed++ }
                tail -> { blanks = 0; if (!free.get(c) && !gone.get(c)) seen.unknown++; if (!gone.get(c)) seen.kept.set(c) }
                else -> { blanks = 0; if (free.get(c)) freed++ else if (!gone.get(c)) seen.unknown++ }
            }
            todo.clear(c)
            before = next
            c = todo.nextSetBit(next)
        }
        val left = (2..v.last).count { todo.get(it) && !gone.get(it) && !seen.covered.get(it) }.toLong()
        unseen = (left + rest) * v.clusterBytes
        if (ended && wish.search == 0L) {
            trace.say("INFO", "${Trace.size(unseen)} more belong to no file. Searching them takes about ${Trace.time(left * 17 / 10_000)}")
            if (wrong || many) needs = true
        } else if (!again) trace.say("OK", "${seen.hits.size + seen.folders.size} lost photos and folders found" + if (unseen > 0) ", ${Trace.size(unseen)} not looked at" else "")
    }

    /** Is there a folder at [f] whose files are really there? Then nobody has to measure them. */
    private fun credible(f: Int, wrong: Boolean): Boolean {
        val n = node(f)
        val had = v.unread.size
        val inside = v.list(n).nodes
        if (v.unread.size > had) { v.unread.clear(); return false }
        val own = v.chain(n).clusters
        if (own.any { taken(it) || seen.covered.get(it) }) return false
        val alive = inside.filter { x -> v.valid(x.first) && !taken(x.first) && !seen.covered.get(x.first) }
        if (alive.isEmpty() || alive.size * 2 < inside.size) return false
        // where the map is lost, folders from before the last formatting turn up as well
        val try16 = alive.filter { !it.dir && Photos.isPhoto(it.name) }.let { l -> if (l.size <= 16) l else List(16) { i -> l[i * l.size / 16] } }
        val good = try16.count { Photos.headFits(it.name, head(it.first)) }
        if (good * 10 < try16.size * (if (wrong) 9 else 5)) return false
        for (c in own) { seen.looked.set(c); seen.covered.set(c) }
        for (x in alive) if (!x.dir) {
            val cl = if (v is ExFat) v.chain(x).clusters else v.chain(x).let { ch -> if (ch.whole) ch.clusters else IntArray(minOf(v.clustersFor(x.size), v.last - x.first + 1)) { x.first + it } }
            if (cl.none { taken(it) }) for (y in cl) { seen.looked.set(y); seen.covered.set(y) }
        }
        seen.folders += f
        trace.say("FOUND", "A lost folder with ${inside.size} files", "cluster $f")
        return true
    }

    private fun fits(dir: Node, name: String) = name.isNotEmpty() && name.length <= 60 && name == name.trim() && name.all { it >= ' ' && it !in "\"*/:<>?\\|" && it.code < 0x7f } &&
        v.list(dir).nodes.none { it.name.equals(name, true) }

    /** The clusters of a file whose entry was damaged, if there still is something to lead to. */
    private fun stillThere(dir: Node, n: Node): Pair<IntArray, Photos.Found?>? {
        if (n.dir || n.size <= 0 || n.size > v.bytes || !v.valid(n.first)) return null
        val c = v.chain(n)
        if (!c.whole || c.clusters.any { taken(it) || !v.used(it) }) return null
        val m = measure(n, c.clusters, n.size)
        return if (m == null && !fits(dir, n.name)) null else c.clusters to m
    }

    /** Puts back what was found. */
    private fun restore() {
        // nothing new may land on what was found, least of all the folder that it is going to be in
        var k = seen.covered.nextSetBit(2)
        while (k in 2..v.last) { if (owner[k] == 0 && !v.used(k)) v.doubt.set(k); k = seen.covered.nextSetBit(k + 1) }
        // Files whose entry could not be read, but which still said where they are
        for ((dir, n) in broken) {
            val (cl, m) = stillThere(dir, n ?: continue) ?: continue
            for (c in cl) { v.doubt.clear(c); v.mark(c, true) } // first, or a new folder could be put there
            val put = if (fits(dir, n.name)) v.attach(dir, n.name, false, cl, n.size) else v.attach(found(), nextLost(m!!.ending), false, cl, n.size)
            claimNew(put); files++; if (Photos.isPhoto(put.name)) photos++
            once("lost", Weight.HARMS, STRAY, LOST_FIX, put.path)
        }
        if (!wish.restore || (unseen > 0 && wish.search == 0L)) return
        // Folders first: they know their files' names. And those with folders in them before the others
        for (f in seen.folders.drop(oldFolders).filter { wish.deleted || !seen.deleted.get(it) }.map { f -> f to v.list(node(f)).nodes.count { it.dir } }.sortedByDescending { it.second }) if (!taken(f.first)) backFolder(f.first)
        for (h in seen.hits.drop(oldHits)) {
            trace.check()
            if (h.clusters.any { taken(it) } || (h.deleted && !wish.deleted)) continue
            for (c in h.clusters) { v.doubt.clear(c); v.mark(c, true) } // first, or a new folder could be put there
            val put = v.attach(found(), nextLost(h.ending), false, h.clusters, h.size)
            claimNew(put); files++; photos++
            once("lost", Weight.HARMS, STRAY, LOST_FIX, put.path)
        }
    }

    /** The clusters from [c], one after the other, as long as [fits]. */
    private fun row(c: Int, fits: (Int) -> Boolean): IntArray {
        var n = 0
        while (c + n <= v.last && (n == 0 || (!taken(c + n) && fits(c + n)))) n++
        return IntArray(n) { c + it }
    }

    /** The clusters from [c] that belong together and to nobody. */
    private fun run(c: Int): IntArray {
        return if (v is Fat32 && v.table[c] != 0) v.chain(Node("", true, c, 0, 0, false, null, 0, 0)).clusters.takeWhile { !taken(it) && !seen.covered.get(it) }.toIntArray()
            else row(c) { v.used(it) && !seen.covered.get(it) }
    }

    private fun node(f: Int): Node {
        if (v is Fat32) return Node("", true, f, 0, 0, false, v.root, 0, 0)
        // how many clusters does it go on for? As long as the next one begins with an entry
        var n = 1
        while (n < 64 && f + n <= v.last && !taken(f + n) && head(f + n).let { it.isNotEmpty() && it.u8(0) in listOf(0x85, 0xC0, 0xC1) } &&
            try { v.dev.read(v.lba(f + n - 1) + v.clusterSectors - 1).u8(SECTOR - 32) != 0 } catch (e: CardError) { false }) n++
        return Node("", true, f, n.toLong() * v.clusterBytes, n.toLong() * v.clusterBytes, true, v.root, 0, 0)
    }

    private fun backFolder(f: Int) {
        val n = node(f)
        val inside = v.list(n).nodes
        val cl = v.chain(n).clusters
        if (cl.any { taken(it) }) return
        for (c in cl) { v.doubt.clear(c); guard.clear(c); released.set(c); v.mark(c, true) }
        val names = inside.map { it.name.uppercase() }
        val top = v.list(v.root).nodes.map { it.name.uppercase() }
        val (dir, name) = when {
            inside.any { it.dir && Regex("\\d{3}\\w{5}").matches(it.name) } && "DCIM" !in top -> v.root to "DCIM"
            "MODULES" in names && "ML" !in top -> v.root to "ML"
            "FILMS" in names && "FILMBACK" !in top -> v.root to "FILMBACK"
            inside.any { Photos.isPhoto(it.name) } -> {
                val dcim = dcim()
                val have = v.list(dcim).nodes.map { it.name.take(3) }
                dcim to "${(100..999).first { "$it" !in have }}CANON"
            }
            else -> v.root to (0..999).map { "FOUND.%03d".format(it) }.first { it !in top }
        }
        val put = v.attach(dir, name, true, cl, 0)
        val was = files
        val id = nodes.size; nodes += put; chains += cl; for (c in cl) owner[c] = id
        short.clear()
        back = true; walk(put); back = false
        if (v is ExFat) syncMap(v)
        else for (c in 2..v.last) if (owner[c] != 0) v.doubt.clear(c)
        mendShort()
        once("lost-folder", Weight.STOPS, "A whole folder was lost, with everything in it", "Put it back", "${put.path}: ${files - was} files")
    }

    // ---- what a phone leaves behind

    private fun phoneFolders() {
        fun count(d: Node, depth: Int = 0): Int = v.list(d).nodes.sumOf { if (it.dir) { if (depth > 8) 1 else count(it, depth + 1) } else if (it.name.lowercase() in MARKS || it.size == 0L) 0 else 1 }
        fun clear(d: Node) { for (x in v.list(d).nodes) if (x.dir) clear(x) else v.drop(x); v.drop(d) }
        fun back(x: Node) {
            val c = v.chain(x)
            if (!c.whole) return
            val m = measure(x, c.clusters, x.size) ?: return
            v.drop(x, false)
            val put = v.attach(found(), nextLost(m.ending), false, c.clusters,
                // such a repair only knows whole clusters: the photo knows its own length
                if (x.size % v.clusterBytes == 0L) m.size.coerceIn((c.clusters.size - 1L) * v.clusterBytes + 1, x.size) else x.size)
            once("phone-photos", Weight.HARMS, "The phone tried a repair of its own, and gave photos a place or a name with which the camera doesn't see them", "Move them back to the photos", put.path)
        }
        // of two files with one name, it calls the second FILE0000001.CHK
        if (wish.restore) for (d in folders.toList()) if (v.valid(d.first)) for (x in v.list(d).nodes.filter { !it.dir && it.size > 0 && CHK.matches(it.name) }) back(x)
        for (n in v.list(v.root).nodes.filter { it.dir && (it.name.uppercase() in PHONE || FOUND.matches(it.name)) }) {
            if (wish.restore && (n.name.uppercase() in RESCUED || FOUND.matches(n.name))) {
                // A phone's own repair puts what it finds there, without a proper name. Cameras don't look there
                for (x in v.list(n).nodes.filter { !it.dir && !Photos.isPhoto(it.name) && it.size > 0 }) back(x)
            }
            val again = v.list(v.root).nodes.firstOrNull { it.name == n.name } ?: continue
            if (count(again) > 0) continue
            leftovers++
            if (wish.phone) { clear(again); once("phone", Weight.SMALL, "The phone left empty folders of its own on the card", "Take them away", n.name) }
        }
    }

    private fun doubles() {
        for (d in folders.toList()) {
            val seen = HashSet<String>()
            for (n in v.list(d).nodes) {
                if (seen.add(n.name.lowercase())) continue
                val base = n.name.substringBeforeLast('.'); val end = n.name.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }
                val all = v.list(d).nodes.map { it.name.lowercase() }
                val name = (2..999).map { "$base-$it$end" }.first { it.lowercase() !in all }
                val c = v.chain(n).clusters
                v.drop(n, false); v.attach(d, name, n.dir, c, if (n.dir) 0 else n.size)
                once("names", Weight.STOPS, "Two files in a folder have the same name", "Give one of them a new name", n.path)
            }
        }
    }

    companion object {
        private const val SYSTEM = Int.MAX_VALUE
        private const val LOST = Int.MAX_VALUE - 1
        /** So many looks are taken without asking: some seconds. */
        const val LITTLE = 5000
        private const val CHAIN = "The way from one part of a file to the next is broken"
        private const val CHAIN_FIX = "Join the parts again"
        private const val STRAY = "Some photos are on the card, but in no folder"
        /** Android makes these on every card that it opens. */
        private val PHONE = setOf("ANDROID", "ALARMS", "AUDIOBOOKS", "DOCUMENTS", "DOWNLOAD", "MOVIES", "MUSIC", "NOTIFICATIONS", "PICTURES", "PODCASTS", "RECORDINGS", "RINGTONES", "LOST.DIR", "LOST+FOUND", ".ANDROID_SECURE", ".TRASHES", ".TRASH", "SYSTEM VOLUME INFORMATION", ".THUMBNAILS")
        val MARKS = setOf(".nomedia", ".database_uuid")
        private val FOUND = Regex("FOUND\\.\\d{3}")
        private val CHK = Regex("FILE\\d{4,7}\\.CHK", RegexOption.IGNORE_CASE)
        private val RESCUED = setOf("LOST.DIR", "LOST+FOUND")
        private const val LOST_FIX = "Put them back, where the camera can see them"
    }
}
