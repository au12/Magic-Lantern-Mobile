package com.au12.mlm.core

/**
 * Finds what is wrong with a card's file system and repairs it, in the overlay: the card itself is not touched here.
 *
 * What it never does: change a photo's content, throw away an entry that still leads to something, or guess in a way
 * that could cost a photo. Where two files claim the same place, both get what is there.
 */
class Doctor(private val v: Volume, private val step: (String) -> Unit = {}) {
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
    /** First clusters of files that got a place of their own, because another file claimed theirs too. */
    val moved = HashSet<Int>()

    private fun note(id: String, w: Weight, what: String, fix: String, fixed: Boolean = true, detail: String = "") {
        findings += Finding(id, w, what, fix, fixed, detail)
    }

    fun run() {
        v.soft = true
        step("Reading the folders")
        if (v is ExFat) system(v)
        if (v is Fat32) {
            val d = v.tablesDiffer()
            if (d > 0) { v.levelTables(); note("tables", Weight.HARMS, "The card's two lists of what lies where don't agree", "Use the better one for both", detail = "$d sectors") }
        }
        if (v.table[v.root.first].let { it == 0 || it == BAD || it == TORN }) {
            v.link(v.root.first, END)
            note("root", Weight.STOPS, "The main folder has lost its end", "Close it properly")
        }
        walk(v.root)
        for ((i, n) in nodes.withIndex()) if (n != null && !n.dir) before += n to chains[i]
        if (v is ExFat) { syncMap(v); capitals(v) }
        step("Following every file")
        mendShort()
        if (v is ExFat) syncMap(v)
        step("Looking for lost files")
        squatters()
        lost()
        mendCrossed()
        mendLonger()
        if (v is ExFat) syncMap(v)
        phoneFolders()
        doubles()
        if (v.bad.isNotEmpty()) note("worn", Weight.HARMS, "${v.bad.size} places on the card can't be read", "Copy your photos to the phone soon, and replace this card", false,
            v.bad.take(8).joinToString())
        if (!v.tidy) note("untidy", Weight.SMALL, "The card was pulled out while something was still using it", "Mark it as put away properly")
        if (v is Fat32 && !v.infoGood()) note("info", Weight.SMALL, "The note about free space is damaged", "Write it again")
        if (findings.any { it.fixed }) v.finish()
        v.soft = false
    }

    // ---- exFAT's own two files

    private fun system(x: ExFat) {
        if (x.mapGuessed) { x.enterMap(); note("map", Weight.STOPS, "The card has lost the map of which parts are taken", "It is still there: enter it again") }
        if (!x.mapGood) {
            // Everything that is used has to be known first
            walk(v.root)
            val used = owner.copyOf()
            x.capsOwn().forEach { used[it] = 1 }
            x.newMap { used[it] != 0 }
            java.util.Arrays.fill(owner, 0); nodes.subList(1, nodes.size).clear(); chains.subList(1, chains.size).clear()
            short.clear(); longer.clear(); crossed.clear(); folders.clear(); files = 0; photos = 0
            note("map", Weight.STOPS, "The map of which parts of the card are taken is gone", "Draw it again from the files that are there")
        }
    }

    /** After everything that is used is known: a new table must not land on a photo. */
    private fun capitals(x: ExFat) {
        if (!x.capsGood()) { x.newCaps(); for (c in x.capsOwn()) owner[c] = SYSTEM; note("caps", Weight.STOPS, "The table that the card reads names with is damaged", "Put the standard one in its place") }
        else if (!x.systemChained()) { x.chainUp(x.mapOwn()); x.chainUp(x.capsOwn()); note("system-chain", Weight.STOPS, "The way to the card's own two files is broken", "Join it again") }
    }

    private var unmarked = 0
    private fun syncMap(x: ExFat) {
        var n = 0
        for (c in 2..v.last) if (owner[c] != 0 && !v.used(c)) { v.mark(c, true); n++ }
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
        val todo = ArrayDeque(listOf(from))
        while (todo.isNotEmpty()) {
            val d = todo.removeFirst()
            folders += d
            val l = v.list(d)
            var fresh = l
            if (l.troubles.isNotEmpty()) { mendFolder(d, l.troubles); fresh = v.list(d) }
            for (n in fresh.nodes) {
                if (!n.dir && n.size == 0L && n.first != 0) { // what it leads to is looked at with everything else that no folder knows
                    n.first = 0; n.contiguous = false; v.update(n)
                    once("nothing", Weight.HARMS, "An empty file claims a place on the card", "Take the claim away", n.path)
                }
                val id = claim(n)
                if (n.dir) { if (id !in crossed && chains[id].isNotEmpty() && depth(n) < 24) todo += n }
                else { files++; if (Photos.isPhoto(n.name)) photos++ }
            }
        }
    }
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
            if (row && v.valid(at)) while (k < want && at + k <= v.last && !taken(at + k) && (v is ExFat || v.table[at + k].let { it <= 0 || it == at + k + 1 })) { if (!v.used(at + k)) marked = false; k++ }
            val whole = IntArray(want) { at + it }
            val sure = { Photos.measure(v.source(n, whole), n.size)?.size == n.size }
            if (row && k == want && (if (marked && have.isNotEmpty()) true else if (marked) Photos.headFits(n.name, v.bytes(n, 0, 32, whole)) else sure())) {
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
        for ((id, n) in nodes.withIndex()) {
            if (n == null || n.dir || n.first == 0 || Photos.isPhoto(n.name) || id in crossed || id in busy || !v.valid(n.first)) continue
            val h = try { v.dev.read(v.lba(n.first)) } catch (e: CardError) { continue }
            if (!Photos.headFits("a.cr3", h) && !Photos.headFits("a.cr2", h)) continue
            var k = 0
            while (n.first + k <= v.last && owner[n.first + k].let { it == 0 || it == id }) k++
            val row = IntArray(k) { n.first + it }
            val m = Photos.measure(v.source(Node("", false, n.first, k.toLong() * v.clusterBytes, Long.MAX_VALUE, false, null, 0, 0), row), k.toLong() * v.clusterBytes) ?: continue
            if (m.size <= n.size) continue
            for (c in chains[id]) if (owner[c] == id) owner[c] = 0
            chains[id] = IntArray(0); n.first = 0; n.size = 0; n.valid = 0; n.contiguous = false
            v.update(n)
            once("squatter", Weight.HARMS, "Another file has taken a photo's place in the list", "Give the photo its place back", n.path)
        }
    }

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
            try {
                val c = v.allocate(whole.size)
                for (i in c.indices) { v.dev.write(v.lba(c[i]), v.clusterSectors, v.dev.read(v.lba(whole[i]), v.clusterSectors)); owner[c[i]] = id }
                for (x in whole) if (owner[x] == id) owner[x] = LOST
                chains[id] = c
                n.first = c[0]; n.contiguous = false; if (whole.size < want) { n.size = whole.size.toLong() * v.clusterBytes; n.valid = minOf(n.valid, n.size) }
                v.update(n); moved += whole[0]
                once("crossed", Weight.STOPS, "Two files claim the same place on the card", "Give each its own copy of what is there", n.path)
            } catch (e: CardFull) {
                once("crossed", Weight.STOPS, "Two files claim the same place on the card", "There is no room to separate them. Copy your photos to the phone, delete some on the card, and try again", n.path, false)
            }
        }
    }

    // ---- what belongs to nobody

    private fun found(): Node {
        foundFolder?.let { return it }
        val dcim = v.find("DCIM") ?: v.mkdir(v.root, "DCIM").also { claimNew(it) }
        val have = v.list(dcim).nodes
        have.firstOrNull { it.dir && it.name.endsWith("FOUND", true) }?.let { foundFolder = it; return it }
        val n = (100..999).first { k -> have.none { it.name.startsWith("$k") } }
        return v.mkdir(dcim, "${n}FOUND").also { claimNew(it); foundFolder = it }
    }
    private var foundFolder: Node? = null
    private fun claimNew(n: Node) { nodes += n; chains += v.chain(n).clusters; for (c in chains.last()) owner[c] = nodes.size - 1 }

    private fun nextLost(ending: String): String {
        val have = v.list(found()).nodes.map { it.name.uppercase() }.toSet()
        return (1..9999).map { "LOST%04d".format(it) }.first { a -> have.none { it.startsWith("$a.") } } + "." + ending
    }

    private fun lost() {
        // Files whose entry could not be read, but which still said where they are
        for ((dir, n, t) in broken) {
            if (n == null || n.dir || n.size <= 0 || n.size > v.bytes || !v.valid(n.first)) continue
            val c = v.chain(n)
            if (!c.whole || c.clusters.any { taken(it) || !v.used(it) }) continue
            val src = v.source(n, c.clusters)
            val m = Photos.measure(src, n.size)
            val clean = n.name.filter { it >= ' ' && it !in "\"*/:<>?\\|" && it.code < 0x7f }.take(60).trim()
            val fits = clean.isNotEmpty() && clean == n.name && v.list(dir).nodes.none { it.name.equals(clean, true) }
            if (m == null && !fits) continue
            val put = if (fits) v.attach(dir, clean, false, c.clusters, n.size) else v.attach(found(), nextLost(m!!.ending), false, c.clusters, n.size)
            claimNew(put); files++; if (Photos.isPhoto(put.name)) photos++
            once("lost", Weight.HARMS, STRAY, LOST_FIX, put.path)
        }
        // With a map that can't be trusted, everything that belongs to nobody is looked at
        val all = if (v is ExFat) !v.mapFound || unmarked * 20 > owner.count { it != 0 && it != SYSTEM }
            else findings.any { it.id in listOf("tables", "chain", "cut", "root") }
        val after = ArrayList<Pair<IntArray, Photos.Found>>()
        val folder = ArrayList<Int>()
        var c = 2; var looked = 0
        while (c <= v.last && (looked < 60_000 || all)) {
            if (taken(c) || (!v.used(c) && !all) || v.table[c] == BAD) { c++; continue }
            looked++; orphans++
            val s = try { v.dev.read(v.lba(c)) } catch (e: CardError) { c++; continue }
            if (v.looksLikeFolder(s)) { folder += c; c++; continue }
            var next = c + 1
            if (s.text(4, 4) == "ftyp" || s.be32(0) ushr 8 == 0xFFD8FFL || (s.text(0, 4) == "II*\u0000" && s.text(8, 2) == "CR"))
                for (run in listOf(run(c), row(c, all))) {
                    val room = run.size.toLong() * v.clusterBytes
                    val m = Photos.measure(v.source(Node("", false, c, room, Long.MAX_VALUE, false, null, 0, 0), run), room) ?: continue
                    after += run.copyOf(v.clustersFor(m.size)) to m
                    if (v is ExFat || all) next = c + v.clustersFor(m.size)
                    break
                }
            c = next
        }
        // Nothing new may be written where one of them lies
        if (all) {
            for ((cl, _) in after) for (x in cl) v.mark(x, true)
            for (f in folder) {
                v.mark(f, true)
                for (x in v.list(node(f)).nodes) if (v is ExFat) for (y in v.chain(x).clusters) v.mark(y, true)
                    else if (v.valid(x.first)) for (y in x.first until minOf(v.last + 1, x.first + v.clustersFor(x.size))) if (!taken(y)) v.mark(y, true)
            }
        }
        // Folders first: they know their files' names
        for (f in folder.sortedByDescending { f -> v.list(node(f)).nodes.count { it.dir } }) if (!taken(f)) backFolder(f)
        for ((cl, m) in after) {
            if (cl.any { taken(it) }) continue
            val put = v.attach(found(), nextLost(m.ending), false, cl, m.size)
            claimNew(put); files++; photos++
            once("lost", Weight.HARMS, STRAY, LOST_FIX, put.path)
        }
    }

    /** The clusters behind [c], one after the other, as far as nobody owns them. */
    private fun row(c: Int, all: Boolean): IntArray {
        var n = 0
        while (c + n <= v.last && !taken(c + n) && (all || v.used(c + n))) n++
        return IntArray(n) { c + it }
    }

    /** The clusters from [c] that belong together and to nobody. */
    private fun run(c: Int): IntArray {
        return if (v is Fat32) v.chain(Node("", true, c, 0, 0, false, null, 0, 0)).clusters.takeWhile { !taken(it) }.toIntArray() else row(c, false)
    }

    private fun node(f: Int): Node {
        if (v is Fat32) return Node("", true, f, 0, 0, false, v.root, 0, 0)
        // how many clusters does it go on for? As long as the next one begins with an entry
        var n = 1
        while (f + n <= v.last && !taken(f + n) && v.used(f + n) && v.dev.read(v.lba(f + n)).let { it.u8(0) in listOf(0x85, 0xC0, 0xC1) } &&
            v.dev.read(v.lba(f + n - 1) + v.clusterSectors - 1).u8(SECTOR - 32) != 0) n++
        return Node("", true, f, n.toLong() * v.clusterBytes, n.toLong() * v.clusterBytes, true, v.root, 0, 0)
    }

    private fun backFolder(f: Int) {
        val n = node(f)
        val inside = v.list(n).nodes
        val alive = inside.filter { x -> v.valid(x.first) && !taken(x.first) && v.used(x.first) }
        if (alive.isEmpty() || alive.size * 2 < inside.size) return
        val cl = v.chain(n).clusters
        if (cl.any { taken(it) }) return
        val names = inside.map { it.name.uppercase() }
        val top = v.list(v.root).nodes.map { it.name.uppercase() }
        val (dir, name) = when {
            inside.any { it.dir && Regex("\\d{3}\\w{5}").matches(it.name) } && "DCIM" !in top -> v.root to "DCIM"
            "MODULES" in names && "ML" !in top -> v.root to "ML"
            "FILMS" in names && "FILMBACK" !in top -> v.root to "FILMBACK"
            inside.any { Photos.isPhoto(it.name) } -> {
                val dcim = v.find("DCIM") ?: v.mkdir(v.root, "DCIM").also { claimNew(it) }
                val have = v.list(dcim).nodes.map { it.name.take(3) }
                dcim to "${(100..999).first { "$it" !in have }}CANON"
            }
            else -> v.root to (0..999).map { "FOUND.%03d".format(it) }.first { it !in top }
        }
        val put = v.attach(dir, name, true, cl, 0)
        val was = files
        val id = nodes.size; nodes += put; chains += cl; for (c in cl) owner[c] = id
        short.clear()
        walk(put)
        if (v is ExFat) syncMap(v)
        mendShort()
        once("lost-folder", Weight.STOPS, "A whole folder was lost, with everything in it", "Put it back", "${put.path}: ${files - was} files")
    }

    // ---- what a phone leaves behind

    private fun phoneFolders() {
        fun count(d: Node, depth: Int = 0): Int = v.list(d).nodes.sumOf { if (it.dir) { if (depth > 8) 1 else count(it, depth + 1) } else if (it.name.equals(".nomedia", true) || it.size == 0L) 0 else 1 }
        fun clear(d: Node) { for (x in v.list(d).nodes) if (x.dir) clear(x) else v.drop(x); v.drop(d) }
        for (n in v.list(v.root).nodes.filter { it.dir && (it.name.uppercase() in PHONE || FOUND.matches(it.name)) }) {
            if (n.name.uppercase() in RESCUED || FOUND.matches(n.name)) {
                // A phone's own repair puts what it finds there, without a proper name. Cameras don't look there
                for (x in v.list(n).nodes.filter { !it.dir && !Photos.isPhoto(it.name) && it.size > 0 }) {
                    val c = v.chain(x)
                    if (!c.whole) continue
                    val m = Photos.measure(v.source(x, c.clusters), x.size) ?: continue
                    v.drop(x, false)
                    val put = v.attach(found(), nextLost(m.ending), false, c.clusters,
                        // such a repair only knows whole clusters: the photo knows its own length
                        if (x.size % v.clusterBytes == 0L) m.size.coerceIn((c.clusters.size - 1L) * v.clusterBytes + 1, x.size) else x.size)
                    once("phone-photos", Weight.HARMS, "The phone tried a repair of its own and moved photos to a folder where the camera doesn't look", "Move them back to the photos", put.path)
                }
            }
            val again = v.list(v.root).nodes.firstOrNull { it.name == n.name } ?: continue
            if (count(again) == 0) { clear(again); once("phone", Weight.SMALL, "The phone left empty folders of its own on the card", "Take them away", n.name) }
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
                if (n.dir) continue
                v.drop(n, false); v.attach(d, name, false, c, n.size)
                once("names", Weight.STOPS, "Two files in a folder have the same name", "Give one of them a new name", n.path)
            }
        }
    }

    companion object {
        private const val SYSTEM = Int.MAX_VALUE
        private const val LOST = Int.MAX_VALUE - 1
        private const val CHAIN = "The way from one part of a file to the next is broken"
        private const val CHAIN_FIX = "Join the parts again"
        private const val STRAY = "Some photos are on the card, but in no folder"
        private val PHONE = setOf("ANDROID", "LOST.DIR", "LOST+FOUND", ".ANDROID_SECURE", ".TRASHES", ".TRASH", "SYSTEM VOLUME INFORMATION", ".THUMBNAILS")
        private val FOUND = Regex("FOUND\\.\\d{3}")
        private val RESCUED = setOf("LOST.DIR", "LOST+FOUND")
        private const val LOST_FIX = "Put them back, where the camera can see them"
    }
}
