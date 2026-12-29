package com.au12.mlm.ui

import androidx.compose.animation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.au12.mlm.*
import com.au12.mlm.core.CameraModel
import com.au12.mlm.core.Cameras

/** All cameras, with a field to search in. [found]: the one that the card is from. */
@Composable internal fun CameraList(on: String?, found: String?, press: (CameraModel) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    SearchField(text, "Name, such as 6D or Rebel T3i", "Search cameras") { text = it }
    val all = Cameras.search(text)
    if (all.isEmpty()) Body("No camera with that name. Magic Lantern doesn't run on all of Canon's cameras.", Modifier.padding(4.dp, 16.dp))
    val first = all.filter { it.id == found }
    for ((title, l) in listOf(
        "Photos on this card" to first,
        "In the app" to all.filter { it.stage == CameraModel.Stage.BUILT_IN && it !in first },
        "Builds by the Magic Lantern team" to all.filter { it.stage == CameraModel.Stage.WORKS && it !in first },
        "In the works: bring your own build" to all.filter { it.stage == CameraModel.Stage.EARLY && it !in first },
    )) if (l.isNotEmpty()) {
        Group(title)
        Sheet { l.forEachIndexed { i, c -> if (i > 0) Divider(56); Choice(c.name, listOf(c.also.takeIf { "Rebel" in it || "Kiss" in it || "9000" in it }.orEmpty(), firmwares(c), medium(c)).filter { it.isNotEmpty() }.joinToString(". "), c.id == on) { press(c) } } }
    }
}

/** [why]: "card" says what this card is for, "pick" goes on to what can be put on it, "get" to where a build comes from. */
@Composable internal fun CameraPage(s: UiState, a: Actions, way: Way, why: String) = Sub("Which camera?", way::back) {
    if (why == "card") { Sheet { Choice("Find it out", "From the photos on the card, or from the Magic Lantern on it", s.asked == null) { a.camera(null); way.back() } }; Spacer(Modifier.height(16.dp)) }
    CameraList(if (why == "get") null else s.asked?.id ?: if (why == "pick") null else "", Cameras.byExif(s.card?.model)?.id) { c ->
        when (why) { "get" -> way.turn(Page.GET, c.id); "pick" -> { a.camera(c); way.turn(Page.PICK) }; else -> { a.camera(c); way.back() } }
    }
}

/** From the makers' page, through the browser, into the library. */
@Composable internal fun GetPage(s: UiState, a: Actions, way: Way, id: String) = Sub("Get a build", way::back) {
    val c = Cameras.byId(id) ?: return@Sub
    Sheet { RowItem(Sign.CAMERA, c.name, medium(c)) { way.turn(Page.CAMERA, "get") } }
    Spacer(Modifier.height(16.dp))
    val mine = s.packs.orEmpty().filter { it.camera == id && it.builtIn }
    if (mine.isNotEmpty()) {
        Body("Nothing to download: it comes with this app.", Modifier.padding(bottom = 12.dp))
        Sheet { mine.forEachIndexed { i, p -> if (i > 0) Divider(); RowItem(Sign.LAMP, p.name, about(p)) { way.open(Page.BUILD, p.id) } } }
        Group("Another build")
        Sheet { RowItem(Sign.ADD, "Add a file", "A zip on this phone") { a.file(null) } }
        return@Sub
    }
    val has = s.card?.takeIf { Cameras.byExif(it.model)?.id == id }?.firmware?.let { Regex("\\d+\\.\\d+\\.\\d+").find(it)?.value }
    Sheet {
        Step(1, "Check the camera's firmware", "In the camera, in manual mode: MENU, one of the yellow tabs with the wrench, Firmware ver. It has to be ${c.firmware.joinToString(" or ")}. Magic Lantern doesn't start with any other." +
            if (has == null) "" else if (has in c.firmware) " The newest photo on the card was taken with $has, which is right." else " The newest photo on the card was taken with $has, so this won't work.") { What("Why it has to match", "firmware", way) }
        Divider(60)
        if (c.page != null) Step(2, "Download the newest build", "This app has no internet access, so your browser does it. " + if (c.firmware.size > 1) "There are builds for ${c.firmware.joinToString(" and for ")}: take the one for your camera." else "Leave the zip as it is.") {
            Big("Open the page in the browser", Modifier.fillMaxWidth().padding(top = 12.dp)) { a.link(c.page!!) }
        } else Step(2, "Find a build", "The Magic Lantern team has none for this camera yet. Some people work on it, and their builds are tests: use one only if you trust who made it.")
        Divider(60)
        Step(3, "Come back and add the file", "The app looks whether the zip is whole and for which camera it is made. Opening or sharing it with this app does the same.") {
            Outline("Add the file", Modifier.fillMaxWidth().padding(top = 12.dp)) { a.file(null) }
        }
    }
}
