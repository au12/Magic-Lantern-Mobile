package com.au12.mlm.ui

import androidx.compose.animation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.au12.mlm.*
import com.au12.mlm.core.*

/** Why this can't be written, if it can't. */
private fun stops(s: UiState): Warning? {
    val c = s.check ?: return null; val p = s.pack; val cam = Cameras.byId(p?.camera)
    val read = s.guide?.firmware
    return when {
        c.locked -> Warning("The card is locked", "Take it out, move the small switch on its side up, and put it back in.", true)
        c.refused != null -> Warning("Not for this camera", c.refused.trimEnd('.') + ". It won't be installed.", true)
        c.strangers.isNotEmpty() -> null // has its own words
        cam?.small == true && c.kind == "exFAT" -> Warning("${the(cam).replaceFirstChar { it.uppercase() }} can't read this card", "It is in the format exFAT, which this camera doesn't know. Copy the photos, then format it in this camera, or use another card.", true)
        read != null && p?.firmware != null && s.guide?.camera == p.camera && read in cam?.firmware.orEmpty() && read != p.firmware -> Warning("Made for another firmware", "This build is for ${p.firmware}, and your camera has $read. It wouldn't start.", true)
        c.findings.any { it.id == "full" } -> c.findings.first { it.id == "full" }.let { Warning("The card is too full", it.fix.trimEnd('.') + ". Copy photos to the phone, and delete them in the camera.", true) }
        !c.readable || c.incomplete || c.needsSearch || c.issues.any { !it.fixed } -> Warning("Nothing can be written to this card as it is", "The app looks at the card's own lists before each write, and they aren't in order: ${(c.issues.firstOrNull()?.what ?: "a part of them can't be read").trimEnd('.').replaceFirstChar { it.lowercase() }}. The simplest way: copy the photos, format the card in the camera, and come back.", true)
        else -> null
    }
}

private const val LOW = 15
/** What would be on the card, and what of the old stays. Nothing is written before the button. */
@Composable internal fun PlanPage(s: UiState, a: Actions, way: Way, back: () -> Unit, step: (@Composable () -> Unit)? = null) {
    val c = s.check; val p = s.pack; val now = s.card ?: return; val w = s.wish
    val ready = c != null && p != null && s.pick != null && s.busy == null
    val stop = stops(s); val foreign = c?.strangers?.isNotEmpty() == true; val warn = if (c == null) emptyList() else warnings(s, c)
    val old = now.installed; val same = old?.id != null && old.id == p?.id
    val nothing = ready && (c!!.plan.sectors == 0)
    val leave = { a.unplan(); way.tab(Tab.CARD) }; val builds = { a.unplan(); val g = s.guide; if (step != null && g != null) a.guide(g.copy(at = Guide.Stop.BUILD)) else way.tab(Tab.LIBRARY) }
    val wrong = stop?.title?.let { it.startsWith("Not for") || it.startsWith("Made for") } == true
    val update = same || s.before?.id == p?.id || p != null && old != null && Library.sameLine(old.name, p.name)
    Sub(if (step != null) "Set up a card" else "The plan", back, calm = true, foot = {
        if (s.trouble != null && c == null) Big("Try again", Modifier.fillMaxWidth()) { s.pick?.let { a.pick(it) } ?: back() }
        else if (ready && stop == null && !foreign && !nothing) {
            if (s.battery <= LOW) Care("The phone is at ${s.battery} %", "Charge it first. If it goes off while it writes, the card has to be finished before a camera can use it.")
            Small("Nothing has been written yet. ${size(c!!.plan.sectors * 512L)} will be, and none of it over a photo.", Modifier.padding(bottom = 10.dp))
            if (s.battery <= LOW && s.unkept == null && warn.isEmpty()) { Big("Not now. Change nothing", Modifier.fillMaxWidth(), onClick = leave); Quiet("Install all the same", Modifier.fillMaxWidth(), paint.quiet) { a.fix() } }
            else if (s.unkept != null) { Big("Not now. Change nothing", Modifier.fillMaxWidth(), onClick = leave); Quiet("Go on without keeping it", Modifier.fillMaxWidth(), paint.quiet) { a.fix(true) } }
            else if (warn.isNotEmpty()) { Big("Choose another build", Modifier.fillMaxWidth(), onClick = builds); Quiet("Install it all the same", Modifier.fillMaxWidth(), paint.quiet) { a.fix() } }
            else { Big(if (old == null) "Install" else if (update) "Update" else "Change the build", Modifier.fillMaxWidth()) { a.fix() }; Quiet("Not now. Change nothing", Modifier.fillMaxWidth(), paint.quiet, leave) }
        } else if (nothing && stop == null && !foreign) Big(if (step != null) "Go on: in the camera" else "Done", Modifier.fillMaxWidth()) { val g = s.guide; if (step != null && g != null) { a.unplan(); a.guide(g.copy(at = Guide.Stop.START)) } else leave() }
        else if (ready && wrong) Big("Choose another build", Modifier.fillMaxWidth(), onClick = builds)
        else if (ready && foreign) Big("Copy the photos first", Modifier.fillMaxWidth()) { way.open(Page.PHOTOS) }
        else if (ready) Big("Leave it as it is", Modifier.fillMaxWidth(), onClick = leave)
        else Big("Making the plan", Modifier.fillMaxWidth(), enabled = false) {}
    }) {
        step?.invoke()
        Title(when { p == null -> "Making the plan"; nothing && stop == null && !foreign -> "This build is on the card already"; old == null || s.pick == null -> "Install Magic Lantern?".let { if (p.modules.isEmpty() && p.filmback) "Install Filmback?" else it }; same -> "Put the same build on it again?"; s.before?.id == p.id -> "Go back to the one from before?"; else -> "Change the build?" }, Modifier.padding(bottom = 10.dp).semantics { heading() }, 28)
        if (c == null || p == null) { Body(s.trouble?.let { it.trimEnd('.') + ". Nothing was written." } ?: s.busy?.step?.ifEmpty { null } ?: "Comparing it with the card. It is only read.", Modifier.semantics { liveRegion = LiveRegionMode.Polite }); return@Sub }
        Strangers(c); stop?.let { Care(it.title, it.text, it.stop) }
        if (stop?.title?.startsWith("Nothing can") == true) { Sheet { RowItem(Sign.PHOTOS, "Copy the photos to the phone", "Then format the card in the camera") { way.open(Page.PHOTOS) }; Divider(); RowItem(Sign.FIX, "Check and repair", "The longer way, without formatting") { a.unplan(); way.open(Page.FIX) } }; return@Sub }
        warn.forEach { Care(it.title, it.text, it.stop) }
        s.unkept?.let { Care("What is on the card now can't be kept on this phone", "${it.trimEnd('.').replaceFirstChar { x -> x.uppercase() }}. Nothing was written. If you go on, you can't come back to it with its settings.") }
        Sheet {
            Line("Camera", name(p.camera)); p.firmware?.let { Line("Made for firmware", it) }
            if (old != null) Line("Now on the card", build(s)); Line(if (old != null) "After it" else "Goes on the card", p.name)
        }
        if (stop != null || foreign) return@Sub
        if (now.lantern && s.pick != null) {
            Group("What to keep")
            Sheet {
                val own = p.own.keys.any { it.startsWith("ML/SETTINGS/", true) && !it.endsWith(".en", true) }
                Option("Keep the settings of this card", if (w.settings) (if (own) "In place of those in “${p.name}”" else "Menus and modules are as they were") else (if (own) "“${p.name}” brings its own" else "It starts fresh. The old ones stay on the phone"), w.settings, s.busy == null) { a.wish(w.copy(settings = it)) }
                if (s.ownFilms.isNotEmpty()) {
                    Divider(16)
                    val off = s.ownFilms.keys.count { it in w.films }
                    Option("Keep ${if (s.ownFilms.size == 1) "your film ${s.ownFilms.values.first()}" else "${s.ownFilms.size} films of your own"}", if (off == 0) "They aren't in this build and not in the app" else if (off == s.ownFilms.size) "Off the card. The app keeps them on the phone" else "$off of them go", off < s.ownFilms.size, s.busy == null) { a.wish(w.copy(films = if (it) emptySet() else s.ownFilms.keys)) }
                    if (s.ownFilms.size > 1 && off < s.ownFilms.size) Explain("Choose one by one", "Films that go off the card stay on this phone.", Modifier.padding(horizontal = 10.dp)) { for ((f, n) in s.ownFilms) Option(n, f, f !in w.films, s.busy == null) { on -> a.wish(w.copy(films = if (on) w.films - f else w.films + f)) } }
                }
            }
            if (!update && w.settings) Small("Settings of another kind of build can confuse this one. If it behaves oddly, start fresh.", Modifier.padding(4.dp, 10.dp), paint.care)
        }
        if (c.clash.isNotEmpty()) { Spacer(Modifier.height(12.dp)); Care(if (c.clash.size == 1) "${plain(c.clash[0])} is switched off" else "${c.clash.size} modules of your own are switched off", "${c.clash.joinToString { "$it.mo" }} ${if (c.clash.size == 1) "stays" else "stay"} on the card. " + if (s.wish.settings) "${if (c.clash.size == 1) "It asks" else "They ask"} for things that this build doesn't have, and a module that doesn't fit can keep all others from loading." else "The settings start fresh, so ${if (c.clash.size == 1) "it is" else "they are"} off. Switch ${if (c.clash.size == 1) "it" else "them"} on again under Modules.") }
        if (!nothing) {
        Group("What happens")
        Sheet {
            if (now.lantern && s.unkept == null) { Now(Sign.KEEP, "What is on the card is kept on the phone", "With its settings${if (now.filmback) " and films" else ""}, so that you can go back"); Divider(62) }
            Now(Sign.FILE, if (now.lantern) "The new files take the place of the old ones" else "The files go beside your photos", if (p.modules.isEmpty() && p.camera == "5D") "autoexec.bin and the folder FILMBACK" else "autoexec.bin and the folder ML. Files that aren't Magic Lantern's stay"); Divider(62)
            Now(Sign.PLAY, if (now.starts) "The card is bootable already" else "The card is made bootable", "A mark on the card that lets the camera start from it"); Divider(62)
            Now(Sign.CHECK, "Everything is read back and compared", "Your photos aren't touched, and you can undo it")
        }
        }
        val unfit = p.unfit.keys.filter { it in p.on }
        if (unfit.isNotEmpty()) { Spacer(Modifier.height(12.dp)); Care(if (unfit.size == 1) "One module won't load" else "${unfit.size} modules won't load", "${unfit.joinToString { plain(it) }}: made for another build. One that doesn't fit can keep the others from loading, so switch it off under Modules afterwards.") }
        val also = c.findings.filter { Part.of(it) == Part.FILES && it.fixed }
        if (also.isNotEmpty()) Explain("${count(also.size, "small thing")} about the card ${if (also.size == 1) "is" else "are"} put right on the way", also.joinToString("\n") { it.what.trimEnd('.') + ". " + it.fix.trimEnd('.') + "." })
        What("How does the camera start it?", "start", way)
    }
}

/** Only for whoever has trouble with a card. */
@Composable internal fun RepairPage(s: UiState, a: Actions, way: Way) {
    val c = s.check?.takeIf { !s.planning }
    val back = { a.unplan(); way.back() }
    if (c == null) return Sub("Check and repair", back, foot = { s.disk?.let { Big(if (s.busy != null) s.busy.title else "Check the card", Modifier.fillMaxWidth(), enabled = s.busy == null) { a.check() }; Small("It only reads. Mostly less than a minute.", Modifier.padding(top = 8.dp)) } }) {
        Body("For a card that a camera or a computer has trouble with, for photos that are gone from their folders, or after a phone has “repaired” it. A card that works doesn't need this.", Modifier.padding(bottom = 14.dp))
        if (s.trouble != null) Care("The check didn't get through", s.trouble.trimEnd('.') + ". Nothing was written.")
        Sheet {
            Now(Sign.SEARCH, "First the app looks", "It goes through the card's own lists of files, and compares them"); Divider(62)
            Now(Sign.HELP, "Then you see what it has found", "And choose what is to be done about it"); Divider(62)
            Now(Sign.UNDO, "Only then it writes", "Never over a photo. What was there before is kept on the phone, so you can undo it")
        }
        Explain("Isn't formatting simpler?", "Yes, once the photos are safe. Copy them, format the card in the camera, and put your setup back on it: “Fresh start for this card” leads through it. A repair is for the photos that a copy can't get.")
    }
    val planning = s.busy != null; val w = s.wish; val set = { x: Wish -> a.wish(x) }
    val parts = c.findings.groupBy { Part.of(it) }; val clean = c.good && c.lost == 0
    val lantern = parts[Part.INSTALL].orEmpty().filter { it.id != "swap" }; val flag = parts[Part.FLAG].orEmpty()
    Sub("Check and repair", back, foot = {
        when {
            c.locked -> Body("The card is locked. Take it out, move the small switch on its left side up, and put it in again.", color = paint.care)
            planning -> Big("Updating the plan", Modifier.fillMaxWidth(), enabled = false) {}
            clean -> Big("Done", Modifier.fillMaxWidth()) { back() }
            c.plan.sectors == 0 || !c.fixable -> Outline("Leave it as it is", Modifier.fillMaxWidth()) { back() }
            else -> { Small("Nothing has been written yet. ${count(c.plan.sectors, "sector")}, ${size(c.plan.sectors * 512L)}, none of them a photo's.", Modifier.padding(bottom = 10.dp)); Big("Write the changes", Modifier.fillMaxWidth()) { a.fix() }; Quiet("Leave it as it is", Modifier.fillMaxWidth()) { back() } }
        }
    }) {
        Title(if (clean) "This card is in order" else if (!c.readable || c.incomplete || c.needsSearch) "This needs a closer look" else if (c.issues.isEmpty()) "Nothing that has to be repaired" else "Here is what was found", Modifier.padding(bottom = 4.dp).semantics { heading(); liveRegion = LiveRegionMode.Polite }, 26)
        Body(if (clean) "Its lists fit together, and every file is where they say. Nothing was changed." else "Nothing was changed. Choose what is to be done, or copy the photos and format the card in the camera, which is simpler.", Modifier.padding(bottom = 12.dp))
        if (!clean && s.photos?.isNotEmpty() == true) Sheet { RowItem(Sign.PHOTOS, "Copy the photos to the phone first", if (s.roll?.new.isNullOrEmpty()) "They are all there" else "${Roll.count(s.roll!!.new)}. Nothing here touches them", if (s.roll?.new.isNullOrEmpty()) paint.good else null) { way.open(Page.PHOTOS) } }
        parts[Part.FILES]?.let { l ->
            Group("The file system"); Sheet { l.sortedBy { it.weight.ordinal }.forEachIndexed { i, f -> if (i > 0) Divider(); FindingRow(f) } }
            if (l.count { it.fixed } > 1) Small("These depend on each other, so they are done together, and before anything else.", Modifier.padding(4.dp, 8.dp))
        }
        if (c.needsSearch && c.unseen > 0) { Group("How much to search"); Sheet {
            if (c.unseen > SOME) { RowItem(Sign.SEARCH, "The first ${size(SOME)}", "About ${long(SOME, c)}. Enough to go on") { a.search(SOME) }; Divider() }
            RowItem(Sign.SEARCH, "All ${size(c.unseen)}", "About ${long(c.unseen, c)}. Finds every photo that no folder lists") { a.search(Wish.ALL) }
        } }
        val lost = c.lost > 0 || parts[Part.RESTORE] != null
        if (lost || c.spare > 0 || c.leftovers > 0 || c.unseen > 0 && !c.needsSearch || c.older > 0) {
            Group("On the card")
            Sheet {
                var first = true
                @Composable fun line(content: @Composable () -> Unit) { if (!first) Divider(16); first = false; content() }
                if (lost) line { Option("Put lost photos back", (if (c.lostBytes > 0) "${count(c.lost, if (c.lostFolders > 0) "photo or folder" else "photo", if (c.lostFolders > 0) "photos and folders" else "photos")} found that no folder lists, and that you didn't delete. " else "Photos that are in no folder the camera looks at, and not ones that you deleted. ") + (if (w.restore) "They go to DCIM" else "Left alone. Their place stays reserved"), w.restore, !planning) { set(w.copy(restore = it)) } }
                if (c.leftovers > 0) line { Option("Remove empty phone folders", "Android left them. They do no harm", w.phone, !planning) { set(w.copy(phone = it)) } }
                if (c.older > 0) line {
                    if (w.deleted) Option("Put back deleted photos", "${count(c.photos, "photo")} are in the folders then", true, !planning) { set(w.copy(deleted = false)) }
                    else RowItem(Sign.SEARCH, "Put back deleted photos", "At least ${c.older} are still in the free space. Those you deleted on purpose come back too. Up to ${long(c.free, c)}") { a.bringBack() }
                }
                if (c.spare > 0) line { Option("Free ${size(c.spare)}", "Marked as used, but no file and no photo was found there. Parts of files that the app doesn't know would be given up", w.release, !planning) { set(w.copy(release = it)) } }
                if (c.unseen > 0 && !c.needsSearch) line { RowItem(Sign.SEARCH, "Search ${size(c.unseen)} for lost photos", "Marked as used, but it belongs to no file. About ${long(c.unseen, c)}") { a.search(Wish.ALL) } }
            }
            if (c.older > 0) Small("To have deleted photos on the phone only, use “Recover deleted photos”. Then nothing is written to the card.", Modifier.padding(4.dp, 8.dp))
        }
        if (c.lantern && (lantern.isNotEmpty() || flag.isNotEmpty())) {
            Group("Magic Lantern")
            Sheet {
                val own = lantern.firstOrNull { it.id == "ml-own" }
                if (own != null) RowItem(Sign.LAMP, "${build(s)} stays as it is", "It wasn't put here by this app, or was changed since. Another build goes on it from the Builds page") { a.unplan(); way.tab(Tab.LIBRARY) }
                else if (lantern.isNotEmpty()) { Option("Complete ${s.pack?.name ?: "Magic Lantern"}", lantern.joinToString(". ") { it.what.trimEnd('.') }, w.install, !planning) { set(w.copy(install = it)) }; if (w.install && lantern.any { it.detail.isNotEmpty() }) Small(lantern.filter { it.detail.isNotEmpty() }.joinToString("\n") { it.detail }, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) }
                if (flag.isNotEmpty()) { if (lantern.isNotEmpty()) Divider(16); Option("Make the card bootable", "The camera only starts Magic Lantern from a card with this mark", w.flags, !planning) { set(w.copy(flags = it)) } }
            }
        }
        Quiet("Look at the log", color = amber()) { way.open(Page.LOG) }
    }
}

/** One of the things that are about to happen. */
@Composable internal fun Now(sign: Sign, title: String, text: String) = Row(Modifier.fillMaxWidth().padding(16.dp, 11.dp).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
    SignIcon(sign, amber(), 22); Column(Modifier.padding(start = 22.dp)) { Strong(title); Small(text) }
}

@Composable internal fun FindingRow(f: Finding) = Row(Modifier.fillMaxWidth().padding(16.dp)) {
    val color = when (f.weight) { Weight.STOPS -> paint.stop; Weight.HARMS -> paint.care; else -> paint.quiet }
    SignBox(if (f.fixed) Sign.FIX else Sign.HELP, color)
    Column(Modifier.weight(1f).padding(start = 14.dp)) {
        Strong(f.what)
        Body(f.fix, Modifier.padding(top = 2.dp))
        Text(f.tech.take(200), Modifier.padding(top = 4.dp), color = paint.quiet, fontFamily = Mono, fontSize = 11.sp, lineHeight = 15.sp)
    }
}
