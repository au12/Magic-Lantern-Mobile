package com.au12.mlm.core

import java.util.Calendar

/** A file or a folder on the card. [slot] is where its entries begin in its folder, counted in entries of 32 bytes. */
class Node(
    val name: String,
    val dir: Boolean,
    var first: Int,
    var size: Long,
    var valid: Long,
    var contiguous: Boolean,
    val parent: Node?,
    val slot: Int,
    val slots: Int,
    val attributes: Int = 0,
    val time: Long = 0,
) {
    val path: String get() = if (parent == null) "" else if (parent.parent == null) name else parent.path + "/" + name
    override fun toString() = path.ifEmpty { "/" }
}

/** What is wrong inside of a folder. The entries are counted from its beginning. */
sealed class EntryTrouble(val at: Int, val count: Int) {
    /** All fields make sense, only the sum over them is wrong. */
    class Sum(at: Int, count: Int, val node: Node) : EntryTrouble(at, count)
    /** Can't be read as an entry. [node]: what could be made out of it. */
    class Broken(at: Int, count: Int, val node: Node?) : EntryTrouble(at, count)
    /** The folder seems to end here, but there is more behind it. */
    class Gap(at: Int, count: Int) : EntryTrouble(at, count)
}

class Listing(val nodes: List<Node>, val troubles: List<EntryTrouble>)

/** A file's clusters, in order. [whole]: there are as many as its size needs, and the chain ends there. */
class Chain(val clusters: IntArray, val whole: Boolean, val longer: Boolean = false)

const val END = -1
const val BAD = -2
/** A number that leads nowhere. */
const val TORN = -3

/** What exFAT and FAT32 have in common: clusters, a table that chains them, and folders in them. */
abstract class Volume(val dev: Overlay, val start: Long) {
    abstract val kind: String
    abstract val clusterSectors: Int
    abstract val heap: Long
    /** Clusters are numbered from 2 to [last]. */
    abstract val last: Int
    abstract val root: Node
    abstract val serial: Long
    val clusterBytes get() = clusterSectors * SECTOR

    /** The next cluster for each cluster: 0 free, [END], [BAD], [TORN], or a number. */
    abstract val table: IntArray

    abstract fun link(c: Int, to: Int)
    abstract fun used(c: Int): Boolean
    abstract fun mark(c: Int, used: Boolean)
    abstract fun list(dir: Node): Listing
    abstract fun put(dir: Node, name: String, content: ByteArray): Node
    abstract fun mkdir(dir: Node, name: String): Node
    /** Puts an entry for clusters that are there already. */
    abstract fun attach(dir: Node, name: String, folder: Boolean, clusters: IntArray, size: Long): Node
    /** Takes the entry away. [free]: its clusters too. */
    abstract fun drop(node: Node, free: Boolean = true)
    /** Writes the first cluster, the size and the kind of chain of [node] into its entry. */
    abstract fun update(node: Node)
    /** Says whether an entry is a folder or a file. The node itself is old then: list its folder again. */
    abstract fun turn(node: Node, dir: Boolean)
    /** Takes entries out of use without looking at them. */
    abstract fun blank(dir: Node, at: Int, count: Int)
    abstract fun mendSum(dir: Node, t: EntryTrouble.Sum)
    abstract fun fillGap(dir: Node, at: Int, count: Int)
    /** Is this sector the beginning of a folder? */
    abstract fun looksLikeFolder(sector: ByteArray): Boolean
    abstract var tidy: Boolean

    fun valid(c: Int) = c in 2..last
    fun lba(c: Int): Long = heap + (c - 2).toLong() * clusterSectors
    fun clustersFor(bytes: Long): Int = ((bytes + clusterBytes - 1) / clusterBytes).toInt()
    val bytes: Long get() = (last - 1).toLong() * clusterBytes
    fun freeClusters(): Int { var n = 0; for (c in 2..last) if (!used(c)) n++; return n }

    /** Folders that have grown or shrunk since they were listed: their size, and if they lie in one piece. */
    protected val latest = HashMap<Int, Pair<Long, Boolean>>()

    /** The clusters of [n], as far as they can be followed. */
    fun chain(n: Node): Chain {
        if (n.dir) latest[n.first]?.let { n.size = it.first; n.contiguous = it.second }
        // FAT32 doesn't say how long a folder is: it ends where its chain does
        val open = n.dir && (n.size == 0L)
        val want = if (open) Int.MAX_VALUE else clustersFor(n.size)
        if (want == 0) return Chain(IntArray(0), true)
        if (!valid(n.first)) return Chain(IntArray(0), false)
        if (n.contiguous) {
            val have = minOf(want, last - n.first + 1)
            return Chain(IntArray(have) { n.first + it }, have == want)
        }
        var out = IntArray(minOf(want, 64)); var k = 0; var c = n.first
        val seen = if (open || want > 4096) java.util.BitSet() else null
        while (true) {
            if (k == want) return Chain(out.copyOf(k), true, longer = true)
            if (seen != null) { if (seen.get(c)) return Chain(out.copyOf(k), false); seen.set(c) }
            if (k == out.size) out = out.copyOf(minOf(want.toLong(), k * 2L).toInt())
            out[k++] = c
            val next = table[c]
            if (next == END) return Chain(out.copyOf(k), open || k == want)
            if (!valid(next)) return Chain(out.copyOf(k), false)
            c = next
        }
    }

    /** Reads [n] from [from], at most [max] bytes. */
    fun bytes(n: Node, from: Long = 0, max: Int = Int.MAX_VALUE, chain: IntArray = chain(n).clusters): ByteArray {
        val room = chain.size.toLong() * clusterBytes
        // no camera makes a folder that large, but a damaged entry can claim it
        val end = if (n.dir) minOf(if (n.size == 0L) room else n.size, room, FOLDER) else minOf(n.size, room)
        val len = minOf(max.toLong(), end - from).coerceAtLeast(0).toInt()
        val out = ByteArray(len)
        var done = 0
        while (done < len) {
            val pos = from + done
            val c = chain[(pos / clusterBytes).toInt()]
            val sector = ((pos % clusterBytes) / SECTOR).toInt()
            val skip = (pos % SECTOR).toInt()
            // clusters that lie next to each other are read in one go
            var room512 = clusterSectors - sector
            var i = (pos / clusterBytes).toInt()
            while (room512 < 256 && i + 1 < chain.size && chain[i + 1] == chain[i] + 1) { room512 += clusterSectors; i++ }
            val n512 = minOf(room512, (skip + (len - done) + SECTOR - 1) / SECTOR, 256)
            val buf = if (soft) softly(lba(c) + sector, n512, n.dir) else dev.read(lba(c) + sector, n512)
            val take = minOf(buf.size - skip, len - done)
            System.arraycopy(buf, skip, out, done, take)
            done += take
            // the end of a folder: nothing comes behind an empty piece of 128 KB
            if (n.dir && done < len && done >= 1 shl 20 && (done - take until done).all { out[it] == 0.toByte() }) return out.copyOf(done)
        }
        // exFAT: what was never written reads as zero
        if (!n.dir && n.valid < from + len) java.util.Arrays.fill(out, (n.valid - from).coerceIn(0, len.toLong()).toInt(), len, 0)
        return out
    }

    /** While photos are copied or folders looked at: sectors that can't be read count as empty and are remembered. */
    var soft = false
    val bad = java.util.TreeSet<Long>()
    /** Places in the card's own lists and folders that couldn't be read. Nothing may be repaired on such a card. */
    val unread = java.util.TreeSet<Long>()
    private fun softly(lba: Long, n: Int, list: Boolean): ByteArray = try { dev.read(lba, n) } catch (e: CardError) {
        val out = ByteArray(n * SECTOR)
        for (i in 0 until n) try { dev.read(lba + i, 1, out, i * SECTOR) } catch (e: CardError) { bad += lba + i; if (list) unread += lba + i }
        out
    }
    /** Reads a piece of a table. Where it can't be read, it counts as empty, and is remembered. */
    protected fun tableRead(lba: Long, count: Int, into: ByteArray, at: Int) {
        try { dev.read(lba, count, into, at) } catch (e: CardError) {
            for (i in 0 until count) try { dev.read(lba + i, 1, into, at + i * SECTOR) } catch (e: CardError) { unread += lba + i }
        }
    }

    /** Clusters that look free but may hold a photo that nobody knows of. Nothing is written there. */
    val doubt = java.util.BitSet()
    private fun open(c: Int) = !used(c) && !doubt.get(c)

    fun find(path: String): Node? {
        var n = root
        for (p in path.split('/').filter { it.isNotEmpty() }) n = list(n).nodes.firstOrNull { it.name.equals(p, true) } ?: return null
        return n
    }

    fun mkdirs(path: String): Node {
        var n = root
        for (p in path.split('/').filter { it.isNotEmpty() }) {
            val have = list(n).nodes.firstOrNull { it.name.equals(p, true) }
            if (have != null && !have.dir) throw CardError("$path: there is a file of that name")
            n = have ?: mkdir(n, p)
        }
        return n
    }

    fun write(path: String, content: ByteArray): Node = put(mkdirs(path.substringBeforeLast('/', "")), path.substringAfterLast('/'), content)

    /** [n] free clusters, in one piece if there is one. They are marked and chained. */
    fun allocate(n: Int): IntArray {
        if (n == 0) return IntArray(0)
        val out = IntArray(n)
        var run = 0; var c = hint
        fun search(from: Int, to: Int): Int {
            run = 0
            for (i in from..to) { if (!open(i)) run = 0 else if (++run == n) return i - n + 1 }
            return 0
        }
        var at = search(c, last)
        if (at == 0) at = search(2, last)
        if (at != 0) for (i in 0 until n) out[i] = at + i
        else {
            var k = 0; c = 2
            while (k < n) { if (c > last) throw CardFull(); if (open(c)) out[k++] = c; c++ }
        }
        hint = out[n - 1].let { if (it >= last) 2 else it + 1 }
        for (x in out) mark(x, true)
        chainUp(out)
        return out
    }
    private var hint = 2

    fun chainUp(c: IntArray) { for (i in c.indices) link(c[i], if (i + 1 < c.size) c[i + 1] else END) }

    fun store(clusters: IntArray, content: ByteArray) {
        val piece = ByteArray(clusterBytes)
        clusters.forEachIndexed { i, c ->
            val from = i * clusterBytes
            val n = minOf(clusterBytes, content.size - from)
            java.util.Arrays.fill(piece, 0)
            if (n > 0) System.arraycopy(content, from, piece, 0, n)
            // the rest of the last cluster stays as it is, but for its last sector
            val s = if (n <= 0) clusterSectors else (n + SECTOR - 1) / SECTOR
            dev.write(lba(c), s, piece)
        }
    }

    protected fun wipe(c: Int) = dev.write(lba(c), clusterSectors, ByteArray(clusterBytes))

    /** Behind the end of a folder there may be remains of older entries. They go before something is written there. */
    protected fun clearBehind(chain: IntArray, b: ByteArray) {
        val end = (0 until b.size / 32).firstOrNull { b.u8(it * 32) == 0 } ?: return
        for (s in end * 32 / SECTOR until b.size / SECTOR) {
            val from = maxOf(end * 32, s * SECTOR); val to = (s + 1) * SECTOR
            if ((from until to).all { b[it] == 0.toByte() }) continue
            java.util.Arrays.fill(b, from, to, 0)
            patch(chain, from, ByteArray(to - from))
        }
    }

    fun clearTail(dir: Node) { val c = chain(dir).clusters; clearBehind(c, bytes(dir, chain = c)) }

    /** Changes [data] inside of a folder's content, at [offset]. */
    protected fun patch(chain: IntArray, offset: Int, data: ByteArray) {
        var done = 0
        while (done < data.size) {
            val pos = offset + done
            val s = lba(chain[pos / clusterBytes]) + (pos % clusterBytes) / SECTOR
            val o = pos % SECTOR
            val n = minOf(SECTOR - o, data.size - done)
            val sec = dev.read(s)
            System.arraycopy(data, done, sec, o, n)
            dev.write(s, 1, sec)
            done += n
        }
    }

    /** Everything that is kept on the side: how full the card is, that it was put away properly. */
    abstract fun finish()

    companion object {
        private const val FOLDER = 32L shl 20
        /** The time as cards keep it: two seconds, no time zone. */
        fun dosTime(ms: Long = System.currentTimeMillis()): Long {
            val c = Calendar.getInstance().apply { timeInMillis = ms }
            val y = (c[Calendar.YEAR] - 1980).coerceIn(0, 127)
            return (y.toLong() shl 25) or ((c[Calendar.MONTH] + 1).toLong() shl 21) or (c[Calendar.DAY_OF_MONTH].toLong() shl 16) or
                (c[Calendar.HOUR_OF_DAY].toLong() shl 11) or (c[Calendar.MINUTE].toLong() shl 5) or (c[Calendar.SECOND] / 2).toLong()
        }

        fun fromDos(t: Long): Long = Calendar.getInstance().apply {
            clear()
            set(1980 + (t shr 25).toInt(), ((t shr 21).toInt() and 15) - 1, (t shr 16).toInt() and 31,
                (t shr 11).toInt() and 31, (t shr 5).toInt() and 63, (t.toInt() and 31) * 2)
        }.timeInMillis
    }
}

class CardFull : CardError("The card is full")
