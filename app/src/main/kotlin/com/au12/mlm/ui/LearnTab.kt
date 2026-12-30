package com.au12.mlm.ui

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.au12.mlm.*
import com.au12.mlm.core.Learn
import com.au12.mlm.core.ModuleInfo
import com.au12.mlm.core.Topic

/** What a module is called, and in a few words what it does. The name of its file is all there is if the app doesn't know it. */
internal fun plain(module: String) = Learn.module(module)?.name ?: module
internal fun below(module: String) = Learn.module(module)?.line ?: ""

/** Modules by what they are for, in the order of the knowledge base. Those it doesn't know come last. */
internal fun <T> groups(all: List<T>, name: (T) -> String): List<Pair<String, List<T>>> {
    val by = all.groupBy { Learn.module(name(it))?.group ?: "Others" }
    return (Learn.modules.map { it.group }.distinct() + "Others").mapNotNull { g -> by[g]?.let { l -> g to l.sortedBy { plain(name(it)).lowercase() } } }
}

@Composable internal fun Asking(text: String, open: Boolean, press: () -> Unit) = Row(
    Modifier.clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button, onClickLabel = if (open) "Close" else "Explain", onClick = press).heightIn(min = 48.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically,
) { SignIcon(Sign.HELP, amber(), 17); Text(text, Modifier.weight(1f, false).padding(horizontal = 8.dp), color = amber(), fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold); SignIcon(if (open) Sign.UP else Sign.DOWN, amber(), 13) }

/** A word that may need explaining: the short answer opens in place, and leads to the whole page. */
@Composable internal fun What(text: String, topic: String, way: Way, modifier: Modifier = Modifier) {
    val t = Learn.topic(topic) ?: return
    Explain(text, t.text.takeWhile { !it.startsWith("#") }.filter { it.first().isLetter() || it.startsWith("- ") }.take(3).joinToString("\n") { it.removePrefix("- ") }, modifier) { Quiet("Read more", color = amber()) { way.open(Page.TOPIC, topic) } }
}

@Composable internal fun SearchField(text: String, hint: String, label: String, ground: Color = paint.raised, change: (String) -> Unit) = Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(ground).padding(horizontal = 16.dp).heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
    SignIcon(Sign.SEARCH, paint.quiet, 20)
    Box(Modifier.weight(1f).padding(start = 12.dp), Alignment.CenterStart) {
        if (text.isEmpty()) Text(hint, color = paint.quiet, modifier = Modifier.clearAndSetSemantics {})
        BasicTextField(text, { change(it.take(40)) }, Modifier.fillMaxWidth().padding(vertical = 14.dp).semantics { contentDescription = label }, textStyle = TextStyle(color = paint.ink, fontFamily = Barlow, fontWeight = FontWeight.SemiBold, fontSize = 16.sp), singleLine = true, cursorBrush = SolidColor(paint.lamp))
    }
    if (text.isNotEmpty()) Box(Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button) { change("") }.semantics { contentDescription = "Clear" }, Alignment.Center) { SignIcon(Sign.REMOVE, paint.quiet, 14) }
}

private val signs = listOf(Sign.LAMP, Sign.CAMERA, Sign.PHOTOS, Sign.DOCTOR)
@Composable private fun TopicRow(t: Topic, way: Way) = RowItem(signs[Learn.shelves.indexOf(t.shelf).coerceIn(0, signs.size - 1)], t.title, t.line) { way.open(Page.TOPIC, t.id) }
@Composable private fun ModuleRow(m: ModuleInfo, way: Way) = RowItem(Sign.MODULES, m.name, m.line) { way.open(Page.MODULE, m.file) }

@Composable internal fun LearnPage(way: Way) = Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
    var text by rememberSaveable { mutableStateOf("") }
    Column(Modifier.widthIn(max = 620.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
        Headline("Help", way)
        Body("What Magic Lantern is, how to use it, and what to do if something goes wrong.", Modifier.padding(bottom = 14.dp))
        SearchField(text, "Focus, raw video, freeze", "Search in Help") { text = it }
        if (text.isNotBlank()) {
            val (topics, mods) = remember(text) { Learn.search(text) }
            if (topics.isEmpty() && mods.isEmpty()) Body("Nothing about that. Try another word.", Modifier.padding(4.dp, 16.dp))
            if (topics.isNotEmpty()) { Group("Pages"); Sheet { topics.forEachIndexed { i, t -> if (i > 0) Divider(); TopicRow(t, way) } } }
            if (mods.isNotEmpty()) { Group("Modules"); Sheet { mods.forEachIndexed { i, m -> if (i > 0) Divider(); ModuleRow(m, way) } } }
        } else {
            Group("If something goes wrong")
            Sheet {
                RowItem(Sign.DOCTOR, "It doesn't start", "The app looks for the reason") { way.open(Page.START) }; Divider()
                RowItem(Sign.CARD, "The camera doesn't see the card", "What to try, in order") { way.open(Page.HELP) }; Divider()
                RowItem(Sign.CAMERA, "Step by step in the camera", "Start it for the first time, format, turn it off again") { way.open(Page.COMPANION, "") }
            }
            for (shelf in Learn.shelves) {
                Group(shelf)
                Sheet {
                    Learn.topics.filter { it.shelf == shelf && it.id !in Learn.aside }.forEachIndexed { i, t -> if (i > 0) Divider(); TopicRow(t, way); if (t.id == "what") { Divider(); RowItem(Sign.HELP, "Is it safe?", "What changes in the camera, and the way back") { way.open(Page.SAFE) } } }
                    if (shelf == Learn.topic("peaking")?.shelf) { Divider(); RowItem(Sign.MODULES, "All modules", "${Learn.modules.size} extras, and what each one is good for") { way.open(Page.ALL) } }
                }
            }
        }
    }
}

@Composable internal fun AllModulesPage(way: Way) = Sub("All modules", way::back) {
    Body("Extras that you switch on when you need them. Which ones there are depends on the camera and the build.")
    What("How modules work", "modules", way)
    for ((g, l) in groups(Learn.modules) { it.file }) { Group(g); Sheet { l.forEachIndexed { i, m -> if (i > 0) Divider(); ModuleRow(m, way) } } }
}

/** A page of the knowledge base. */
@Composable internal fun TopicPage(way: Way, id: String) {
    val t = Learn.topic(id) ?: return LaunchedEffect(id) { way.back() }
    Sub(t.shelf, way::back, true) {
        Title(t.title, Modifier.semantics { heading() }, 32)
        Text(t.line, Modifier.padding(top = 4.dp, bottom = 12.dp), color = amber(), fontWeight = FontWeight.SemiBold)
        for (x in t.text) when {
            x.startsWith("# ") -> Text(x.drop(2), Modifier.padding(top = 18.dp, bottom = 4.dp).semantics { heading() }, color = paint.ink, fontWeight = FontWeight.Bold, fontSize = 19.sp, lineHeight = 25.sp)
            x.startsWith("! ") -> Box(Modifier.padding(top = 12.dp)) { Care("Take care", x.drop(2)) }
            x.startsWith("- ") -> Row(Modifier.padding(vertical = 5.dp)) { Box(Modifier.padding(start = 4.dp, top = 9.dp, end = 13.dp).size(6.dp).background(paint.lamp, CircleShape)); Reading(x.drop(2)) }
            Regex("^\\d+\\. ").containsMatchIn(x) -> Row(Modifier.padding(vertical = 7.dp)) {
                Box(Modifier.size(28.dp).background(paint.line, RoundedCornerShape(8.dp)), Alignment.Center) { Text(x.substringBefore('.'), color = paint.ink, fontWeight = FontWeight.Bold) }
                Reading(x.substringAfter(". "), Modifier.padding(start = 12.dp, top = 2.dp))
            }
            else -> Reading(x, Modifier.padding(vertical = 6.dp))
        }
        if (id == "nostart" || id == "freeze") { Spacer(Modifier.height(14.dp)); Sheet { RowItem(Sign.DOCTOR, "Let the app look", "Goes through everything that the card needs to start") { way.open(Page.START) } } }
        if (id == "modules") { Spacer(Modifier.height(14.dp)); Sheet { RowItem(Sign.MODULES, "All modules", "What each one is good for") { way.open(Page.ALL) } } }
        val see = t.see.mapNotNull { Learn.topic(it) }
        if (see.isNotEmpty()) { Group("Read on"); Sheet { see.forEachIndexed { i, x -> if (i > 0) Divider(); TopicRow(x, way) } } }
    }
}
@Composable private fun Reading(text: String, modifier: Modifier = Modifier) = Text(text, modifier, color = paint.ink, fontSize = 17.sp, lineHeight = 25.sp)

/** One module: what it does, and its switch. [about]: its file, and after an @ where it lies: [CARD], or a setup. */
@Composable internal fun ModulePage(s: UiState, a: Actions, way: Way, about: String) {
    val file = about.substringBefore('@'); val place = about.substringAfter('@', "")
    val m = Learn.module(file)
    val here = if (place == CARD) s.modules?.firstOrNull { it.name == file } else null
    val pack = s.packs?.firstOrNull { it.id == place }
    val busy = s.busy
    var sure by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<String?>(null) }
    // taken off the card, or the card was taken out
    var was by remember { mutableStateOf(here != null) }
    LaunchedEffect(here != null, busy == null) { if (here != null) was = true else if (was && busy == null) way.back() }
    // could be added to the card, or to a build
    val could = if (place == CARD) here == null && file in s.optional else false
    Sub(m?.name ?: file, way::back, foot = null) {
        Text(m?.line ?: "The app doesn't know this module", Modifier.padding(bottom = 10.dp), color = amber(), fontWeight = FontWeight.SemiBold)
        Reading(m?.more ?: "It came with the build, or somebody added it. The page you got it from says what it does.")
        if (here != null || pack != null) {
            Spacer(Modifier.height(16.dp))
            val lacks = here?.missing ?: pack?.unfit?.get(file)
            if (here?.fits == false || !lacks.isNullOrEmpty()) Care("It won't load", "This module asks for things that this Magic Lantern doesn't have. It was made for another build." + if (lacks.isNullOrEmpty()) "" else " Missing: ${lacks.take(4).joinToString()}${if (lacks.size > 4) " and ${lacks.size - 4} more" else ""}.")
            Sheet {
                if (here != null) Option("On this card", if (here.on) "Loads when the camera is switched on" else "Off. It takes none of the camera's memory", here.on, busy == null) { a.switchModule(file, it) }
                else if (pack != null && pack.bundle) Option("In “${pack.name}”", if (file in pack.on) "Switched on in this setup" else "In the setup, but off", file in pack.on, s.shelving == null) { a.moduleIn(pack.id, file, it) }
                else if (pack != null) Line("In this build", if (file in pack.on) "On" else "Off")
            }
            if (busy != null) Small(busy.title + if (busy.writing) ". Leave the card in" else "", Modifier.padding(4.dp, 8.dp).semantics { liveRegion = LiveRegionMode.Polite })
        }
        m?.care?.let { Spacer(Modifier.height(16.dp)); Care("Good to know", it) }
        if (file == "filmback" && place == CARD && (here != null || s.card?.report == true)) { Spacer(Modifier.height(16.dp)); Sheet { if (s.card?.filmback == true) { RowItem(Sign.FILM, "Films", "Add, sort, or make your own") { a.openFilms(); way.open(Page.FILMS) }; Divider() }; FilmReport(s, a) } }
        if (could) {
            val p = s.packs.orEmpty().filter { !it.bundle && s.updates(it) }.maxWithOrNull { x, y -> com.au12.mlm.core.Release.compare(x.release, y.release) }
            Spacer(Modifier.height(16.dp))
            if (p != null) { Sheet { RowItem(Sign.FILM, "Put it on the card", "${p.name} is on this phone. You see what changes first") { way.open(Page.BUILD, p.id) } }; Spacer(Modifier.height(16.dp)) }
            FetchFilmback(s, a, s.camera!!.id, "Not on this card. It can be added to its Magic Lantern")
        }
        Group("Details")
        Sheet { Line("File", "ML/modules/$file.mo"); here?.let { Line("Size", size(it.size)) }; m?.let { Line("Kind", it.group) } }
        if (here != null) {
            Spacer(Modifier.height(16.dp))
            Sheet { if (sure) Sure("Take $file.mo off the card? The build on this phone keeps it.", "Remove", press = { sure = false; a.removeModule(file) }) { sure = false } else RowItem(Sign.REMOVE, "Take it off the card", "Switching it off is enough in most cases", danger = true, end = Sign.DOWN) { sure = true } }
        }
        val kept = s.kept.filter { it.module == file }
        if (place == CARD && (here != null && s.card?.sound == true || kept.isNotEmpty())) {
            val v = if (here != null) asked(s, file) { a.version(file) } else null
            Group("Versions")
            Sheet {
                if (v != null && v.size > 0) { VersionLines("On the card", v, null); Divider(16) }
                for (k in kept) {
                    if (open == k.id) Column(Modifier.padding(bottom = 14.dp)) {
                        VersionLines("From before, kept ${day(k.time)}", Version(k.size, k.sum, k.line), null)
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) { Outline("Delete", Modifier.weight(1f)) { open = null; a.dropKept(k.id) }; Big("Put it back", Modifier.weight(1.4f), enabled = busy == null && s.card?.sound == true) { open = null; a.putBack(k.id) } }
                    } else RowItem(Sign.UNDO, k.line.ifEmpty { exact(k.size) }, "From before, kept ${day(k.time)}", end = Sign.DOWN) { open = k.id }
                    Divider()
                }
                RowItem(Sign.FILE, "Replace it with a file", "A newer $file.mo, for example. You see both versions first") { if (busy == null) a.file(CARD) }
            }
        }
        What("How modules work", "modules", way, Modifier.padding(top = 10.dp))
        mapOf("dual_iso" to "dualiso", "ettr" to "ettr", "mlv_lite" to "rawvideo", "mlv_rec" to "rawvideo", "mlv_snd" to "rawvideo", "adv_int" to "timelapse", "deflick" to "timelapse", "filmback" to "film")[file]?.let { id -> Learn.topic(id)?.let { What("Read “${it.title}”", id, way) } }
    }
}
