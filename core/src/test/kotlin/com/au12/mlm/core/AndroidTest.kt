package com.au12.mlm.core

import java.io.File
import kotlin.test.*

/** What Android itself does to a camera card, with its own programs (vold: sgdisk, mkfs.exfat and fsck.exfat). */
class AndroidTest {
    private fun full(blank: String = "exfat-8") = Practice.blank(blank).also { Practice.fill(it, 40, 7, 150_000) }
    private fun starts(c: MemoryBlocks) = Opening(Overlay(c)).volume!!
    private fun write(c: MemoryBlocks, up: Checkup) { val f = File.createTempFile("journal", ""); up.plan(f, "test").write(c); f.delete() }

    /** Formatted as a card for photos: it looks fine and empty, but the photos from before are there. Installing must not cost one. */
    @Test fun formatted() {
        val card = full(); val v = starts(card); val was = Rig.photos(card); val places = photoSectors(card)
        // --typecode=0:0c00 --gpttombr=1, whatever the file system is
        val b = card.read(0); b.p8(450, 0x0C); card.write(0, 1, b)
        val (code, out) = Rig.android(card, v.start, card.read(v.start).u64(72), "mkfs.exfat", "-n", "External"); assertEquals(0, code, out)
        val content = places.mapValues { (_, l) -> l.map { card.read(it) } }
        val alive = places.size
        val up = Checkup(card, Rig.eosr)
        assertTrue(up.findings.any { it.id == "table" }); assertEquals(0, up.photos)
        println("formatted by Android: ${up.older} of $alive photos seen in the free space")
        assertTrue(up.older >= 30, "${up.older}")
        // and all of them can be put back into folders
        val back = card.copy(); write(back, Checkup(back, Rig.eosr, Wish(search = Wish.ALL, deleted = true), up.seen))
        assertTrue(Checkup(back, Rig.eosr).healthy); assertEquals("", Rig.fsck(back)); println("put back: ${Rig.photos(back).keys.count { it in was }} of ${was.size}")
        assertTrue(Rig.photos(back).keys.count { it in was } >= 39)
        write(card, up)
        assertTrue(Checkup(card, Rig.eosr).healthy); assertEquals("", Rig.fsck(card))
        val gone = places.count { (h, l) -> l.withIndex().any { (i, s) -> !card.read(s).contentEquals(content[h]!![i]) } }
        assertTrue(gone <= alive - up.older, "$gone written over")
        val found = ArrayList<Rescue.Hit>(); Rescue(card).search(found = { found += it }, stop = { false }.let { _ -> var n = 0; { ++n > 400 } })
        assertTrue(found.count { it.ending == "CR3" } >= 25, "${found.size}")
    }

    /** A phone or a computer has made a GPT table. Cameras only know the old kind. */
    @Test fun gpt() {
        val card = Practice.blank("exfat-8")
        for (s in card.used.toList()) card.write(s, 1, ByteArray(SECTOR))
        val (code, out) = Rig.android(card, 0, card.sectors, "sgdisk", "--new=0:0:-0", "--typecode=0:0700"); assertEquals(0, code, out)
        assertEquals(0xEE, card.read(0).u8(450))
        val at = 2048L
        val (c2, o2) = Rig.android(card, at, card.sectors - at - 2048, "mkfs.exfat", "-n", "External"); assertEquals(0, c2, o2)
        val first = card.read(0); Practice.fill(card, 20, 3, 150_000); card.write(0, 1, first); val was = Rig.photos(card); assertEquals(20, was.size)
        val up = Checkup(card, Rig.eosr); assertEquals(20, up.photos); assertTrue(up.findings.any { it.id == "table" }, "${up.findings.map { it.id }}")
        write(card, up)
        assertEquals(7, card.read(0).u8(450)); assertEquals(at, card.read(0).u32(454)); assertEquals(was, Rig.photos(card).filterKeys { it in was }); assertTrue(Checkup(card, Rig.eosr).healthy)
    }

    /** Taken over as the phone's own storage: said so, and nothing is written. */
    @Test fun adopted() {
        val card = full()
        val (code, out) = Rig.android(card, 0, card.sectors, "sh", "-c", "sgdisk --zap-all $0 >/dev/null; sgdisk --new=0:0:+16M --typecode=0:19A710A2-B3CA-11E4-B026-10604B889DCF --change-name=0:android_meta --new=0:0:-0 --typecode=0:193D1EA4-B3CA-11E4-B075-10604B889DCF --change-name=0:android_expand $0"); assertEquals(0, code, out)
        val up = Checkup(card, Rig.eosr)
        assertTrue(up.opening.adopted, "$out"); assertNull(up.volume); assertTrue(up.overlay.isClean)
    }

    /** Every folder and mark that Android leaves on a card: no harm done, and gone when asked for. */
    @Test fun leftovers() {
        val card = full(); val was = Rig.photos(card)
        val o = Overlay(card); val v = Opening(o).volume!!
        for (d in listOf("Music", "Podcasts", "Ringtones", "Alarms", "Notifications", "Pictures/.thumbnails", "Movies/.thumbnails", "Music/.thumbnails", "Download", "Documents", "Audiobooks", "Recordings", "Android/data", "Android/media", "Android/obb", "LOST.DIR")) v.mkdirs(d)
        for (d in listOf("Pictures", "Movies", "Music")) { v.write("$d/.thumbnails/.nomedia", ByteArray(0)); v.write("$d/.thumbnails/.database_uuid", ByteArray(36) { 65 }) }
        v.finish(); Rig.apply(o, card)
        val up = Checkup(card, Rig.eosr); assertTrue(up.leftovers >= 13, "${up.leftovers}")
        write(card, up); assertEquals(was, Rig.photos(card))
        assertEquals(setOf("DCIM", "MISC", "ML", "FILMBACK", "autoexec.bin"), starts(card).let { x -> x.list(x.root).nodes.map { it.name }.toSet() })
        assertEquals("", Rig.fsck(card))
    }

    /** Magic Lantern's mark, set in the camera, and then Android's check: both have to survive each other. */
    @Test fun flags() {
        val card = full(); write(card, Checkup(card, Rig.eosr)); val v = starts(card); val n = card.read(v.start).u64(72)
        val a = card.read(v.start, 12)
        val (code, out) = Rig.android(card, v.start, n, "fsck.exfat", "-y"); assertEquals(0, code, out)
        assertContentEquals(a, card.read(v.start, 12)); assertTrue(Checkup(card, Rig.eosr).healthy)
        // the mark without its check number, as a careless tool leaves it: Android takes the spare copy, and the mark is gone
        val b = card.read(v.start); b.p8(122, 0x42 xor 1); card.write(v.start, 1, b)
        val (c2, o2) = Rig.android(card, v.start, n, "fsck.exfat", "-y"); println("fsck.exfat -y on a wrong check number: $c2 $o2")
        val up = Checkup(card, Rig.eosr); println("found: ${up.findings.map { it.id }}")
        write(card, up); assertTrue(Checkup(card, Rig.eosr).healthy); assertEquals(Flags.State.START, Flags.read(starts(card)))
    }

    private fun photoSectors(c: MemoryBlocks): Map<String, List<Long>> { val v = starts(c); return v.list(v.find("DCIM/100CANON")!!).nodes.associate { n -> Rig.hash(v.bytes(n)) to v.chain(n).clusters.flatMap { x -> (0 until v.clusterSectors).map { v.lba(x) + it } }.take(((n.size + SECTOR - 1) / SECTOR).toInt()) } }
}
