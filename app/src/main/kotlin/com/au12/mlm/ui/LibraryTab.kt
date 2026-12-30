package com.au12.mlm.ui

import androidx.compose.animation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.au12.mlm.*
import androidx.compose.foundation.horizontalScroll
import com.au12.mlm.core.CameraModel
import com.au12.mlm.core.Cameras
import com.au12.mlm.core.Pack

/** In one line, what a build or a bundle is. */
internal fun about(p: Pack) = listOf(if (p.version != null && !p.name.contains(p.version!!)) p.version!! else "", modules(p), if (p.bundle && p.own.isNotEmpty()) count(p.own.size, "file") + " of your own" else "").filter { it.isNotEmpty() }.joinToString(", ").ifEmpty { "Firmware ${p.firmware ?: "not known"}" }

@Composable internal fun LibraryPage(s: UiState, a: Actions, way: Way) = Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
    // the app's own are shown to whoever has their camera
    val all = s.packs.orEmpty().filter { !it.builtIn } + s.fits(s.chosen?.id).filter { it.builtIn }
    val cameras = (Cameras.all + Cameras.OTHER).filter { c -> all.any { it.camera == c.id } }
    var only by rememberSaveable { mutableStateOf("") }
    val shown = if (cameras.none { it.id == only }) all else all.filter { it.camera == only }
    var saving by remember { mutableStateOf(false) }
    Column(Modifier.widthIn(max = 620.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
        Title("Library", Modifier.padding(top = 16.dp, bottom = 4.dp).semantics { heading() }, 28)
        Body(if (s.packs == null) "Looking at what is there" else s.shelving ?: "What can go on a card. It stays on this phone.", Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        if (cameras.size > 1) Row(Modifier.padding(top = 12.dp).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
            Pick("All", cameras.none { it.id == only }) { only = "" }
            for (c in cameras) Pick(if (c === Cameras.OTHER) "Other" else c.name.removePrefix("EOS "), only == c.id) { only = c.id }
        }
        @Composable fun row(p: Pack) = RowItem(if (p.bundle) Sign.BUNDLE else Sign.LAMP, p.name, listOf(name(p.camera), if (s.card?.installed?.id == p.id) "on this card" else about(p)).joinToString(", "), if (s.card?.installed?.id == p.id) paint.good else null) { way.open(if (p.bundle) Page.BUNDLE else Page.BUILD, p.id) }
        Group("Bundles")
        val own = shown.filter { it.bundle }
        if (own.isEmpty()) Sheet { Column(Modifier.padding(16.dp)) { Strong("None yet"); Small("A bundle is a build with your own choice of modules and files. Open a build and make one from it.", Modifier.padding(top = 2.dp)) } }
        else Sheet { own.forEachIndexed { i, p -> if (i > 0) Divider(); row(p) } }
        Group("Builds")
        Sheet {
            val builds = shown.filter { !it.bundle }
            builds.forEachIndexed { i, p -> if (i > 0) Divider(); row(p) }
            if (builds.isEmpty()) Small(if (s.packs == null) "One moment" else "None yet. Get one below.", Modifier.padding(16.dp))
        }
        What("What are builds and bundles?", "builds", way, Modifier.padding(top = 6.dp))
        if (s.filmy) {
            Group("Films for Filmback")
            Sheet { RowItem(Sign.FILM, "Films", "What is on the card, and what could be") { a.openFilms(); way.open(Page.FILMS) }; Divider(); RowItem(Sign.PEN, "Film creator", "Make a film of your own, try it on your photos") { a.develop(null); way.open(Page.LAB) } }
        }
        Group("Add")
        Sheet {
            RowItem(Sign.OUT, "Get a build", "From the makers' page, for your camera") { way.open(Page.GET) }; Divider()
            RowItem(Sign.ADD, "Add a file", "Build or bundle as a zip, or a module (.mo)") { a.file(null) }
            if (s.card?.installed != null) { Divider(); if (saving) SaveCard(s, a) { saving = false } else RowItem(Sign.CARD, "Save what is on the card", s.card.installed.name + ", as a bundle", end = Sign.DOWN) { saving = true } }
        }
    }
}

private enum class Ask { NAME, COPY, SHARE, DELETE }

/** One build or one bundle, and everything that can be done with it. Only a bundle can be changed. */
@Composable internal fun PackPage(s: UiState, a: Actions, way: Way, id: String) {
    val p = s.packs?.firstOrNull { it.id == id }
    if (p == null) { LaunchedEffect(s.packs == null) { if (s.packs != null) way.back() }; return }
    var ask by remember(id) { mutableStateOf<Ask?>(null) }
    var gone by remember(id) { mutableStateOf<String?>(null) }
    var settings by rememberSaveable(id) { mutableStateOf(false) }
    val idle = s.shelving == null
    val c = s.card
    val ready = c?.readable == true && !c.incomplete && !c.needsSearch && s.busy == null && c.findings.none { it.id == "other" }
    val build = s.packs.firstOrNull { it.id == p.base }
    Sub(p.name, way::back, foot = {
        if (!ready) Small(if (c == null) "To put it on a card, connect one and check it first." else "This card has to be repaired first.", Modifier.padding(bottom = 10.dp))
        Big(if (c?.installed?.id == p.id) "Compare with the card" else "Put it on the card", Modifier.fillMaxWidth(), enabled = ready && idle) { a.pick(p.id); way.tab(Tab.CARD, Page.FIX) }
    }) {
        Sheet {
            Line("Camera", name(p.camera)); Line("Firmware", p.firmware ?: "Not known")
            if (p.bundle) Line("Build", build?.name ?: "Its own") else p.version?.let { Line("Version", it) }
            Line("Size", size(p.bytes)); if (p.builtIn) Line("Comes from", "This app")
        }
        Spacer(Modifier.height(16.dp))
        Sheet {
            if (ask == Ask.COPY) Naming(if (p.bundle) "${p.name} 2" else "My ${p.name}".take(60), "Make it", { ask = null; a.bundle(p.id, it) }) { ask = null }
            else RowItem(Sign.BUNDLE, if (p.bundle) "Copy it" else "Make a bundle from it", if (p.bundle) "To try something, and keep this one" else "With your own choice of modules and files", end = Sign.DOWN) { if (idle) ask = Ask.COPY }
            Divider()
            if (ask == Ask.SHARE) Column(Modifier.padding(vertical = 6.dp)) {
                if (p.own.keys.any { it.startsWith("ML/SETTINGS/", true) }) { Option("With its settings", "They fit the same camera only", settings) { settings = it }; Divider(16) }
                RowItem(Sign.SHARE, "To another app", "Mail, messages, cloud") { ask = null; a.share(p.id, settings, false) }; Divider()
                RowItem(Sign.FILE, "Into a file", "You choose where on the phone") { ask = null; a.share(p.id, settings, true) }
            } else RowItem(Sign.SHARE, "Share it", if (p.bundle) "As a zip with the build in it. Opens in this app" else "The zip as it came", end = Sign.DOWN) { if (idle) ask = Ask.SHARE }
            if (!p.builtIn) {
                Divider()
                if (ask == Ask.NAME) Naming(p.name, "Rename", { ask = null; a.rename(p.id, it) }) { ask = null } else RowItem(Sign.PEN, "Rename it", "Only here, not on the card", end = Sign.DOWN) { if (idle) ask = Ask.NAME }
                Divider()
                val lean = s.packs.filter { it.base == p.id }
                if (ask == Ask.DELETE) Sure(if (lean.isEmpty()) "Delete it from this phone? Cards that have it stay as they are." else "${if (lean.size == 1) "A bundle is" else "${lean.size} bundles are"} made of this build and would be deleted, too: ${lean.joinToString { it.name }}. Cards stay as they are.", if (lean.isEmpty()) "Delete" else "Delete all", press = { ask = null; a.delete(p.id) }) { ask = null }
                else RowItem(Sign.REMOVE, "Delete it", "From this phone, not from a card", danger = true, end = Sign.DOWN) { if (idle) ask = Ask.DELETE }
            }
        }
        if (p.modules.isNotEmpty()) {
            Group("Modules, ${p.on.size} of ${p.modules.size} on")
            if (p.unfit.isNotEmpty()) Care(if (p.unfit.size == 1) "One module won't load" else "${p.unfit.size} modules won't load", p.unfit.keys.joinToString { plain(it) } + (if (p.unfit.size == 1) " asks" else " ask") + " for things that this build doesn't have. ${if (p.unfit.size == 1) "It was" else "They were"} made for another one.")
            Sheet {
                p.modules.sortedBy { plain(it).lowercase() }.forEachIndexed { i, m ->
                    if (i > 0) Divider(16)
                    ModuleLine(m, if (m in p.unfit) "Doesn't fit this build" else null, { way.open(Page.MODULE, "$m@${p.id}") }) {
                        if (p.bundle) Switch(m in p.on, plain(m), idle) { a.moduleIn(p.id, m, it) } else Row(verticalAlignment = Alignment.CenterVertically) { if (m in p.on) Small("On", Modifier.padding(end = 8.dp), paint.good); SignIcon(Sign.NEXT, paint.quiet, 16) }
                    }
                }
            }
            if (!p.bundle) Small("A build stays as its makers have zipped it. Make a bundle to choose modules before they are on a card.", Modifier.padding(4.dp, 10.dp))
        }
        if (p.extras.isNotEmpty()) {
            Group("Optional")
            Sheet { p.extras.forEachIndexed { i, m -> if (i > 0) Divider(16); ModuleLine(m, null, { way.open(Page.MODULE, "$m@${p.id}") }) { if (p.bundle) Switch(false, plain(m), idle) { a.moduleIn(p.id, m, true) } else SignIcon(Sign.NEXT, paint.quiet, 16) } } }
        }
        if (p.bundle) {
            Group("Your own files")
            Sheet {
                p.own.entries.forEach { (f, n) ->
                    if (gone == f) Sure("Take $f out of this bundle?", "Take out", press = { gone = null; a.dropFile(p.id, f) }) { gone = null }
                    else RowItem(Sign.FILE, f.substringAfterLast('/'), "${f.substringBeforeLast('/', "").ifEmpty { "The card's first folder" }}, ${size(n)}", end = Sign.REMOVE) { gone = f }
                    Divider()
                }
                RowItem(Sign.ADD, "Add files", "Modules, scripts, cropmarks, fonts, films") { if (idle) a.file(p.id) }
            }
        }
    }
}

/** A file came from outside. It was looked at, and nothing is kept before somebody says so. */
@Composable internal fun ArrivalPage(s: UiState, a: Actions, way: Way) {
    val x = s.arrival ?: return
    val idle = s.shelving == null
    var cam by remember(x) { mutableStateOf<CameraModel?>(null) }
    var pick by remember(x) { mutableStateOf<String?>(null) }
    // what is on the card now, if it is a module that is there already
    val there = if (x.kind == Arrival.Kind.MODULE && s.disk != null) asked(s, x) { a.version(x.name) } else null
    val has = there != null && there.size > 0; val same = has && there!!.sum == x.version?.sum && there.size == x.version.size
    val title = when (x.kind) { Arrival.Kind.BUILD -> if (x.have) "Already in the library" else "A build"; Arrival.Kind.BUNDLE -> if (x.have) "Already in the library" else "A bundle"; Arrival.Kind.MODULE -> "A module"; Arrival.Kind.NO -> "This can't be used" }
    val swaps = has && pick == CARD
    val onCard = s.card?.lantern == true && s.card.sound && s.card.installed?.modules != 0
    Sub(title, a::discard, foot = {
        when (x.kind) {
            Arrival.Kind.BUILD -> if (x.have) Big("OK", Modifier.fillMaxWidth()) { a.discard() } else Big(s.shelving ?: "Keep it in the library", Modifier.fillMaxWidth(), enabled = idle && (x.pack != null || cam != null)) { a.keep(cam) }
            Arrival.Kind.BUNDLE -> if (x.have) Big("OK", Modifier.fillMaxWidth()) { a.discard() } else Big(s.shelving ?: "Keep it in the library", Modifier.fillMaxWidth(), enabled = idle) { a.keep() }
            Arrival.Kind.MODULE -> Big(s.shelving ?: if (swaps) "Replace it on the card" else "Add it", Modifier.fillMaxWidth(), enabled = idle && pick != null && !(swaps && same)) { a.keep(null, pick) }
            Arrival.Kind.NO -> Big("Choose another file", Modifier.fillMaxWidth()) { a.discard(); a.file(null) }
        }
        if (!x.have) Quiet(if (x.kind == Arrival.Kind.NO) "Close" else "Don't keep it", Modifier.fillMaxWidth()) { a.discard() }
    }) {
        Text(if (x.kind == Arrival.Kind.MODULE) plain(x.name) else x.name, Modifier.padding(bottom = 14.dp).semantics { heading() }, color = paint.ink, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, lineHeight = 25.sp)
        when (x.kind) {
            Arrival.Kind.BUILD -> {
                val p = x.pack
                if (p != null) {
                    Sheet { Line("Camera", name(p.camera), true); Line("Firmware", p.firmware ?: "Not known", if (p.firmware == null) false else null); p.version?.let { Line("Version", it) }; Line("Modules", "${x.modules}"); Line("Size", size(p.bytes)) }
                    Body("The zip is whole. Magic Lantern starts only if the camera has this firmware, so check it in the camera's MENU.", Modifier.padding(4.dp, 14.dp))
                    if (s.named != null && s.card != null && s.camera?.id != p.camera) Care("Not for this card's camera", "The card in the reader is for ${the(s.camera)}.")
                } else {
                    Care("For which camera?", "Neither the zip nor its name says it. If yours isn't on the list, take Other camera. The wrong build doesn't start and can freeze a camera, so look it up where you got it.")
                    CameraField(cam, start = true) { cam = it }
                }
            }
            Arrival.Kind.BUNDLE -> {
                Sheet { Line("Camera", name(x.camera), Cameras.byId(x.camera) != null); x.build?.let { Line("Build", it) }; if (x.modules > 0) Line("Modules", "${x.modules}") }
                Spacer(Modifier.height(14.dp))
                if (s.named != null && s.card != null && x.camera != null && s.camera?.id != x.camera) Care("Not for this card's camera", "The card in the reader is for ${the(s.camera)}.")
                Body("Somebody's choice of modules and files, with the build they belong to. Look at it in the library before it goes on a card.")
            }
            Arrival.Kind.MODULE -> {
                Body("${below(x.name).ifEmpty { "${x.name}.mo" }.trimEnd('.')}. A module only works with the Magic Lantern that it was made for.", Modifier.padding(bottom = 6.dp))
                val into = s.packs.orEmpty().filter { it.bundle }
                if (has) {
                    Group("Two versions")
                    Sheet { VersionLines("On the card now", there!!, if (there.on) "Switched on" else "Switched off"); Divider(16); VersionLines("The new file", x.version!!, if (same) "The very same file" else null) }
                    Small(if (same) "There is nothing to replace." else "The one from the card is kept on this phone. You can put it back from the module's page.", Modifier.padding(4.dp, 10.dp))
                }
                LaunchedEffect(onCard) { if (onCard && pick == null) pick = CARD }
                if (s.disk != null && s.card == null) { Spacer(Modifier.height(8.dp)); Sheet { RowItem(Sign.CARD, "Check the card", "Then the module can go straight onto it") { a.check() } } }
                Group("Where to")
                if (!onCard && into.isEmpty()) Body("There is no bundle yet, and no card with Magic Lantern in the reader. Make a bundle from a build first, or check a card.")
                else Sheet {
                    if (onCard) Choice("On the card in the reader", s.card?.installed?.name ?: "", pick == CARD) { pick = CARD }
                    into.forEachIndexed { i, b -> if (i > 0 || onCard) Divider(56); Choice(b.name, "Bundle for ${the(Cameras.byId(b.camera))}", pick == b.id) { pick = b.id } }
                }
            }
            Arrival.Kind.NO -> Body(x.why.orEmpty().trimEnd('.') + ".")
        }
    }
}
