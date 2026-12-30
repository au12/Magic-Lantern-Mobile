package com.au12.mlm.core

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.CRC32

/** Where copies go: the phone's gallery, or a folder in the tests. */
interface Place {
    /** Bytes that can still be written. */
    fun free(): Long
    /** A new file that nobody else sees before [Copy.finish]. [set]: it belongs together with others, in a folder of that name. */
    fun create(name: String, time: Long, size: Long, set: String?): Copy
    interface Copy {
        fun write(): OutputStream
        fun read(): InputStream
        /** From now on it is there, for everybody. [damaged]: apart from the good ones. Gives back what it can be found by. */
        fun finish(damaged: Boolean): String
        fun drop()
    }
    /** What the app has kept before under this name, and just as long: by what it can be found. Never a damaged one. */
    fun like(name: String, size: Long): List<String> = emptyList()
    fun open(id: String): InputStream? = null
}

/**
 * Copies photos and clips, and believes nothing: neither the card, nor the reader, nor the phone. Each file is read, written,
 * read back from the phone, and read from the card a second time. It counts as safe only if all of that is the same.
 * The card is only read.
 *
 * [source]: gives the content of a file on the card, and throws if a part can't be read. [again]: the reader gets another
 * chance at places that it couldn't read, and nothing that was read before is remembered.
 */
class Offload(private val place: Place, private val trace: Trace, private val source: (path: String) -> Photos.Source, private val again: () -> Unit) {
    class Item(val path: String, val size: Long, val time: Long) { val name get() = path.substringAfterLast('/'); val key get() = "$name:$size:$time" }

    /** [twice]: the card was read a second time as well. [had]: it was on the phone already, and is the same. */
    sealed class End(val item: Item) {
        class Safe(i: Item, val id: String, val sum: Long, val twice: Boolean, val had: Boolean = false) : End(i)
        /** A copy was kept, but it isn't whole. */
        class Damaged(i: Item, val id: String, val why: String) : End(i)
        /** Nothing was kept. */
        class Failed(i: Item, val why: String) : End(i)
    }
    /** The phone has no room for the rest. */
    class Full(val need: Long, val free: Long) : IOException("The phone has ${Trace.size(free)} free, and this needs ${Trace.size(need)}")

    private var done = 0L
    private var total = 0L
    /** How much there is to do, so that the bar is right. */
    fun begin(work: Long) { total = work; done = 0 }
    fun work(size: Long, twice: Boolean) = if (twice) size * 2 else size
    private class Read(val sum: Long, val bad: Int, val got: Long, val head: ByteArray)

    /** Reads [i] from the card, bit by bit. [out]: null: only to compare. */
    private fun read(i: Item, out: OutputStream?, base: Long): Read {
        val s = source(i.path); val c = CRC32(); var at = 0L; var bad = 0; var head = ByteArray(0); var tired = 0
        // a place that can't be read is the file's trouble, and not that of all the others
        fun get(at: Long, n: Int): ByteArray? = try { s.get(at, n) } catch (e: CardError) { null } catch (e: Failing) { tired++; again(); null }
        while (at < i.size) {
            val n = minOf(PIECE.toLong(), i.size - at).toInt()
            var b = get(at, n) ?: run { again(); get(at, n) }
            if (b == null) { // sector by sector: one bad place must not take its neighbours with it
                b = ByteArray(n); var k = 0
                while (k < n) {
                    val m = minOf(SECTOR, n - k)
                    val x = get(at + k, m); if (x == null) bad++
                    x?.copyInto(b, k); k += m
                }
                if (tired > TIRED) { trace.say("BAD", "Too much of ${i.name} can't be read. The app goes on with the next one", "at ${at + n} of ${i.size}"); break }
            }
            if (b.isEmpty()) break
            if (at == 0L) head = b.copyOf(minOf(b.size, 32))
            out?.write(b); c.update(b); at += b.size
            trace.beat(base + at, total, { "$it, ${i.name}" }, if (out == null) "AGAIN" else "COPY")
        }
        return Read(c.value, bad, at, head)
    }

    private fun kept(s: InputStream): Long = s.use { i -> val c = CRC32(); val b = ByteArray(1 shl 18); while (true) { val k = i.read(b); if (k < 0) break; c.update(b, 0, k); trace.check() }; c.value }

    /**
     * Copies [parts], which are worth nothing without each other. All of them are there afterwards, or none.
     * [set]: the folder that keeps them together. [twice]: reads the card a second time.
     */
    fun copy(parts: List<Item>, set: String? = null, twice: Boolean = true): List<End> {
        val need = parts.sumOf { it.size }; val from = done
        val room = place.free(); if (room < need + RESERVE) throw Full(need, maxOf(0, room - RESERVE))
        val open = ArrayList<Place.Copy>(); val out = ArrayList<End>(); var ok = false
        try {
            class Whole(val copy: Place.Copy, val item: Item, val r: Read, val why: String?, val lost: Boolean)
            val all = ArrayList<Whole>()
            for (i in parts) {
                val base = done
                val had = if (set == null) there(i, base) else null
                if (had != null) { out += had; done = base + work(i.size, twice); continue }
                val c = place.create(i.name, i.time, i.size, set); open += c
                var turn = 0; var r: Read; var why: String? = null; var lost = false
                while (true) {
                    r = c.write().use { read(i, it, base) }
                    val back = kept(c.read())
                    val same = back == r.sum
                    if (!same) trace.say("WARN", "The phone's copy of ${i.name} isn't what was written", "%08x, %08x".format(r.sum, back))
                    if (same && r.got < i.size) { why = if (r.bad > 0) "Most of it can't be read" else "The card has only ${Trace.size(r.got)} of it"; break }
                    if (same && r.bad > 0) { why = "${if (r.bad == 1) "One place" else "${r.bad} places"} in it can't be read"; break }
                    if (same && !Photos.headFits(i.name, r.head)) { why = "It doesn't begin like a photo or a clip of this kind"; break }
                    if (same && !twice) break
                    if (same) {
                        again()
                        val b = read(i, null, base + i.size)
                        if (b.sum == r.sum && b.bad == 0) break
                        trace.say("WARN", "The card gave something else for ${i.name} the second time", "%08x, %08x".format(r.sum, b.sum))
                    }
                    if (++turn == 3) { lost = !same; why = if (same) "The card or the reader gives something else each time" else "The phone doesn't keep it as it is"; break }
                    trace.say("INFO", "Copying ${i.name} once more"); again()
                }
                done = base + work(i.size, twice)
                all += Whole(c, i, r, why, lost)
            }
            val hurt = all.any { it.why != null }
            // a part of a photo is better than nothing, but it is kept apart
            for (w in all) {
                if (w.lost) { w.copy.drop(); out += End.Failed(w.item, w.why!!) }
                else { val id = w.copy.finish(if (set != null) hurt else w.why != null); out += if (w.why == null) End.Safe(w.item, id, w.r.sum, twice) else End.Damaged(w.item, id, w.why) }
            }
            ok = true
            for (e in out) when (e) {
                is End.Safe -> trace.say("SAFE", "${e.item.name}${if (e.had) " was on the phone already, and is the same" else ""}", "%08x, ${e.item.size} bytes${if (e.twice) ", card read twice" else ""}".format(e.sum))
                is End.Damaged -> trace.say("BAD", "${e.item.name}: ${e.why}"); is End.Failed -> trace.say("FAIL", "${e.item.name}: ${e.why}")
            }
            return out
        } finally {
            if (!ok) for (c in open) try { c.drop() } catch (_: Exception) {}
            done = from + parts.sumOf { work(it.size, twice) }
        }
    }

    /** [one] was read once from the card and is on the phone. Reads both again. Null: they aren't the same any more, or can't be read. */
    fun sure(i: Item, one: Copies.One): End.Safe? {
        val base = done; val r = read(i, null, base)
        if (r.bad > 0 || r.got < i.size || r.sum != one.sum) return null
        if (try { place.open(one.id)?.let { kept(it) } != r.sum } catch (e: Stopped) { throw e } catch (_: IOException) { true }) return null
        done = base + work(i.size, true)
        trace.say("SAFE", "${i.name} is the same at the second reading", "%08x, ${i.size} bytes".format(r.sum))
        return End.Safe(i, one.id, r.sum, true, true)
    }

    /** Is just this file on the phone already, kept by an earlier version of the app or before its list was lost? */
    private fun there(i: Item, base: Long): End? {
        val like = place.like(i.name, i.size); if (like.isEmpty()) return null
        val r = read(i, null, base); if (r.bad > 0 || r.got < i.size || !Photos.headFits(i.name, r.head)) return null
        for (id in like) if (try { place.open(id)?.let { kept(it) } == r.sum } catch (_: Stopped) { throw Stopped() } catch (_: IOException) { false }) return End.Safe(i, id, r.sum, true, true)
        return null
    }

    companion object { private const val PIECE = 1 shl 20; /** So often the card's reader may lose its patience with one file. */ private const val TIRED = 4; /** The phone needs some room for itself. */ const val RESERVE = 200_000_000L }
}

/** What was copied and compared, and where it is. A line for each: key, where, how long, sum, how often the card was read. */
class Copies(private val file: File) {
    class One(val key: String, val id: String, val size: Long, val sum: Long, val twice: Boolean)
    private val all = LinkedHashMap<String, One>()
    init { if (file.exists()) for (l in file.readLines()) { val p = l.split('\t'); if (p.size == 5) all[p[0]] = One(p[0], p[1], p[2].toLongOrNull() ?: continue, p[3].toLongOrNull(16) ?: continue, p[4] == "2") } }
    @Synchronized fun add(e: Offload.End.Safe) { val o = One(e.item.key, e.id, e.item.size, e.sum, e.twice); all[o.key] = o; file.appendText("${o.key}\t${o.id}\t${o.size}\t${"%08x".format(o.sum)}\t${if (o.twice) 2 else 1}\n") }
    /** [now]: what the phone has now, with its length. What somebody has deleted or changed there isn't a copy any more. */
    @Synchronized fun there(now: Map<String, Long>): Map<String, One> = all.filterValues { now[it.id] == it.size }
}
