package com.au12.mlm.core

import java.io.IOException

/** A card, as sectors of 512 bytes. Nothing in this file knows what is on it. */
interface Blocks {
    val sectors: Long
    val locked: Boolean

    /** Reads [count] sectors from [lba] into [into] at [at]. */
    fun read(lba: Long, count: Int, into: ByteArray, at: Int = 0)

    /** The same for a single look at a place that nothing else will be read around: nothing is read ahead. */
    fun peek(lba: Long, count: Int, into: ByteArray, at: Int = 0) = read(lba, count, into, at)

    /** Writes [count] sectors to [lba] from [from] at [at]. */
    fun write(lba: Long, count: Int, from: ByteArray, at: Int = 0)

    /** Everything written so far is on the card when this returns. */
    fun flush()
}

const val SECTOR = 512

/** The card could not be read or written there. */
open class CardError(message: String, val lba: Long = -1, cause: Throwable? = null) : IOException(message, cause)

/** One place on the card that can't be read. */
class BadPlace(message: String, lba: Long, cause: Throwable? = null) : CardError(message, lba, cause)

/** The card or the reader is gone. */
class CardGone(message: String = "The card is gone", cause: Throwable? = null) : IOException(message, cause)

fun Blocks.read(lba: Long, count: Int = 1): ByteArray = ByteArray(count * SECTOR).also { read(lba, count, it) }

/**
 * All changes are made here first, in memory. The card underneath is only read. Once the whole new state has been
 * checked, [Commit] takes [changes] to the card in one go.
 */
class Overlay(val base: Blocks) : Blocks {
    private val dirty = java.util.TreeMap<Long, ByteArray>()
    override val sectors get() = base.sectors
    override val locked get() = base.locked

    override fun read(lba: Long, count: Int, into: ByteArray, at: Int) {
        bounds(lba, count)
        val part = dirty.subMap(lba, lba + count)
        if (part.size < count) base.read(lba, count, into, at)
        for ((s, data) in part) System.arraycopy(data, 0, into, at + ((s - lba) * SECTOR).toInt(), SECTOR)
    }

    override fun peek(lba: Long, count: Int, into: ByteArray, at: Int) {
        bounds(lba, count)
        val part = dirty.subMap(lba, lba + count)
        if (part.size < count) base.peek(lba, count, into, at)
        for ((s, data) in part) System.arraycopy(data, 0, into, at + ((s - lba) * SECTOR).toInt(), SECTOR)
    }

    override fun write(lba: Long, count: Int, from: ByteArray, at: Int) {
        bounds(lba, count)
        for (i in 0 until count) dirty[lba + i] = from.copyOfRange(at + i * SECTOR, at + (i + 1) * SECTOR)
    }

    override fun flush() {}

    private fun bounds(lba: Long, count: Int) {
        if (lba < 0 || lba + count > sectors) throw CardError("Sector $lba is outside of the card", lba)
    }

    /** What has changed, in order, as runs of sectors that lie next to each other. */
    fun changes(maxRun: Int = 128): List<Run> {
        val out = ArrayList<Run>()
        var start = -1L
        val parts = ArrayList<ByteArray>()
        fun close() {
            if (parts.isEmpty()) return
            val all = ByteArray(parts.size * SECTOR)
            parts.forEachIndexed { i, p -> System.arraycopy(p, 0, all, i * SECTOR, SECTOR) }
            out += Run(start, all)
            parts.clear()
        }
        for ((s, data) in dirty) {
            if (parts.isEmpty() || s != start + parts.size || parts.size >= maxRun) { close(); start = s }
            parts += data
        }
        close()
        return out
    }

    val dirtySectors: Set<Long> get() = dirty.keys
    val isClean get() = dirty.isEmpty()
    fun forget() = dirty.clear()
}

class Run(val lba: Long, val data: ByteArray) { val count get() = data.size / SECTOR }

/**
 * Reads ahead in larger pieces and keeps what was read last: a card reader is slow at asking, not at reading.
 * [low]: up to there, where the card's tables are, larger reads are kept too.
 */
class Cache(private val base: Blocks, private val piece: Int = 64, private val keep: Int = 768, private val low: Long = 80_000) : Blocks {
    private val map = object : LinkedHashMap<Long, ByteArray>(64, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<Long, ByteArray>) = size > keep
    }
    override val sectors get() = base.sectors
    override val locked get() = base.locked

    override fun read(lba: Long, count: Int, into: ByteArray, at: Int) {
        if (count >= piece && (lba >= low || count > 256)) { base.read(lba, count, into, at); return }
        var s = lba
        while (s < lba + count) {
            val p = s / piece
            val first = p * piece
            val data = map[p] ?: run {
                val n = minOf(piece.toLong(), sectors - first).toInt()
                val d = ByteArray(n * SECTOR)
                try { base.read(first, n, d); map[p] = d; d } catch (e: CardError) {
                    // one bad sector must not take its neighbours with it
                    base.read(s, 1, into, at + ((s - lba) * SECTOR).toInt()); s++; null
                }
            } ?: continue
            val off = (s - first).toInt()
            val n = minOf(data.size / SECTOR - off, (lba + count - s).toInt())
            System.arraycopy(data, off * SECTOR, into, at + ((s - lba) * SECTOR).toInt(), n * SECTOR)
            s += n
        }
    }

    override fun write(lba: Long, count: Int, from: ByteArray, at: Int) {
        for (p in lba / piece..(lba + count - 1) / piece) map.remove(p)
        base.write(lba, count, from, at)
    }

    override fun peek(lba: Long, count: Int, into: ByteArray, at: Int) {
        if (lba / piece == (lba + count - 1) / piece && map.containsKey(lba / piece)) read(lba, count, into, at) else base.peek(lba, count, into, at)
    }

    override fun flush() = base.flush()
    fun drop() = map.clear()
}

/** A card in memory, holding only the sectors that aren't zero. For the practice card and the tests. */
class MemoryBlocks(override val sectors: Long, override var locked: Boolean = false) : Blocks {
    private val map = HashMap<Long, ByteArray>()
    /** Where anything was ever written, in pieces of 256 sectors. Most of a large card is empty, and is read at once. */
    private val some = java.util.TreeSet<Long>()
    /** Sectors that can't be read, as on a worn card. */
    val bad = HashSet<Long>()
    var reads = 0L; var writes = 0L
    /** After this many sectors written, the cable is pulled. -1: never. */
    var pullAfter = -1L

    override fun read(lba: Long, count: Int, into: ByteArray, at: Int) {
        if (lba < 0 || lba + count > sectors) throw CardError("Sector $lba is outside of the card", lba)
        if (bad.isEmpty() && ((lba shr 8)..((lba + count - 1) shr 8)).none { it in some }) { java.util.Arrays.fill(into, at, at + count * SECTOR, 0); reads += count; return }
        for (i in 0 until count) {
            if (lba + i in bad) throw BadPlace("Sector ${lba + i} can't be read", lba + i)
            val d = map[lba + i]
            val o = at + i * SECTOR
            if (d == null) java.util.Arrays.fill(into, o, o + SECTOR, 0) else System.arraycopy(d, 0, into, o, SECTOR)
        }
        reads += count
    }

    override fun write(lba: Long, count: Int, from: ByteArray, at: Int) {
        if (locked) throw CardError("The card is locked", lba)
        if (lba < 0 || lba + count > sectors) throw CardError("Sector $lba is outside of the card", lba)
        for (i in 0 until count) {
            if (pullAfter == 0L) throw CardGone()
            if (pullAfter > 0) pullAfter--
            val d = from.copyOfRange(at + i * SECTOR, at + (i + 1) * SECTOR)
            if (d.all { it == 0.toByte() }) map.remove(lba + i) else { map[lba + i] = d; some += (lba + i) shr 8 }
            writes++
        }
    }

    override fun flush() {}
    fun copy() = MemoryBlocks(sectors, locked).also { c -> map.forEach { (k, v) -> c.map[k] = v.copyOf() }; c.some += some; c.bad += bad }
    val used: Set<Long> get() = map.keys
    /** The next place from [lba] on where anything is, or the end. */
    fun next(lba: Long): Long = some.ceiling(lba shr 8)?.let { maxOf(lba, it shl 8) } ?: sectors
}

// ---- little numbers, lowest byte first

fun ByteArray.u8(o: Int) = this[o].toInt() and 0xff
fun ByteArray.u16(o: Int) = u8(o) or (u8(o + 1) shl 8)
fun ByteArray.u32(o: Int) = u16(o).toLong() or (u16(o + 2).toLong() shl 16)
fun ByteArray.u64(o: Int) = u32(o) or (u32(o + 4) shl 32)
fun ByteArray.be16(o: Int) = (u8(o) shl 8) or u8(o + 1)
fun ByteArray.be32(o: Int) = (be16(o).toLong() shl 16) or be16(o + 2).toLong()
fun ByteArray.be64(o: Int) = (be32(o) shl 32) or be32(o + 4)
fun ByteArray.p8(o: Int, v: Int) { this[o] = v.toByte() }
fun ByteArray.p16(o: Int, v: Int) { p8(o, v); p8(o + 1, v shr 8) }
fun ByteArray.p32(o: Int, v: Long) { p16(o, v.toInt() and 0xffff); p16(o + 2, (v shr 16).toInt() and 0xffff) }
fun ByteArray.p64(o: Int, v: Long) { p32(o, v and 0xffffffffL); p32(o + 4, (v ushr 32) and 0xffffffffL) }
fun ByteArray.putText(o: Int, s: String) = s.forEachIndexed { i, c -> this[o + i] = c.code.toByte() }
fun ByteArray.text(o: Int, n: Int) = String(this, o, n, Charsets.ISO_8859_1)
