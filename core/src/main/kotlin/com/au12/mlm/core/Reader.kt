package com.au12.mlm.core

/** The two ends of a USB cable. The app has one for Android; the tests have one that misbehaves. */
interface Pipe {
    /** Bytes that went through, -1 if the reader refused, or [LATE] if it didn't answer in time. */
    fun send(b: ByteArray, at: Int, n: Int): Int
    fun receive(b: ByteArray, at: Int, n: Int): Int
    fun clearSend()
    fun clearReceive()
    /** The reset of a USB disk ("Bulk-Only Mass Storage Reset"). */
    fun reset()
    /** After a reset: both ends count their packets from the beginning again. */
    fun settle() {}
    /** Lets the reader go and takes it again. False if that wasn't possible, and all is as before. */
    fun again(): Boolean = false
    fun rest(ms: Int) = Thread.sleep(ms.toLong())
    /** The highest number of a slot. A reader with one slot says 0. */
    fun slots(): Int
    /** How long to wait for an answer, in milliseconds. */
    var patience: Int
    /** Is the reader still plugged in? */
    var alive: Boolean
    companion object { const val LATE = -2 }
}

/**
 * A USB card reader, spoken to directly: USB Mass Storage, Bulk-Only Transport, and the few SCSI commands it takes.
 * Android has no part in it, so it can't change the card.
 */
class Reader(private val pipe: Pipe, private val log: (String) -> Unit = {}) {
    private var tag = 1

    /** What the reader answers instead of doing what it was asked. */
    class Refused(val key: Int, val code: Int, val more: Int) : java.io.IOException("Reader says %x/%02x/%02x".format(key, code, more)) {
        val noCard get() = key == 2 && code == 0x3A
        val changed get() = key == 6 && code == 0x28
        val again get() = key == 6 || (key == 2 && code == 4) || key == 0xB
        val locked get() = key == 7
    }

    /** Counts up whenever the reader says that a card went or came. A quick hand swaps cards between two looks. */
    private val turns = IntArray(8)

    val slots: Int by lazy { pipe.slots().coerceIn(0, 7) + 1 }

    /**
     * Brings a reader back that has lost its way. A cheap one can need seconds for it, and a fresh start: Adam's
     * (14cd:1212) came back on 2026-12-30 only after it had been let go and taken again. So the first try is quick, and
     * from the second on it gets both.
     */
    private fun recover(tries: Int) {
        if (!pipe.alive) throw CardGone()
        var rest = REST[minOf(tries, REST.size) - 1]
        while (rest > 0) { pipe.rest(minOf(rest, 250)); rest -= 250; if (!pipe.alive) throw CardGone() }
        val again = tries > 1 && pipe.again()
        pipe.reset(); pipe.clearReceive(); pipe.clearSend(); pipe.settle()
        if (tries > 1) log(if (again) "Took the reader anew, after a rest" else "Reset the reader, after a rest")
    }

    /** One command. [data]: what goes out or comes in. */
    private fun command(slot: Int, cmd: ByteArray, data: ByteArray?, at: Int, n: Int, out: Boolean): Int {
        var tries = 0; var silent = 0
        while (true) {
            try { return once(slot, cmd, data, at, n, out).also { if (tries > 0) log("The reader answers again") } }
            catch (e: Refused) { if (tries > 0) log("The reader answers again"); throw e }
            catch (e: Muddle) {
                if (!pipe.alive) throw CardGone(cause = e)
                tries++; if (e.late) silent++
                log("${if (e.late) "No answer" else "Muddled answer"} (${e.message}), try $tries")
                // each silence takes seconds, a wrong answer none
                if (silent > 2 || tries > REST.size) throw ReaderStuck("The reader has stopped answering. Unplug it, plug it in again, and try once more", e)
                recover(tries)
            }
        }
    }

    private class Muddle(m: String, val late: Boolean = false) : java.io.IOException(m)

    private fun once(slot: Int, cmd: ByteArray, data: ByteArray?, at: Int, n: Int, out: Boolean): Int {
        val w = ByteArray(31)
        w.p32(0, 0x43425355); w.p32(4, (tag++).toLong() and 0xffffffffL); w.p32(8, n.toLong())
        w.p8(12, if (out) 0 else 0x80); w.p8(13, slot); w.p8(14, cmd.size); cmd.copyInto(w, 15)
        pipe.patience = if (out && n > 0 || cmd.u8(0) == 0x35) WRITE else if (cmd.u8(0) == 0x28 || cmd.u8(0) == 0x88) READ else SMALL
        pipe.send(w, 0, 31).let { if (it != 31) throw Muddle("command", it == Pipe.LATE) }
        var done = 0
        while (done < n) {
            val k = if (out) pipe.send(data!!, at + done, n - done) else pipe.receive(data!!, at + done, n - done)
            if (k == Pipe.LATE) throw Muddle("data, $done of $n bytes", true)
            if (k < 0) { if (out) pipe.clearSend() else pipe.clearReceive(); break } // it stopped the data: the status says why
            if (k == 0) break
            done += k
            if (!out && k % 512 != 0 && done < n) break
        }
        val s = ByteArray(13)
        var got = pipe.receive(s, 0, 13)
        if (got == 0) got = pipe.receive(s, 0, 13)
        if (got == -1) { pipe.clearReceive(); got = pipe.receive(s, 0, 13) }
        if (got == Pipe.LATE) throw Muddle("status", true)
        if (got != 13 || s.u32(0) != 0x53425355L || s.u32(4) != w.u32(4)) throw Muddle("status $got")
        return when (s.u8(12)) {
            0 -> done
            1 -> throw sense(slot)
            else -> throw Muddle("phase")
        }
    }

    private fun sense(slot: Int): Refused {
        val b = ByteArray(18)
        try { once(slot, byteArrayOf(3, 0, 0, 0, 18, 0), b, 0, 18, false) } catch (e: Refused) { return Refused(4, 0, 0) }
        return Refused(b.u8(2) and 15, b.u8(12), b.u8(13))
    }

    /** Is a card in the slot? */
    fun ready(slot: Int): Boolean {
        for (i in 0 until 6) try { command(slot, ByteArray(6), null, 0, 0, true); return true } catch (e: Refused) {
            if (e.noCard || e.changed) turns[slot]++
            if (e.noCard) return false
            if (!e.again) return false
            Thread.sleep(if (i < 2) 10 else 100)
        }
        return false
    }

    fun name(): String = try { ByteArray(36).let { command(0, byteArrayOf(0x12, 0, 0, 0, 36, 0), it, 0, 36, false); it.text(8, 24).trim { c -> c <= ' ' } } } catch (e: java.io.IOException) { "" }

    fun card(slot: Int): Card {
        var last: Refused? = null
        for (i in 0 until 5) try {
            val b = ByteArray(8)
            command(slot, byteArrayOf(0x25, 0, 0, 0, 0, 0, 0, 0, 0, 0), b, 0, 8, false)
            var n = b.be32(0) + 1; val size = b.be32(4)
            if (n == 0x100000000L) {
                val c = ByteArray(32)
                command(slot, ByteArray(16).also { it.p8(0, 0x9E); it.p8(1, 0x10); it.p8(13, 32) }, c, 0, 32, false)
                n = c.be64(0) + 1
            }
            if (size != SECTOR.toLong()) throw CardError("The card has sectors of $size bytes, which cameras don't use")
            // The lock on the card's side
            val locked = try { val m = ByteArray(4); command(slot, byteArrayOf(0x1A, 0, 0x3F, 0, 4, 0), m, 0, 4, false); m.u8(2) and 0x80 != 0 } catch (e: Refused) { false }
            return Card(slot, n, locked)
        } catch (e: Refused) { if (e.noCard) throw CardGone(); last = e; Thread.sleep(50) }
        throw CardError("The reader can't read this card ($last)")
    }

    inner class Card(private val slot: Int, override val sectors: Long, override val locked: Boolean) : Blocks {
        private val turn = turns[slot]
        /** It was taken out, even if there is one in the slot again. */
        val gone get() = turns[slot] != turn

        private fun move(op: Int, lba: Long, n: Int, b: ByteArray, at: Int, out: Boolean) {
            if (lba < 0 || lba + n > sectors) throw CardError("Sector $lba is outside of the card", lba)
            if (gone) throw CardGone("The card was taken out")
            val cmd = if (sectors <= 0xffffffffL) ByteArray(10).also { it.p8(0, op); be32(it, 2, lba); it.p8(7, n shr 8); it.p8(8, n) }
                else ByteArray(16).also { it.p8(0, op + 0x60); be32(it, 2, lba ushr 32); be32(it, 6, lba and 0xffffffffL); be32(it, 10, n.toLong()) }
            var tries = 0
            while (true) try {
                val k = command(slot, cmd, b, at, n * SECTOR, out)
                if (k == n * SECTOR) return
                if (++tries > 3) throw CardError("Only a part of sector $lba arrived", lba)
            } catch (e: Refused) {
                if (e.noCard || e.changed) { turns[slot]++; throw CardGone("The card was taken out", e) }
                if (e.locked) throw CardError("The card is locked. Move the little switch on its side", lba, e)
                if (++tries > (if (e.again) 5 else 1)) throw if (out) CardError("Sector $lba can't be written (${e.message})", lba, e) else BadPlace("Sector $lba can't be read (${e.message})", lba, e)
                Thread.sleep(20)
            }
        }

        override fun read(lba: Long, count: Int, into: ByteArray, at: Int) {
            var d = 0
            while (d < count) { val n = minOf(PIECE, count - d); move(0x28, lba + d, n, into, at + d * SECTOR, false); d += n }
        }

        override fun write(lba: Long, count: Int, from: ByteArray, at: Int) {
            if (locked) throw CardError("The card is locked. Move the little switch on its side", lba)
            var d = 0
            while (d < count) { val n = minOf(PIECE, count - d); move(0x2A, lba + d, n, from, at + d * SECTOR, true); d += n }
        }

        override fun flush() { try { command(slot, ByteArray(10).also { it.p8(0, 0x35) }, null, 0, 0, true) } catch (e: Refused) { if (e.noCard) throw CardGone() } }
    }

    private fun be32(b: ByteArray, o: Int, v: Long) { for (i in 0 until 4) b.p8(o + i, (v ushr (24 - 8 * i)).toInt() and 0xff) }

    companion object {
        /** How long a reader is left alone before each new try, in milliseconds. */
        private val REST = intArrayOf(0, 300, 1000, 2000, 3000, 4000)
        const val PIECE = 128
        private const val READ = 6000; private const val WRITE = 20_000; private const val SMALL = 4000
    }
}
