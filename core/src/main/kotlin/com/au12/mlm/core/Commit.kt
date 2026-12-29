package com.au12.mlm.core

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.zip.CRC32

/**
 * Takes a finished change to the card. Before the first sector is written, the phone has a file with what is there now
 * and what will be: if the cable is pulled in the middle, the rest is written the next time, or all of it is taken back.
 */
class Journal private constructor(val file: File, val label: String, val time: Long, val sectors: Long, private val runs: List<Pair<Run, ByteArray>>, private val stateAt: Long) {
    enum class State { PLANNED, WRITING, DONE, UNDONE }

    var state: State
        get() = RandomAccessFile(file, "r").use { it.seek(4); State.entries.getOrElse(it.read()) { State.UNDONE } }
        private set(s) = RandomAccessFile(file, "rwd").use { it.seek(4); it.write(s.ordinal) }

    val bytes get() = runs.sumOf { it.first.data.size.toLong() }

    enum class Match { ALL_OLD, ALL_NEW, BETWEEN, OTHER }

    /** Is this the card that the file was made for, and how far did the writing get? */
    fun match(card: Blocks): Match {
        if (card.sectors != sectors) return Match.OTHER
        var old = 0; var new = 0
        for ((r, was) in runs) {
            val now = try { card.read(r.lba, r.count) } catch (e: CardError) { return Match.OTHER }
            for (i in 0 until r.count) {
                val a = i * SECTOR; val e = a + SECTOR
                val isNew = java.util.Arrays.equals(now, a, e, r.data, a, e); val isOld = java.util.Arrays.equals(now, a, e, was, a, e)
                if (!isNew && !isOld) return Match.OTHER
                if (isNew && !isOld) new++; if (isOld && !isNew) old++
            }
        }
        return if (old == 0) Match.ALL_NEW else if (new == 0) Match.ALL_OLD else Match.BETWEEN
    }

    /** Writes everything and reads it back. If the card doesn't take it, everything is put back as it was. */
    fun write(card: Blocks, fresh: () -> Unit = {}, progress: (Float) -> Unit = {}) {
        state = State.WRITING
        try {
            put(card, runs.map { it.first }, fresh, progress)
        } catch (e: CardError) {
            try { put(card, runs.map { (r, was) -> Run(r.lba, was) }, fresh) {}; state = State.UNDONE } catch (x: IOException) { throw e }
            throw CardError("The card doesn't keep what is written to it. Everything is as it was before", e.lba, e)
        }
        state = State.DONE
    }

    fun undo(card: Blocks, fresh: () -> Unit = {}, progress: (Float) -> Unit = {}) {
        put(card, runs.map { (r, was) -> Run(r.lba, was) }.reversed(), fresh, progress)
        state = State.UNDONE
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
        private const val MAGIC = 0x4D4C4D31 // MLM1

        /** [first]: where the file system's own part ends. Files go to the card before what leads to them. */
        fun plan(card: Blocks, changes: List<Run>, heap: Long, label: String, file: File, now: Long = System.currentTimeMillis()): Journal {
            val order = changes.sortedWith(compareBy({ if (it.lba >= heap) 0 else 1 }, { if (it.lba >= heap) it.lba else -it.lba }))
            val runs = order.map { r -> r to try { card.read(r.lba, r.count) } catch (e: CardError) {
                // it can't be read, so there is nothing to put back but zeros
                ByteArray(r.count * SECTOR).also { b -> for (i in 0 until r.count) try { card.read(r.lba + i, 1, b, i * SECTOR) } catch (e: CardError) {} }
            } }
            val part = File(file.path + ".part")
            val crc = CRC32()
            RandomAccessFile(part, "rw").use { f ->
                f.setLength(0)
                val out = java.io.DataOutputStream(java.io.BufferedOutputStream(object : java.io.OutputStream() {
                    override fun write(b: Int) { crc.update(b); f.write(b) }
                    override fun write(b: ByteArray, o: Int, n: Int) { crc.update(b, o, n); f.write(b, o, n) }
                }, 1 shl 16))
                f.writeInt(MAGIC); f.write(State.PLANNED.ordinal)
                out.writeLong(now); out.writeLong(card.sectors); out.writeUTF(label); out.writeInt(runs.size)
                for ((r, was) in runs) { out.writeLong(r.lba); out.writeInt(r.count); out.write(r.data); out.write(was) }
                out.flush()
                f.writeLong(crc.value)
                f.fd.sync()
            }
            if (!part.renameTo(file)) throw IOException("The phone has no room for the safety copy")
            return Journal(file, label, now, card.sectors, runs, 4)
        }

        fun head(file: File): Head? = try {
            java.io.DataInputStream(file.inputStream().buffered(1 shl 12)).use { f ->
                require(f.readInt() == MAGIC); val state = State.entries.getOrElse(f.read()) { State.UNDONE }
                val time = f.readLong(); val sectors = f.readLong(); Head(file, f.readUTF(), time, sectors, state)
            }
        } catch (e: IOException) { null } catch (e: IllegalArgumentException) { null }

        /** Null if the file isn't whole. */
        fun read(file: File): Journal? = try {
            java.io.DataInputStream(file.inputStream().buffered(1 shl 16)).use { raw ->
                require(raw.readInt() == MAGIC); raw.read()
                val crc = CRC32()
                val f = java.io.DataInputStream(java.util.zip.CheckedInputStream(raw, crc))
                val time = f.readLong(); val sectors = f.readLong(); val label = f.readUTF(); val n = f.readInt()
                val runs = List(n) { val lba = f.readLong(); val c = f.readInt(); require(c in 1..4096); val d = ByteArray(c * SECTOR).also { f.readFully(it) }; Run(lba, d) to ByteArray(c * SECTOR).also { f.readFully(it) } }
                val sum = crc.value
                require(raw.readLong() == sum)
                Journal(file, label, time, sectors, runs, 4)
            }
        } catch (e: IOException) { null } catch (e: IllegalArgumentException) { null }
    }
}
