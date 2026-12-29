package com.au12.mlm.core

import java.io.File
import kotlin.test.*

/** Cards and disks that no camera has formatted, or not the way the app can work on: they are named, and never written to. */
class OtherCardsTest {
    private fun run(card: MemoryBlocks, at: Long, len: Long, vararg cmd: String) { val (code, out) = Rig.android(card, at, len, *cmd); assertEquals(0, code, out) }
    private fun table(card: MemoryBlocks, vararg parts: Triple<Int, Long, Long>) {
        val t = ByteArray(SECTOR); t.p16(510, 0xAA55)
        parts.forEachIndexed { i, (type, at, n) -> t.p8(450 + i * 16, type); t.p32(454 + i * 16, at); t.p32(458 + i * 16, n) }
        card.write(0, 1, t)
    }
    private fun stays(card: MemoryBlocks, what: String, name: String): Checkup {
        val up = Checkup(card, Rig.five)
        assertEquals(listOf("other"), up.findings.map { it.id }, "$name, start ${up.volume?.start}"); assertTrue(up.overlay.isClean, name); assertFalse(up.healthy)
        assertTrue(what in up.findings[0].detail, up.findings[0].detail)
        return up
    }

    /** A Mac's disk begins with a small part that only the computer uses. */
    @Test fun disks() {
        val n = 125_000_000L; val at = 411648L
        val card = MemoryBlocks(n)
        run(card, 0, n, "sh", "-c", "sgdisk --zap-all $0 >/dev/null; sgdisk -a 1 --new=1:40:409639 --typecode=1:EF00 --new=2:$at:-34 --typecode=2:0700 $0")
        run(card, 40, 409600, "mkfs.fat", "-F", "32", "-n", "EFI")
        run(card, at, n - at - 40, "mkfs.exfat")
        val up = stays(card, "GPT", "Mac"); assertEquals(at, up.volume?.start)
        // its first table gone: there is one more at the end
        card.write(n - 33, 32, card.read(2, 32)); card.write(n - 1, 1, card.read(1).also { it.p64(72, n - 33) }); card.write(1, 1, ByteArray(SECTOR)); stays(card, "GPT", "second table")
    }

    @Test fun small() {
        val card = MemoryBlocks(3_900_000); val len = 3_899_937L
        // it was FAT32 once, and all of that is still inside
        run(card, 8192, 3_891_808, "mkfs.fat", "-F", "32", "-s", "8")
        run(card, 63, len, "mkfs.fat", "-F", "32", "-s", "8")
        table(card, Triple(6, 63, len))
        run(card, 63, len, "mkfs.fat", "-F", "16", "-s", "64", "-R", "1")
        assertNull(stays(card, "FAT16", "FAT16").volume)
        card.write(0, 1, ByteArray(SECTOR)); stays(card, "FAT16", "without a table")
        val whole = MemoryBlocks(1_900_000); run(whole, 0, whole.sectors, "mkfs.fat", "-F", "16"); stays(whole, "FAT16", "no table at all")
    }

    @Test fun computers() {
        for ((what, at, text) in listOf(Triple("NTFS", 3, "NTFS    "), Triple("APFS", 32, "NXSB"), Triple("Mac OS", 1024, "H+"))) {
            val card = MemoryBlocks(8_000_000); val b = ByteArray(3 * SECTOR); b.putText(at, text); card.write(2048, 3, b)
            table(card, Triple(7, 2048, 7_000_000)); stays(card, what, what)
        }
    }

    /** A second part stays in the table when the way to the first one is corrected. */
    @Test fun twoParts() {
        val card = Practice.blank("fat32-1"); Practice.fill(card, 5, 3, 60_000)
        val v = Opening(Overlay(card)).volume!!; val n = card.read(v.start).u32(32); val more = v.start + n + 100
        assertTrue(more + 100 < card.sectors + 100_000)
        val big = MemoryBlocks(card.sectors + 200_000); for (s in card.used) big.write(s, 1, card.read(s))
        table(big, Triple(0x0C, v.start + 7, n - 7), Triple(0x83, more, 50_000))
        val up = Checkup(big, null as Kit?); assertEquals(5, up.photos); Rig.apply(up.overlay, big)
        val t = big.read(0); assertEquals(v.start, t.u32(454)); assertEquals(0x83, t.u8(466)); assertEquals(more, t.u32(470))
    }

    /** Only the second list is kept up to date, and the card says so. */
    @Test fun oneListOnly() {
        val card = Practice.blank("fat32-1"); Practice.fill(card, 8, 3, 90_000); val was = Rig.photos(card)
        val v = Opening(Overlay(card)).volume!!; val b = card.read(v.start); b.p16(40, 0x81); card.write(v.start, 1, b)
        val at = v.start + b.u16(14); val r = java.util.Random(4)
        for (s in 0L until 3) card.write(at + s, 1, ByteArray(SECTOR).also { r.nextBytes(it) })
        val up = Checkup(card, null as Kit?); Rig.apply(up.overlay, card)
        assertEquals(was, Rig.photos(card)); assertEquals("", Rig.fsck(card))
    }

    /** The first sector is whole, but nothing on the card bears it out. */
    @Test fun nothingAgrees() {
        val card = Practice.blank("fat32-1"); val v = Opening(Overlay(card)).volume!!; val b = card.read(v.start)
        for (f in 0..1) card.write(v.start + b.u16(14) + f * b.u32(36), 1, ByteArray(SECTOR) { 0x37 })
        val up = Checkup(card, Rig.five); assertTrue(up.strange); assertTrue(up.overlay.isClean)
    }
}
