package com.au12.mlm.core

import java.io.File
import java.nio.file.Files as Disk
import kotlin.test.*

/** What is seen of a card at first sight, and one Magic Lantern in the place of another. */
class GlanceTest {
    private fun vol(c: Blocks) = Opening(Overlay(c)).volume!!
    private fun raw(card: MemoryBlocks, what: (Volume) -> Unit) { val o = Overlay(card); val v = Opening(o).volume!!; what(v); v.finish(); Rig.apply(o, card) }
    private fun put(card: MemoryBlocks, k: Kit, wish: Wish = Wish()): Checkup { val up = Checkup(card, k, wish.copy(replace = true, restore = false, phone = false)); assertTrue(up.findings.none { it.id == "full" }); Rig.apply(up.overlay, card); assertEquals("", Rig.fsck(card)); return up }
    private fun bytes(c: Blocks, p: String) = vol(c).let { v -> v.find(p)?.let { v.bytes(it) } }

    @Test fun nothingIsWritten() = listOf("exfat-128", "fat32-32", "fat32-1", "exfat-8").forEach { n ->
        val c = Practice.blank(n); Practice.fill(c, 9, size = 60_000); raw(c) { OnCard.install(it, Rig.eosr, null); Flags.write(it, Flags.State.START); it.write("DCIM/100CANON/IMG_1700.JPG", ByteArray(900)); it.write("ML/VRAM0.JPG", ByteArray(900)) }
        val w = c.writes; c.locked = true; val g = Glance(Cache(Watched(c, Trace())))
        assertEquals(w, c.writes); assertEquals(10, g.photos.size); assertEquals(9, Photos.shots(g.photos.map { it.path }).size)
        assertEquals("Canon EOS R", g.newest?.model); assertTrue(g.lantern && g.filmback && g.starts); assertEquals("eosr", g.installed?.id); assertEquals(listOf("filmback"), g.modules.filterValues { it }.keys.toList()); assertEquals(emptyList(), g.strangers)
    }

    @Test fun anythingElse() {
        assertNull(Glance(MemoryBlocks(4_000_000)).volume)
        val c = Practice.blank("fat32-1"); assertEquals(0, Glance(c).photos.size); assertFalse(Glance(c).lantern)
        // put there by a computer, with a stranger beside it
        raw(c) { v -> for ((p, b) in Rig.eosr.files) v.write(p, b); v.write("EOSR0180.FIR", ByteArray(3_000_000)); v.write("ML-SETUP.FIR", ByteArray(40_000)) }
        val g = Glance(c); assertNull(g.installed); assertTrue(g.lantern); assertFalse(g.starts); assertEquals("R" to "1.8.0", g.madeFor?.let { it.first.id to it.second }); assertTrue(g.says.orEmpty().startsWith("20"), g.says); assertEquals(listOf("EOSR0180.FIR"), g.strangers)
        // a place that can't be read is no reason to say nothing
        c.bad += vol(c).let { v -> v.lba(v.find("autoexec.bin")!!.first) + 3 }; assertTrue(Glance(c).lantern)
    }

    /** What can't be read may be a folder full of photos: then nobody hears that all are safe. */
    @Test fun whatIsHidden() {
        for (n in listOf("exfat-8", "fat32-1")) {
            val c = Practice.blank(n); Practice.fill(c, 6, size = 40_000); raw(c) { it.write("DCIM/100CANON/MVI_1.MOV", ByteArray(0)); it.write("DCIM/100CANON/notes.txt", ByteArray(5)); it.write("DCIM/CANONMSC/M0100.CTG", ByteArray(5)) }
            val g = Glance(c); assertFalse(g.hidden); assertEquals(6, g.photos.size); assertEquals(setOf("DCIM/100CANON/MVI_1.MOV", "DCIM/100CANON/notes.txt"), g.loose.toSet())
            val v = vol(c); c.bad += v.lba(v.find("DCIM/100CANON")!!.first); assertTrue(Glance(c).hidden, n)
        }
    }

    @Test fun whatItSays() {
        for ((t, w) in listOf("xx\u0000Magic Lantern Nightly.2018Jul03.5D3113\u0000" to "Nightly.2018Jul03.5D3113", "\u0000Magic Lantern 2025-06-20.6D.116\u0000" to "2025-06-20.6D.116", "\u0000magiclantern-crop_rec_4k.2018Jul22.5D3113\u0000" to "magiclantern-crop_rec_4k.2018Jul22.5D3113", "Built on 2025-06-20" to null)) assertEquals(w, Glance.says(t.toByteArray(Charsets.ISO_8859_1)))
        for ((a, b, same) in listOf(Triple("magiclantern-Nightly.2018Jul03.6D116.zip", "magiclantern-Nightly.2017Jan27.6D116", true), Triple("magiclantern-Nightly.2018Jul03.5D3113", "magiclantern-crop_rec_4k.2018Jul22.5D3113", false),
            Triple("magiclantern.2025-06-20.6D.116", "magiclantern.2025-09-01.6D.116 (1).zip", true), Triple("Filmback 0.6.0", "Filmback 0.10.0-test2", true), Triple("Filmback 0.1.0", "Magic Lantern", false), Triple("2025-06-20.6D.116", "magiclantern.2025-09-01.6D.116.zip", true), Triple("1.2.3", "1.2.4", false))) assertEquals(same, Library.sameLine(a, b), "$a, $b: ${Library.line(a)}, ${Library.line(b)}")
    }

    /** From one build to another and back: everything is as it was, the settings too, and no photo was touched. */
    @Test fun thereAndBack() {
        val dir = Disk.createTempDirectory("lib").toFile(); val l = Library(dir)
        fun add(f: String, n: String) = File(Rig.root, "core/src/test/kits/$f").let { l.add(it, l.inspect(it, n) as Incoming.Build) }
        val a = add("eosr.zip", "Filmback-EOSR.zip"); val c = Practice.blank("fat32-32"); Practice.fill(c, 6, size = 60_000); val photos = Rig.photos(c)
        put(c, l.kit(a.id)); raw(c) { it.write("ML/SETTINGS/MAGIC.CFG", "focus.peaking = 1\n".toByteArray()); it.write("ML/scripts/mine.lua", "-- mine\n".toByteArray()); it.write("ML/modules/mymod.mo", ByteArray(300)); it.write("${Films.FOLDER}/NIGHT.FLM", "NAME Night\n".toByteArray()); Modules(it).switch("lua", true) }
        val before = vol(c).let { v -> OnCard.read(v).files.mapValues { Manifest.sum(it.value) } + OnCard.settings(v).mapValues { Manifest.sum(it.value) } }
        // kept on the phone first, once by reading everything and once by the list
        val whole = vol(c).let { v -> l.save(OnCard.read(v), "Before", "R", OnCard.installed(v), OnCard.settings(v)) }; val quick = vol(c).let { v -> l.save(OnCard.read(v, quick = true), "Before", "R", OnCard.installed(v), OnCard.settings(v)) }
        assertEquals(l.kit(whole.id).files.keys, l.kit(quick.id).files.keys); assertEquals(whole.on, quick.on)
        val other = Kit("other", "Another", "R", Rig.eosr.mlOnly().files + ("autoexec.bin" to ByteArray(300_000) { 7 }) + ("ML/data/new.txt" to "new".toByteArray()), null, false).knowing(setOf("1 1 X.FLM"))
        put(c, other, Wish(settings = false, films = setOf("NIGHT.FLM")))
        assertNull(bytes(c, "ML/SETTINGS/MAGIC.CFG")); assertNull(bytes(c, "${Films.FOLDER}/NIGHT.FLM")); assertNotNull(bytes(c, "ML/scripts/mine.lua")); assertEquals("other", OnCard.installed(vol(c))!!.id); assertEquals(photos, Rig.photos(c))
        assertFalse(Modules(vol(c)).list().first { it.name == "mymod" }.on)
        raw(c) { it.write("ML/SETTINGS/OTHER.CFG", "x\n".toByteArray()) }
        put(c, l.kit(quick.id), Wish(settings = false))
        val after = vol(c).let { v -> OnCard.read(v).files.mapValues { Manifest.sum(it.value) } + OnCard.settings(v).mapValues { Manifest.sum(it.value) } }
        val x = before.mapKeys { it.key.uppercase() }; val y = after.mapKeys { it.key.uppercase() }; assertEquals(emptyMap(), (x.keys + y.keys).filter { x[it] != y[it] }.associateWith { "${x[it]} ${y[it]} ${l.kit(quick.id).files.keys.filter { k -> "SETTINGS" in k }}" }); assertEquals(photos, Rig.photos(c))
        // kept, if somebody wants that
        put(c, other, Wish(settings = true)); assertNotNull(bytes(c, "ML/SETTINGS/MAGIC.CFG")); assertNotNull(bytes(c, "${Films.FOLDER}/NIGHT.FLM"))
        dir.deleteRecursively()
    }
}

class InCameraTest {
    /** Every camera gets steps for everything, and none is told to press a button that it doesn't have. */
    @Test fun steps() {
        for (c in Cameras.all + Cameras.OTHER + null) for (p in InCamera.Part.entries) for (film in listOf(false, true)) {
            val s = InCamera.steps(p, c, film); if (c?.id == "R" && p == InCamera.Part.OFF) { assertTrue(s.isEmpty()); continue }
            assertTrue(s.isNotEmpty()); for (x in s) { assertTrue(x.text.trim().endsWith(".") || x.text.trim().endsWith("!"), x.text); assertTrue(x.title.length < 70) }
            if (c?.id == "EOSM" && p != InCamera.Part.FIRMWARE) assertTrue(s.none { "trash" in it.title + it.text })
        }
    }
    /** The script comes and goes without a trace, and a file that isn't the app's stays. */
    @Test fun scripts() {
        val card = Practice.blank("fat32-32"); val v = Opening(Overlay(card)).volume!!; assertEquals("FAT32", v.kind)
        fun change(f: (Volume) -> Unit) = Rig.apply(Checkup(card, null as Kit?, Wish(restore = false, phone = false, install = false, flags = false), change = f).overlay, card)
        fun now() = Opening(Overlay(card)).volume!!
        change { Scripts.put(it, Scripts.Job.INFO) }; assertEquals(Scripts.Job.INFO, Scripts.on(now())); assertEquals(Flags.State.SCRIPT, Flags.read(now())); assertEquals(Scripts.Job.INFO, Glance(card).script)
        change { Scripts.put(it, Scripts.Job.ON) }; assertEquals(Scripts.Job.ON, Scripts.on(now())); change { Scripts.clear(it) }
        assertEquals(null, Scripts.on(now())); assertEquals(Flags.State.NONE, Flags.read(now())); assertEquals(null, now().find("script.req"))
        change { it.write("extend.m", "mine".toByteArray()) }; change { Scripts.clear(it) }; assertTrue(now().find("extend.m") != null)
        assertEquals(emptyList(), Glance(card).loose); change { it.write("notes.txt", "mine".toByteArray()) }; assertEquals(listOf("notes.txt"), Glance(card).loose)
    }
}
