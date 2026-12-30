package com.au12.mlm.core

import java.util.Random

/** A card reader as a program: it does what the standard says, and now and then what real ones do. */
class FakeReader(var card: MemoryBlocks?, private val r: Random = Random(1), private val trouble: Int = 0) : Pipe {
    private var cmd = ByteArray(0); private var left = 0; private var tag = 0L; private var out = false
    private var data = ByteArray(0); private var pos = 0; private var status = -1
    private var halted = false
    private var key = 0; private var code = 0
    override var alive = true
    var resets = 0; var attention = true; private var swapped = false
    /** Another card, put in so quickly that nobody saw the slot empty. */
    fun swap(c: MemoryBlocks) { card = c; swapped = true }
    private var wedged = false
    override var patience = 1000
    /** From this command on it says nothing any more. -1: never. [waits] is called for each wait that ends without an answer. */
    var deadAfter = -1L
    var commands = 0L; private set
    var waits: (Int) -> Unit = {}
    /**
     * Adam's reader on 2026-12-30: from this command on it only gives wrong answers, and no reset helps. Once it has been let go
     * and taken again, it keeps silent for [mutters] waits, and then all is well.
     */
    var sulksAt = -1L; var mutters = 2; private var sulking = false; private var mute = 0
    var taken = 0
    override fun again(): Boolean { taken++; if (sulking) { sulking = false; mute = mutters }; status = -1; pos = 0; halted = false; return true }
    var rested = 0L
    override fun rest(ms: Int) { rested += ms }
    private fun late(): Int { waits(patience); return Pipe.LATE }

    private fun oops() = trouble > 0 && r.nextInt(trouble) == 0

    override fun send(b: ByteArray, at: Int, n: Int): Int {
        if (!alive) return -1
        if (deadAfter in 0..commands) return late()
        if (sulksAt in 0..commands) { sulksAt = -1; sulking = true }
        if (sulking) return n
        if (wedged) return -1
        if (status == -1) {
            if (n == 31) commands++
            if (n != 31 || b.u32(at) != 0x43425355L) return -1
            if (oops()) { wedged = true; return if (r.nextBoolean()) 31 else -1 }
            tag = b.u32(at + 4); left = b.u32(at + 8).toInt(); out = b.u8(at + 12) == 0
            cmd = b.copyOfRange(at + 15, at + 15 + b.u8(at + 14)); data = ByteArray(0); pos = 0
            if (out && left > 0) { data = ByteArray(left); status = 100 } else run()
            return 31
        }
        if (status == 100) {
            val k = minOf(n, 16384, left - pos)
            if (oops()) { status = 1; key = 0xB; code = 0x47; return -1 }
            System.arraycopy(b, at, data, pos, k); pos += k
            if (pos == left) run()
            return k
        }
        return -1
    }

    private fun refuse(k: Int, c: Int) { key = k; code = c; status = 1; data = ByteArray(0); halted = left > 0 }

    private fun run() {
        val c = card
        status = 0
        if (cmd.u8(0) == 0x12) { data = ByteArray(36).also { it.putText(8, "Fake    Reader") }; return }
        if (cmd.u8(0) == 3) { data = ByteArray(18).also { it.p8(0, 0x70); it.p8(2, key); it.p8(12, code) }; key = 0; code = 0; return }
        if (c == null) return refuse(2, 0x3A)
        if (swapped) { swapped = false; return refuse(6, 0x28) }
        if (attention) { attention = false; return refuse(6, 0x29) }
        when (cmd.u8(0)) {
            0 -> {}
            0x25 -> { data = ByteArray(8); for (i in 0..3) data.p8(i, ((c.sectors - 1) shr (24 - 8 * i)).toInt() and 255); data.p8(6, 2) }
            0x1A -> data = byteArrayOf(3, 0, if (c.locked) 0x80.toByte() else 0, 0)
            0x35 -> {}
            0x28, 0x2A -> {
                val lba = cmd.be32(2); val n = cmd.be16(7)
                try { if (out) c.write(lba, n, data) else data = c.read(lba, n) } catch (e: CardError) { return refuse(if (out && c.locked) 7 else 3, 0x11) } catch (e: CardGone) { alive = false }
                if (!out) pos = 0
            }
            else -> refuse(5, 0x20)
        }
    }

    override fun receive(b: ByteArray, at: Int, n: Int): Int {
        if (!alive) return -1
        if (deadAfter in 0 until commands) return late()
        if (sulking) return -1
        if (mute > 0) { mute--; return late() }
        if (wedged) return -1
        if (halted) return -1
        if (status in 0..1 && !out && pos < data.size) {
            if (oops()) { wedged = true; return -1 }
            val k = minOf(n, 16384, data.size - pos); System.arraycopy(data, pos, b, at, k); pos += k; return k
        }
        if (status in 0..1) {
            val s = ByteArray(13); s.p32(0, 0x53425355); s.p32(4, tag); s.p8(12, status); s.copyInto(b, at); status = -1
            return 13
        }
        return -1
    }

    override fun clearSend() {}
    override fun clearReceive() { halted = false }
    override fun reset() { resets++; wedged = false; halted = false; status = -1; pos = 0 }
    override fun slots() = 0
}
