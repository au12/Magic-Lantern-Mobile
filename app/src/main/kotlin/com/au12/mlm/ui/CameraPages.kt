package com.au12.mlm.ui

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.au12.mlm.*
import com.au12.mlm.core.CameraModel
import com.au12.mlm.core.Cameras

/** “the EOS 6D”, or “your camera” as long as nobody has said which one it is. */
internal fun the(c: CameraModel?) = when (c) { null, Cameras.OTHER -> "your camera"; Cameras.PRACTICE -> "the practice camera"; else -> "the ${c.name}" }

/**
 * The one place where a camera is chosen: a line with the choice, and the list of all of them below it when it is
 * tapped. [found]: what the photos on the card say. The list ends with one for everybody who isn't on it.
 */
@Composable internal fun CameraField(chosen: CameraModel?, found: CameraModel? = null, modifier: Modifier = Modifier, start: Boolean = false, note: String? = null, open: MutableState<Boolean> = rememberSaveable { mutableStateOf(start) }, pick: (CameraModel) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    Sheet(modifier) {
        if (chosen === Cameras.PRACTICE) { Line("Camera", chosen.name); return@Sheet }
        RowItem(Sign.CAMERA, chosen?.name ?: "Choose your camera", note ?: if (chosen == null) "Then the app shows what fits it" else if (chosen === Cameras.OTHER) "Bring your own build" else listOf(firmwares(chosen), medium(chosen)).joinToString(", "), end = if (open.value) Sign.UP else Sign.DOWN) { open.value = !open.value }
        if (!open.value) return@Sheet
        Divider(0)
        Box(Modifier.padding(8.dp)) { SearchField(text, "Search", "Search cameras", paint.room) { text = it } }
        val all = Cameras.search(text)
        @Composable fun row(c: CameraModel, more: String) = Row(Modifier.fillMaxWidth().selectable(c === chosen, role = Role.RadioButton) { open.value = false; text = ""; pick(c) }.heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Strong(c.name); if (more.isNotEmpty()) Small(more) }
            if (c === chosen) SignIcon(Sign.CHECK, amber(), 20)
        }
        Column(Modifier.fillMaxWidth().heightIn(max = 282.dp).verticalScroll(rememberScrollState())) {
            if (found != null && text.isEmpty()) { row(found, "The photos on this card are from it") }
            for (c in all) if (c !== found || text.isNotEmpty()) { if (c !== all.first() || found != null && text.isEmpty()) Divider(16); row(c, listOf(c.also.takeIf { "Rebel" in it || "Kiss" in it || "9000" in it }.orEmpty(), if (c.stage == CameraModel.Stage.EARLY) "Test builds only" else "").filter { it.isNotEmpty() }.joinToString(". ")) }
        }
        if (all.isNotEmpty()) Divider(0)
        row(Cameras.OTHER, if (all.isEmpty()) "No camera on the list has that name. A build for yours can still work" else "Not on the list. A build for it can still work")
    }
}

/** From the makers' page, through the browser, into the library. */
@Composable internal fun GetPage(s: UiState, a: Actions, way: Way) = Sub("Get a build", way::back) {
    val c = s.chosen
    CameraField(c, start = c == null) { a.camera(it) }
    if (c == null) return@Sub
    Spacer(Modifier.height(16.dp))
    val mine = s.fits(c.id).filter { it.builtIn }
    if (mine.isNotEmpty()) {
        Body("Nothing to download: it comes with this app.", Modifier.padding(bottom = 12.dp))
        Sheet { mine.forEachIndexed { i, p -> if (i > 0) Divider(); RowItem(Sign.LAMP, p.name, about(p)) { way.open(Page.BUILD, p.id) } } }
        Group("Another build")
        Sheet {
            RowItem(Sign.OUT, "Newest Filmback", "Its page opens in the browser. Download the zip under Assets, not the source code") { a.link("https://github.com/au12/Filmback-${if (c.id == "5D") "5DC" else "EOSR"}/releases") }; Divider()
            RowItem(Sign.ADD, "Add a file", "A zip on this phone. Opening or sharing it with this app does the same") { a.file(null) }
        }
        return@Sub
    }
    val has = s.card?.takeIf { Cameras.byExif(it.model)?.id == c.id }?.firmware?.let { Regex("\\d+\\.\\d+\\.\\d+").find(it)?.value }
    Sheet {
        if (c === Cameras.OTHER) {
            Step(1, "Look up your camera", "Magic Lantern's forum has a section for each camera that somebody works on. Not every Canon EOS can run it, and no other make can.") { Outline("Open the forum in the browser", Modifier.fillMaxWidth().padding(top = 12.dp)) { a.link("https://www.magiclantern.fm/forum/") } }
            Divider(60)
            Step(2, "Compare model and firmware", "Take only a build that names your camera and the firmware in it. A build for another camera doesn't start, and can freeze it.") { What("Why it has to match", "firmware", way) }
        } else {
            Step(1, "Check the camera's firmware", "In the camera, in manual mode: MENU, one of the yellow tabs with the wrench, Firmware ver. It has to be ${c.firmware.joinToString(" or ")}. Magic Lantern doesn't start with any other." +
                if (has == null) "" else if (has in c.firmware) " The newest photo on the card was taken with $has, which is right." else " The newest photo on the card was taken with $has, so this won't work.") { What("Why it has to match", "firmware", way) }
            Divider(60)
            if (c.page != null) Step(2, "Download the newest build", "This app has no internet access, so your browser does it. " + if (c.firmware.size > 1) "There are builds for ${c.firmware.joinToString(" and for ")}: take the one for your camera." else "Leave the zip as it is.") {
                Big("Open the page in the browser", Modifier.fillMaxWidth().padding(top = 12.dp)) { a.link(c.page!!) }
            } else Step(2, "Find a build", "The Magic Lantern team has none for this camera yet. Some people work on it, and their builds are tests: use one only if you trust who made it.")
        }
        Divider(60)
        Step(3, "Come back and add the file", "The app looks whether the zip is whole and for which camera it is made. Opening or sharing it with this app does the same.") {
            Outline("Add the file", Modifier.fillMaxWidth().padding(top = 12.dp)) { a.file(null) }
        }
    }
}
