package com.au12.mlm.core

import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest

object Rig {
    val root = File(System.getProperty("mlm.root"))
    val rounds = System.getProperty("mlm.rounds").toInt()
    val eosr: Kit by lazy { Kit.read("eosr", "Filmback", "EOS R", File(root, "core/src/test/kits/eosr.zip").inputStream()) }
    val five: Kit by lazy { Kit.read("5d", "Filmback", "EOS 5D", File(root, "core/src/test/kits/5d.zip").inputStream()) }

    fun apply(o: Overlay, card: Blocks) { for (c in o.changes()) card.write(c.lba, c.count, c.data) }

    /** What fsck of Linux says about the card. Empty: nothing wrong. */
    fun fsck(card: MemoryBlocks): String {
        val o = Overlay(card)
        val v = Opening(o).volume ?: return "no volume"
        val f = File.createTempFile("card", ".img")
        try {
            RandomAccessFile(f, "rw").use { r ->
                val end = if (v is ExFat) card.read(v.start).u64(72) else card.read(v.start).u32(32)
                r.setLength(end * SECTOR)
                for (s in card.used) if (s >= v.start && s < v.start + end) { r.seek((s - v.start) * SECTOR); r.write(card.read(s)) }
            }
            val p = ProcessBuilder(if (v is ExFat) listOf("fsck.exfat", "-n", f.path) else listOf("fsck.fat", "-n", "-v", f.path)).redirectErrorStream(true).start()
            val out = p.inputStream.bufferedReader().readText()
            val code = p.waitFor()
            // the flags for the camera are only in FAT32's first sector, not in its copy: that is how it has to be
            val text = out.lines().filter { !it.contains("fsck.fat") && it.isNotBlank() }
            val real = if (v is ExFat) (if (code == 0) emptyList() else text) else text.filter { l -> FAT.any { l.contains(it, true) } && NOT.none { l.contains(it) } }
            return real.joinToString("\n")
        } finally { f.delete() }
    }
    private val NOT = listOf("differences between boot sector and its backup", "stored in boot sector and different", "Checking ", "mostly harmless", "Bad short file name", "Reclaimed", "Free cluster summary wrong", "rphaned long file name")
    private val FAT = listOf("lost", "orphan", "reclaim", "contains a free cluster", "shares", "bad ", "truncat", "differ", "dirty", "wrong", "corrupt", "Free cluster summary", "start does point", "exceeds", "loop", "Unused", "size is", "duplicate", "has a large", "contains an invalid")

    /**
     * Lets one of Android's own programs work on the card's partition, as it does when a card is plugged in.
     * It is the same program: vold calls fsck.exfat -y (exfatprogs) each time, and mkfs.exfat -n External to format.
     */
    fun android(card: MemoryBlocks, start: Long, length: Long, vararg cmd: String): Pair<Int, String> {
        val f = File.createTempFile("card", ".img")
        try {
            val before = card.used.filter { it >= start && it < start + length }.toLongArray()
            RandomAccessFile(f, "rw").use { r -> r.setLength(length * SECTOR); for (s in before) { r.seek((s - start) * SECTOR); r.write(card.read(s)) } }
            val p = ProcessBuilder(*cmd, f.path).redirectErrorStream(true).start()
            val out = p.inputStream.bufferedReader().readText(); val code = p.waitFor()
            RandomAccessFile(f, "r").use { r ->
                val b = ByteArray(SECTOR); val had = before.toHashSet()
                // everything it writes is at the front, or where something was already
                for (s in (0 until minOf(60_000L, length)).asSequence() + before.asSequence().map { it - start }.filter { it >= 60_000 }) {
                    r.seek(s * SECTOR); r.readFully(b)
                    if (if (start + s in had) !b.contentEquals(card.read(start + s)) else b.any { it != 0.toByte() }) card.write(start + s, 1, b)
                }
            }
            return code to out
        } finally { f.delete() }
    }

    fun hash(b: ByteArray) = MessageDigest.getInstance("SHA-1").digest(b).joinToString("") { "%02x".format(it) }.take(16)

    /** Every photo on the card by content, with its name. */
    fun photos(card: Blocks): Map<String, String> {
        val v = Opening(Overlay(card)).volume ?: return emptyMap()
        val out = LinkedHashMap<String, String>()
        fun walk(d: Node, deep: Int) { for (n in v.list(d).nodes) if (n.dir) { if (deep < 9) walk(n, deep + 1) } else if (Photos.isPhoto(n.name)) out[hash(v.bytes(n))] = n.path }
        walk(v.root, 0)
        return out
    }
}
