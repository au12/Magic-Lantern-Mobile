package com.au12.mlm.core

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.zip.CRC32

/**
 * Takes a finished change to the card. Before the first sector is written, the phone has a file with what is there now
 * and what will be: if the cable is pulled in the middle, the rest is written the next time, or all of it is taken back.
 */
class Journal private constructor(val file: File, val label: String, val time: Long, val sectors: Long, private val runs: List<Pair<Run, ByteArray>>, private val veil: List<Veil> = emptyList()) {
    /** The mark that lets a camera start from the card, taken away while files are written: [bare] is without it, [was] and [after] with it. */
    class Veil(val lba: Long, val bare: ByteArray, val was: ByteArray, val after: ByteArray)

    enum class State { PLANNED, WRITING, DONE, UNDONE }

    var state: State
        get() = RandomAccessFile(file, "r").use { it.seek(4); State.entries.getOrElse(it.read()) { State.UNDONE } }
        private set(s) = RandomAccessFile(file, "rwd").use { it.seek(4); it.write(s.ordinal) }

    val bytes get() = runs.sumOf { it.first.data.size.toLong() }

    /** [TOUCHED]: it is this card, but something else has written to it since. */
    enum class Match { ALL_OLD, ALL_NEW, BETWEEN, TOUCHED, OTHER }

    /** A phone or a computer that opens a card notes that it is in use. That is no change to what lies where. */
    private fun plain(b: ByteArray, o: Int): ByteArray {
        val s = b.copyOfRange(o, o + SECTOR)
        val skip = when {
            s.text(3, 8) == "EXFAT   " -> listOf(106, 107, 112)
            s.u16(510) == 0xAA55 && s.text(82, 5) == "FAT32" -> listOf(65)
            s.u32(0) == 0x41615252L && s.u32(484) == 0x61417272L -> 488..495
            s.u32(0) and 0x0FFFFF00 == 0x0FFFFF00L && s.u8(0) >= 0xF0 -> 4..7
            else -> return s
        }
        for (i in skip) s[i] = 0
        return s
    }

    /** Is this the card that the file was made for, and how far did the writing get? */
    fun match(card: Blocks): Match {
        if (card.sectors != sectors) return Match.OTHER
        var mid = false // the mark is off, so the writing had begun, and hadn't ended
        val bare = HashMap<Long, ByteArray>()
        for (x in veil) for (i in 0 until x.bare.size / SECTOR) { val b = x.bare.copyOfRange(i * SECTOR, (i + 1) * SECTOR); if (!b.contentEquals(x.was.copyOfRange(i * SECTOR, (i + 1) * SECTOR))) bare[x.lba + i] = plain(b, 0) }
        for ((lba, b) in bare) try { if (plain(card.read(lba, 1), 0).contentEquals(b)) mid = true } catch (e: CardError) { return Match.OTHER }
        var old = 0; var new = 0; var foreign = 0; var known = 0
        for ((r, was) in runs) {
            val now = try { card.read(r.lba, r.count) } catch (e: CardError) { return Match.OTHER }
            for (i in 0 until r.count) {
                val a = i * SECTOR; val e = a + SECTOR
                if (mid && bare[r.lba + i]?.contentEquals(plain(now, a)) == true) continue
                var isNew = java.util.Arrays.equals(now, a, e, r.data, a, e); var isOld = java.util.Arrays.equals(now, a, e, was, a, e)
                if (!isNew && !isOld) { val x = plain(now, a); isNew = x.contentEquals(plain(r.data, a)); isOld = x.contentEquals(plain(was, a)) }
                if (!isNew && !isOld) { foreign++; continue }
                if (!(a until e).all { now[it] == now[a] }) known++ // an empty place is the same on every card
                if (isNew && !isOld) new++; if (isOld && !isNew) old++
            }
        }
        if (foreign > 0) return if (known > foreign) Match.TOUCHED else Match.OTHER
        return if (mid) Match.BETWEEN else if (old == 0) Match.ALL_NEW else if (new == 0) Match.ALL_OLD else Match.BETWEEN
    }

    /** Writes everything and reads it back. If the card doesn't take it, everything is put back as it was. */
    fun write(card: Blocks, fresh: () -> Unit = {}, progress: (Float) -> Unit = {}) {
        state = State.WRITING
        try {
            covered(card, runs.map { it.first }, fresh, progress) { it.after }
        } catch (e: CardError) {
            try { back(card, fresh) {}; state = State.UNDONE } catch (x: IOException) { throw e }
            throw CardError("The card doesn't keep what is written to it. Everything is as it was before", e.lba, e)
        }
        state = State.DONE
    }

    fun undo(card: Blocks, fresh: () -> Unit = {}, progress: (Float) -> Unit = {}) {
        back(card, fresh, progress)
        state = State.UNDONE
    }
    private fun back(card: Blocks, fresh: () -> Unit, progress: (Float) -> Unit) = covered(card, runs.map { (r, was) -> Run(r.lba, was) }.reversed(), fresh, progress) { it.was }

    /** The mark goes first and comes last: pulled out in the middle, the camera starts as Canon made it, and not from a half written card. */
    private fun covered(card: Blocks, what: List<Run>, fresh: () -> Unit, progress: (Float) -> Unit, end: (Veil) -> ByteArray) {
        if (veil.isEmpty()) return put(card, what, fresh, progress)
        put(card, veil.map { Run(it.lba, it.bare) }, fresh) {}
        put(card, what.map { r -> var d = r.data
            for (x in veil) for (i in 0 until x.bare.size / SECTOR) { val at = x.lba + i - r.lba; if (at in 0 until r.count) { if (d === r.data) d = d.copyOf(); x.bare.copyInto(d, at.toInt() * SECTOR, i * SECTOR, (i + 1) * SECTOR) } }
            if (d === r.data) r else Run(r.lba, d) }, fresh, progress)
        put(card, veil.map { Run(it.lba, end(it)) }.reversed(), fresh) {}
    }

    private fun put(card: Blocks, what: List<Run>, fresh: () -> Unit, progress: (Float) -> Unit) {
        val total = what.sumOf { it.count }.coerceAtLeast(1) * 2f
        var done = 0
        for (r in what) { card.write(r.lba, r.count, r.data); done += r.count; progress(done / total) }
        card.flush(); fresh()
        for (r in what) {
            var tries = 0
            while (!card.read(r.lba, r.count).contentEquals(r.data)) {
                if (++tries > 3) throw CardError("Sector ${r.lba} doesn't keep what is written to it", r.lba)
                card.write(r.lba, r.count, r.data); card.flush(); fresh()
            }
            done += r.count; progress(done / total)
        }
    }

    /** What a file is about, without reading all of it. */
    class Head(val file: File, val label: String, val time: Long, val sectors: Long, val state: State)

    companion object {
        private const val MAGIC = 0x4D4C4D31 // MLM1, up to 1.3: without the last part
        private const val MAGIC2 = 0x4D4C4D32

        /** What changes in the first sectors if the mark is taken away for the time of the writing. Nothing, if there is none before or after. */
        private fun veil(card: Blocks, changes: List<Run>): List<Veil> {
            val o = Overlay(card); val v = Opening(o).volume ?: return emptyList()
            if (Flags.read(v) != Flags.State.START) return emptyList()
            Flags.write(v, Flags.State.NONE)
            // sector by sector, so that the one with the mark is the first to go and the last to come back
            val all = o.changes().filter { it.lba >= v.start && it.lba + it.count <= v.start + 24 }.flatMap { r -> (0 until r.count).map { r.lba + it to r.data.copyOfRange(it * SECTOR, (it + 1) * SECTOR) } }.mapNotNull { (lba, bare) ->
                val was = card.read(lba, 1); if (bare.contentEquals(was)) return@mapNotNull null
                val after = was.copyOf()
                for (c in changes) if (lba in c.lba until c.lba + c.count) c.data.copyInto(after, 0, ((lba - c.lba) * SECTOR).toInt(), ((lba - c.lba + 1) * SECTOR).toInt())
                Veil(lba, bare, was, after)
            }
            val first = all.firstOrNull { it.lba == v.start } ?: return emptyList()
            return if (marked(first.after, 0)) all else emptyList() // else it goes for good, and first
        }

        /** [heap]: where the file system's own part ends. Files go to the card before what leads to them. [files]: what a camera starts is written, so it mustn't start from the card before the end. */
        fun plan(card: Blocks, changes: List<Run>, heap: Long, label: String, file: File, now: Long = System.currentTimeMillis(), files: Boolean = false): Journal {
            val veil = if (files) veil(card, changes) else emptyList()
            val order0 = changes.sortedWith(compareBy({ if (it.lba >= heap) 0 else 1 }, { if (it.lba >= heap) it.lba else -it.lba }))
            val read = order0.map { r -> r to try { card.read(r.lba, r.count) } catch (e: CardError) {
                // it can't be read, so there is nothing to put back but zeros
                ByteArray(r.count * SECTOR).also { b -> for (i in 0 until r.count) try { card.read(r.lba + i, 1, b, i * SECTOR) } catch (e: CardError) {} }
            } }
            // a camera that is told to start from a card without anything to start hangs: that mark goes first, and comes last
            val (first, rest) = read.partition { (r, was) -> (0 until r.count).any { marked(was, it * SECTOR) && !marked(r.data, it * SECTOR) } }
            val runs = first + rest
            val part = File(file.path + ".part")
            val crc = CRC32()
            RandomAccessFile(part, "rw").use { f ->
                f.setLength(0)
                val out = java.io.DataOutputStream(java.io.BufferedOutputStream(object : java.io.OutputStream() {
                    override fun write(b: Int) { crc.update(b); f.write(b) }
                    override fun write(b: ByteArray, o: Int, n: Int) { crc.update(b, o, n); f.write(b, o, n) }
                }, 1 shl 16))
                f.writeInt(MAGIC2); f.write(State.PLANNED.ordinal)
                out.writeLong(now); out.writeLong(card.sectors); out.writeUTF(label); out.writeInt(runs.size)
                for ((r, was) in runs) { out.writeLong(r.lba); out.writeInt(r.count); out.write(r.data); out.write(was) }
                out.writeInt(veil.size)
                for (x in veil) { out.writeLong(x.lba); out.writeInt(x.bare.size / SECTOR); out.write(x.bare); out.write(x.was); out.write(x.after) }
                out.flush()
                f.writeLong(crc.value)
                f.fd.sync()
            }
            if (!part.renameTo(file)) throw IOException("The phone has no room for the safety copy")
            return Journal(file, label, now, card.sectors, runs, veil)
        }

        private fun marked(b: ByteArray, o: Int) = b.text(o + 92, 8) == "BOOTDISK" || b.text(o + 122, 8) == "BOOTDISK"

        /** Another change has settled what this one began: it is never offered again. */
        fun close(file: File) = RandomAccessFile(file, "rwd").use { it.seek(4); it.write(State.UNDONE.ordinal) }

        /** Throws away the oldest files in [dir], down to [count] of them and [room] bytes. The newest and what was cut off stay. */
        fun tidy(dir: File, room: Long = 200_000_000, count: Int = 12) {
            var sum = 0L; var n = 0
            dir.listFiles { f -> f.name.endsWith(".part") }?.forEach { it.delete() }
            for (f in dir.listFiles { f -> f.name.endsWith(".mlm") }.orEmpty().sortedByDescending { it.name }) {
                sum += f.length(); n++
                if (n > 1 && (n > count || sum > room) && head(f)?.state != State.WRITING) { sum -= f.length(); f.delete() }
            }
        }

        fun head(file: File): Head? = try {
            java.io.DataInputStream(file.inputStream().buffered(1 shl 12)).use { f ->
                require(f.readInt().let { it == MAGIC || it == MAGIC2 }); val state = State.entries.getOrElse(f.read()) { State.UNDONE }
                val time = f.readLong(); val sectors = f.readLong(); Head(file, f.readUTF(), time, sectors, state)
            }
        } catch (e: IOException) { null } catch (e: IllegalArgumentException) { null }

        /** Null if the file isn't whole. */
        fun read(file: File): Journal? = try {
            java.io.DataInputStream(file.inputStream().buffered(1 shl 16)).use { raw ->
                val kind = raw.readInt(); require(kind == MAGIC || kind == MAGIC2); raw.read()
                val crc = CRC32()
                val f = java.io.DataInputStream(java.util.zip.CheckedInputStream(raw, crc))
                val time = f.readLong(); val sectors = f.readLong(); val label = f.readUTF(); val n = f.readInt()
                val runs = List(n) { val lba = f.readLong(); val c = f.readInt(); require(c in 1..4096); val d = ByteArray(c * SECTOR).also { f.readFully(it) }; Run(lba, d) to ByteArray(c * SECTOR).also { f.readFully(it) } }
                val veil = if (kind == MAGIC) emptyList() else List(f.readInt().also { require(it in 0..24) }) { val lba = f.readLong(); val c = f.readInt(); require(c in 1..24); val x = List(3) { ByteArray(c * SECTOR).also { b -> f.readFully(b) } }; Veil(lba, x[0], x[1], x[2]) }
                val sum = crc.value
                require(raw.readLong() == sum)
                Journal(file, label, time, sectors, runs, veil)
            }
        } catch (e: IOException) { null } catch (e: IllegalArgumentException) { null }
    }
}
