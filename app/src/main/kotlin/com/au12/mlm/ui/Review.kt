package com.au12.mlm.ui

import androidx.compose.animation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.au12.mlm.*
import com.au12.mlm.core.Finding
import com.au12.mlm.core.Weight

/** Everything that would be changed, in the parts that can be chosen. */
@Composable internal fun ReviewPage(s: UiState, a: Actions, way: Way) {
    val c = s.card ?: return
    val planning = s.busy != null
    val parts = c.findings.groupBy { Part.of(it) }
    val w = s.wish
    val set = { x: com.au12.mlm.core.Wish -> a.wish(x) }
    val warn = warnings(s)
    val put = w.install && s.pack != null && s.pick != NONE && c.refused == null && (c.fresh || s.pick != null) && parts[Part.INSTALL].orEmpty().any { it.id != "ml-own" } && s.camera != null
    // nothing is wrong, and somebody has chosen what to put on it
    val only = c.fresh || (put && parts[Part.FILES] == null && parts[Part.RESTORE] == null)
    Sub(if (only) "Installation" else "Review", way::back, foot = {
        when {
            s.disk?.locked == true -> Body("The card is locked. Take it out, move the small switch on its left side up, and put it in again.", color = paint.care)
            planning -> Big("Updating the plan", Modifier.fillMaxWidth(), enabled = false) {}
            c.plan.sectors == 0 || !c.fixable -> Big("Nothing to write", Modifier.fillMaxWidth(), enabled = false) {}
            else -> {
                Small("${count(c.plan.sectors, "sector")}, ${size(c.plan.sectors * 512L)}, none of them a photo's. The old content is saved on the phone, and can be put back.", Modifier.padding(bottom = 10.dp))
                Big(if (warn.any { !it.stop }) "Write it all the same" else if (only) "Install" else "Write the changes", Modifier.fillMaxWidth()) { way.tab(Tab.CARD); a.fix() }
            }
        }
    }) {
        Body(if (only) "Nothing has been written yet." else "Nothing has been written yet. Choose what is to be done.", Modifier.padding(bottom = 12.dp))
        warn.forEach { Care(it.title, it.text, it.stop) }
        if (put) {
            Group("What happens now")
            Sheet {
                Now(Sign.FILE, "The files go onto the card", if (s.pack!!.modules.isEmpty() && s.pack.camera == "5D") "autoexec.bin and the folder FILMBACK, beside your photos" else "autoexec.bin, which is Magic Lantern itself, and the folder ML beside it"); Divider(62)
                Now(Sign.PLAY, if (c.starts) "The boot flag is set already" else if (w.flags) "The card gets its boot flag" else "The boot flag stays off", if (c.starts || w.flags) "A small mark that tells the camera: start from me" else "The camera won't start from this card then"); Divider(62)
                Now(Sign.PHOTOS, "Your photos stay untouched", "What is overwritten is saved on the phone first, so you can undo it")
            }
            What("How does the camera start it?", "start", way, Modifier.padding(top = 4.dp))
        }
        parts[Part.FILES]?.let { l ->
            Group("Repair the file system")
            Sheet { l.sortedBy { it.weight.ordinal }.forEachIndexed { i, f -> if (i > 0) Divider(); FindingRow(f) } }
            Small("These repairs depend on each other, so they are done together, and before anything else.", Modifier.padding(4.dp, 8.dp))
        }
        val lost = c.lost > 0 || parts[Part.RESTORE] != null
        if ((!only || s.pick == null) && (lost || c.spare > 0 || c.leftovers > 0 || c.unseen > 0 || c.older > 0)) {
            Group("On the card")
            Sheet {
                var first = true
                @Composable fun line(content: @Composable () -> Unit) { if (!first) Divider(16); first = false; content() }
                if (lost) line { Option("Put lost photos back", (if (c.lostBytes > 0) "${count(c.lost, if (c.lostFolders > 0) "photo or folder" else "photo", if (c.lostFolders > 0) "photos and folders" else "photos")} found that no folder lists. " else "Photos that are in no folder the camera looks at. ") + (if (w.restore) "They go to DCIM" else "Left alone. Their place stays reserved"), w.restore, !planning) { set(w.copy(restore = it)) } }
                if (c.leftovers > 0) line { Option("Remove empty phone folders", "Android left them. They do no harm", w.phone, !planning) { set(w.copy(phone = it)) } }
                if (c.older > 0) line {
                    if (w.deleted) Option("Put back deleted photos", "${count(c.photos, "photo")} are in the folders then", true, !planning) { set(w.copy(deleted = false)) }
                    else RowItem(Sign.SEARCH, "Put back deleted photos", "At least ${c.older} are still in the free space. Those you deleted on purpose come back too. Up to ${long(c.free, c)}") { way.tab(Tab.CARD); a.bringBack() }
                }
                if (c.spare > 0) line { Option("Free ${size(c.spare)}", "Marked as used, but no file and no photo was found there. Parts of files that the app doesn't know would be given up", w.release, !planning) { set(w.copy(release = it)) } }
                if (c.unseen > 0) line { RowItem(Sign.SEARCH, "Search ${size(c.unseen)} for lost photos", "Marked as used, but it belongs to no file. About ${long(c.unseen, c)}") { way.tab(Tab.CARD); a.search(com.au12.mlm.core.Wish.ALL) } }
            }
        }
        Group("Magic Lantern")
        Sheet {
            val l = parts[Part.INSTALL].orEmpty()
            val own = l.firstOrNull { it.id == "ml-own" }
            val p = s.pack
            when {
                s.camera == null -> RowItem(Sign.CAMERA, "Choose your camera", c.model?.let { "The photos are from one that isn't on the app's list" } ?: "Then the app shows what fits it") { way.open(Page.PICK) }
                s.pick == NONE -> RowItem(Sign.LAMP, "Nothing is installed", "Only the file system is repaired. Tap to change that") { way.open(Page.PICK) }
                c.refused != null -> RowItem(Sign.LAMP, "Nothing is installed", "${p?.name ?: "This build"} doesn't run in this camera. Tap to choose another one") { way.open(Page.PICK) }
                own != null -> RowItem(Sign.LAMP, "${c.installed?.name ?: "Magic Lantern"} stays as it is", (if (c.installed?.id == null) "It wasn't installed by this app" else "It isn't as it is in the library now") + ". Tap to replace it") { way.open(Page.PICK) }
                p == null -> RowItem(Sign.LAMP, if (c.installed != null) "${c.installed.name} stays as it is" else "Nothing is installed", "The library has no build for ${the(s.named)} yet. Tap to get one") { way.open(Page.PICK) }
                else -> {
                    val before = c.installed?.takeIf { s.pick != null && it.id != p.id }
                    Option("Install ${p.name}", when { !w.install -> "Files on the card stay as they are"; l.isEmpty() -> "All its files are there and right"; else -> l.filter { it.id != "swap" }.joinToString(". ") { f -> f.what }.ifEmpty { "Your settings and photos stay" } } +
                        if (w.install && before != null) ". Replaces ${before.name}" else "", w.install, !planning) { set(w.copy(install = it)) }
                    if (w.install && l.any { it.detail.isNotEmpty() }) Small(l.filter { it.detail.isNotEmpty() }.joinToString("\n") { it.detail }, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp))
                    Divider(16)
                    Option("Set the boot flag", if (c.starts) "It is set: the camera starts from this card" else "The camera only starts Magic Lantern from a card with this mark", c.starts || w.flags, !planning && !c.starts) { set(w.copy(flags = it)) }
                    Divider(16)
                    RowItem(Sign.CAMERA, "For ${the(com.au12.mlm.core.Cameras.byId(p.camera).takeIf { s.named != null })}", listOfNotNull(p.firmware?.let { "Firmware $it" }, "tap to choose something else").joinToString(", ")) { way.open(Page.PICK) }
                }
            }
        }
        if (c.photos > 0) {
            Group("To be on the safe side")
            Sheet { RowItem(Sign.PHOTOS, "Copy photos to the phone first", "${count(c.photos, "photo")}. Nothing here touches them") { a.openPhotos(); way.open(Page.PHOTOS) } }
        }
    }
}

/** One of the things that are about to happen. */
@Composable internal fun Now(sign: Sign, title: String, text: String) = Row(Modifier.fillMaxWidth().padding(16.dp, 11.dp).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
    SignIcon(sign, amber(), 22); Column(Modifier.padding(start = 22.dp)) { Strong(title); Small(text) }
}

/** What of the library goes on this card. A tap plans it and shows the plan. */
@Composable internal fun PickPage(s: UiState, a: Actions, way: Way) = Sub("What goes on the card", way::back) {
    val cam = s.chosen
    val fit = s.fits(cam?.id)
    val now = s.pick ?: s.card?.installed?.id
    fun choose(id: String) { a.pick(id); way.turn(Page.FIX) }
    val found = com.au12.mlm.core.Cameras.byExif(s.card?.model)
    CameraField(cam, found, start = cam == null, note = if (cam != null && cam === found && s.mine != null && s.mine !== cam) "This card is from it, and not from ${the(s.mine)}" else null) { a.camera(it) }
    if (cam != null) {
        for ((title, l) in listOf("Bundles" to fit.filter { it.bundle }, "Builds" to fit.filter { !it.bundle })) if (l.isNotEmpty()) {
            Group(title)
            Sheet { l.forEachIndexed { i, p -> if (i > 0) Divider(56); Choice(p.name, listOf(about(p), if (s.card?.installed?.id == p.id) "On the card now" else "").filter { it.isNotEmpty() }.joinToString(". "), now == p.id) { choose(p.id) } } }
        }
        What("What are builds and bundles?", "builds", way, Modifier.padding(top = 6.dp))
        if (fit.isEmpty()) Body("The library has nothing for ${the(cam)} yet. Get a build first; it is kept on the phone from then on.", Modifier.padding(4.dp, 16.dp))
        Group("Something else")
        Sheet {
            RowItem(Sign.OUT, "Get a build", if (cam.page != null) "From the Magic Lantern team" else "Where they come from") { way.open(Page.GET) }; Divider()
            RowItem(Sign.ADD, "Add a file", "A build or a bundle on this phone, as a zip") { a.file(null) }; Divider()
            RowItem(Sign.REMOVE, "Nothing", "Only repair the file system") { choose(NONE) }
        }
    }
}

/** What is left to do after the card is written: once, and only the person can do it. */
@Composable internal fun FinishPage(s: UiState, a: Actions, way: Way) = Sub("In the camera", way::back, foot = { Big(if (s.practice) "Leave practice" else "Take the card out", Modifier.fillMaxWidth()) { way.tab(Tab.CARD); a.eject() } }) {
    val cam = s.camera
    val fir = (s.packs?.firstOrNull { it.id == s.card?.installed?.id } ?: s.pack)?.fir == true
    val what = s.card?.let { program(it) } ?: "Magic Lantern"
    if (s.justSet) Stage(Show.CARD, Act.DONE, label(s), Modifier.fillMaxWidth().height(150.dp).padding(bottom = 8.dp), "Card in order")
    Body("A camera starts from a card only after a switch inside it has been turned on. That is needed once for each camera, not for each card.")
    if (cam != null) { Spacer(Modifier.height(14.dp)); Sheet { Option("Magic Lantern has run in this camera", "Then the switch is on, and the card is all it needs", cam.id in s.ran) { a.ran(cam, it) } } }
    if (cam == null || cam.id !in s.ran) {
        Group("The first time")
        when {
            cam?.id == "R" -> {
                Sheet { RowItem(Sign.CAMERA, "Let it start from a card", "With a second card of 32 GB or less. The app writes it, and the camera does the rest") { way.tab(Tab.MORE, Page.SWITCH) } }
                Group("Then")
                Sheet {
                    Step(1, "Put this card in and switch on", "Leave the camera alone for two minutes the first time."); Divider(60)
                    Step(2, "Press the trash button", if (s.card?.filmback == true) "Filmback opens." else "Magic Lantern's menu opens.")
                }
            }
            cam?.id == "5D" -> {
                Sheet {
                    Step(1, "Check the firmware", "It has to be 1.1.1. Canon's menu shows it."); Divider(60)
                    Step(2, "Turn on the switch", "With Magic Lantern's installer for this camera. It comes from its makers and isn't in this app."); Divider(60)
                    Step(3, "Put this card in and switch on", "The trash button opens $what.")
                }
                Quiet("Each step in detail, in the browser", color = amber()) { a.link("https://github.com/au12/Filmback-5DC/blob/main/docs/install.md") }
                Small("Don't run the installer a second time: that turns the switch off again.", Modifier.padding(4.dp, 4.dp), paint.care)
            }
            fir -> {
                Sheet {
                    Step(1, "Full battery, this card, camera in manual mode (M)", "The battery must not run out during this."); Divider(60)
                    Step(2, "MENU, yellow tabs with the wrench, Firmware ver.", "It only shows in manual mode. Choose to update, and confirm. The camera doesn't get new firmware: it runs Magic Lantern's installer from the card."); Divider(60)
                    Step(3, "Follow the screen", "The installer says when it is done. Then switch the camera off and on again."); Divider(60)
                    Step(4, "Press the trash button", "Magic Lantern's menu opens.")
                }
            }
            else -> Sheet { Column(Modifier.padding(16.dp)) { Strong("Follow the page that the build came from"); Body("This build has no installer for the camera's firmware menu. Its makers say how to turn the switch on.", Modifier.padding(top = 2.dp)) } }
        }
        Small("The switch is turned on by the camera itself or by Magic Lantern's installer, never by this app.", Modifier.padding(4.dp, 12.dp))
    }
    Group("When it runs")
    Sheet {
        if (what != "Filmback") { RowItem(Sign.BOOK, "Your first five minutes", "Open the menu and try something harmless") { way.open(Page.TOPIC, "first") }; Divider() }
        if (what == "Filmback") { RowItem(Sign.FILM, "Filmback", "Shoot a roll, and develop it in the camera") { way.open(Page.TOPIC, "film") }; Divider() }
        RowItem(Sign.DOCTOR, "It doesn't start", "The app looks at the card and tells you what to try") { way.open(Page.START) }
    }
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
