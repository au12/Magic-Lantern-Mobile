package com.au12.mlm.ui

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.au12.mlm.*
import com.au12.mlm.core.*
import com.au12.mlm.core.CameraModel

private fun Guide.to(s: Guide.Stop) = copy(at = s)
private fun Guide.next() = copy(at = stops.getOrElse(stops.indexOf(at) + 1) { at })
private fun Guide.back() = copy(at = stops.getOrElse(stops.indexOf(at) - 1) { at })

/** From a camera to Magic Lantern's menu on its screen, one step on a page. */
@Composable internal fun GuidePage(s: UiState, a: Actions, way: Way) {
    val g = s.guide ?: return LaunchedEffect(Unit) { way.back() }
    val back = { if (g.at == Guide.Stop.CAMERA) way.tab(Tab.CARD) else { if (g.at == Guide.Stop.PLAN) a.unplan(); a.guide(g.back()) } }
    key(g.at) { when (g.at) {
        Guide.Stop.CAMERA -> Camera(g, s, a, back)
        Guide.Stop.FIRMWARE -> Firmware(g, a, way, back)
        Guide.Stop.BUILD -> Build(g, s, a, way, back)
        Guide.Stop.CARD -> Card(g, s, a, way, back)
        Guide.Stop.SCRIPT -> Script(g, s, a, way, back)
        Guide.Stop.PLAN -> { LaunchedEffect(s.pick, s.card == null, s.busy == null) { if (s.card != null && s.busy == null && s.pick == null && s.done == null && !s.justSet && g.pack != null && s.trouble == null) a.pick(g.pack) }; if (s.disk == null) Card(g, s, a, way, back) else PlanPage(s, a, way, back) { Marks(g) } }
        Guide.Stop.START -> Begin(g, s, a, way, back)
    } }
}

/** Where on the way somebody is, in a line of marks and in words. */
@Composable private fun Marks(g: Guide) = Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
    Row(Modifier.fillMaxWidth().clearAndSetSemantics {}, Arrangement.spacedBy(5.dp)) { g.stops.forEach { x -> Box(Modifier.weight(1f).height(5.dp).background(if (x.ordinal <= g.at.ordinal) paint.lamp else paint.line, CircleShape)) } }
    Small("Step ${g.number} of ${g.stops.size}", Modifier.padding(top = 8.dp))
}
@Composable private fun Stop(g: Guide, title: String, back: () -> Unit, foot: (@Composable ColumnScope.() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) = Sub("Set up a card", back, calm = true, foot = foot) {
    Marks(g); Title(title, Modifier.padding(bottom = 6.dp).semantics { heading() }, 28); content()
}

@Composable private fun Camera(g: Guide, s: UiState, a: Actions, back: () -> Unit) {
    val c = Cameras.byId(g.camera); val open = rememberSaveable { mutableStateOf(c == null) }
    Stop(g, "Which camera is it for?", back, { Big("Continue", Modifier.fillMaxWidth(), enabled = c != null && g.ran != null) { a.guide(g.next()) }; if (c != null && g.ran == null) Small("Choose one of the three answers first.", Modifier.padding(top = 8.dp)) }) {
        Body("Magic Lantern is made for each camera by itself. The name is on the front or on the bottom.", Modifier.padding(bottom = 12.dp))
        CameraField(c, Cameras.byExif(s.card?.model), open = open) { a.camera(it); a.guide(g.copy(camera = it.id, pack = g.pack?.takeIf { _ -> it.id == g.camera }, firmware = null)) }
        if (c == null) return@Stop
        if (c.stage == CameraModel.Stage.EARLY) Box(Modifier.padding(top = 10.dp)) { Care("Test builds only", "Magic Lantern's team has no finished build for ${the(c)}. Some people work on one. Use it only if you trust who made it.") }
        Group("Has Magic Lantern run in this camera before?")
        Sheet {
            for ((i, x) in listOf(Triple(Guide.Ran.YES, "Yes", "Then its boot flag is on, and the card is all it needs"), Triple(Guide.Ran.NO, "No", "The boot flag is turned on once, at the end"), Triple(Guide.Ran.UNSURE, "I don't know", "We try the card first, and go on from there")).withIndex()) { if (i > 0) Divider(56); Choice(x.second, x.third, g.ran == x.first) { a.guide(g.copy(ran = x.first)); a.ran(c, x.first == Guide.Ran.YES) } }
        }
        Explain("What is the boot flag?", "A small setting inside the camera that lets it start a program from a card. Without it, the camera ignores Magic Lantern.\nIt is turned on once, by Magic Lantern's own installer${if (c.id == "R") " or by a script that the camera runs" else ""}, and never by this app. It can be turned off again the same way.")
        Group("What you need")
        Sheet {
            Now(Sign.CARD, if (c.medium == Medium.CF) "A CompactFlash card" else "A memory card", if (c.small || c.unsure) "${if (c.id == "5D") "4 GB or more, formatted" else "One that was formatted"} in this camera. It ${if (c.small) "doesn't know" else "may not know"} the format that others use for large cards" else if (c.id == "R") "If it is larger than 32 GB, a second card of 32 GB or less as well, for the boot flag" else "Any size that the camera takes. One with photos on it is fine"); Divider(62)
            Now(Sign.PLUG, "A card reader for this phone", if (s.possible) "One that plugs into its USB port" else "This phone can't use one. Another phone or a tablet can"); Divider(62)
            Now(Sign.CAMERA, "The camera, with a full battery", "In the last step you do something in its menu")
        }
    }
}

@Composable private fun Firmware(g: Guide, a: Actions, way: Way, back: () -> Unit) {
    val c = Cameras.byId(g.camera); val other = g.firmware == "other"
    Stop(g, "Which firmware does it have?", back, { Big("Continue", Modifier.fillMaxWidth(), enabled = c?.firmware.isNullOrEmpty() || g.firmware != null && !other) { a.guide(g.next()) } }) {
        Body("Firmware is Canon's own program inside the camera. A build only starts with the version that it is made for.", Modifier.padding(bottom = 14.dp))
        Steps(InCamera.steps(InCamera.Part.FIRMWARE, c))
        if (c?.firmware.isNullOrEmpty()) { Small("Write the number down. The page of your build says which one it needs.", Modifier.padding(4.dp, 12.dp)); return@Stop }
        Group("What does your camera say?")
        Sheet { for (f in c!!.firmware) { Choice(f, if (c.firmware.size > 1) "There is a build for it" else "That is the right one", g.firmware == f) { a.guide(g.copy(firmware = f)) }; Divider(56) }; Choice("Something else", "", other) { a.guide(g.copy(firmware = "other")) } }
        if (other) {
            Spacer(Modifier.height(12.dp)); Seen { Care("Magic Lantern won't start with it", "Its number has to be ${c!!.firmware.joinToString(" or ")}. If yours is lower, Canon's own update brings it up, as long as Canon offers that very version. If it is higher, look on Magic Lantern's forum first: going back is not possible with every camera." + if (c.id == "5D3") " The 5D Mark III goes back from 1.3.1 to 1.3.5 with Canon's EOS Utility on a computer. From 1.3.6 on that is refused, too, and Magic Lantern's wiki has another way." else "") }
            Sheet { RowItem(Sign.OUT, "Magic Lantern's forum", "In the browser", end = Sign.OUT) { a.link("https://www.magiclantern.fm/forum/") } }
        }
        What("Why does it have to match?", "firmware", way)
    }
}

@Composable private fun Build(g: Guide, s: UiState, a: Actions, way: Way, back: () -> Unit) {
    val c = Cameras.byId(g.camera); val l = s.fits(g.camera).sortedBy { it.bundle }
    val p = l.firstOrNull { it.id == g.pack }
    val wrong = p?.firmware != null && g.firmware != null && p.firmware != g.firmware
    Stop(g, "Get the build", back, { Big("Continue", Modifier.fillMaxWidth(), enabled = p != null && !wrong && s.fetching == null) { a.guide(g.next()) } }) {
        Body("A build is one version of Magic Lantern, as a zip file. This app has none inside. It takes them only from the people who make them.", Modifier.padding(bottom = 12.dp))
        if (l.isNotEmpty()) {
            Group("On this phone")
            Sheet { l.forEachIndexed { i, x -> if (i > 0) Divider(56); Choice(x.name, listOf(about(x), x.firmware?.let { "firmware $it" } ?: "").filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.joinToString(", "), x.id == g.pack) { a.guide(g.copy(pack = x.id)) } } }
            if (wrong) { Spacer(Modifier.height(10.dp)); Care("Made for another firmware", "This build is for ${p!!.firmware}, and your camera has ${g.firmware}. Get the other one.") }
        }
        if (c?.id == "5D" && g.ran != Guide.Ran.YES && !s.installer && p?.fir != true) { Spacer(Modifier.height(14.dp)); Installer(a) }
        // better known now than with the card in the camera
        if (p != null && c != null && c.id != "5D" && c.id != "R" && g.ran != Guide.Ran.YES && !installs(c, p)) { Spacer(Modifier.height(12.dp)); Uninstalled(a, c) }
        if (l.isEmpty() || p == null) { Group(if (l.isEmpty()) "From its makers" else "Another one"); Sources(s, a, way, c, g.firmware, l.isEmpty()) }
        else Explain("Get another one", "The newest build is the best choice in most cases.") { Spacer(Modifier.height(10.dp)); Sources(s, a, way, c, g.firmware) }
    }
}

/** Where builds for [c] come from: in the app if that is possible, through the browser if not. */
@Composable internal fun Sources(s: UiState, a: Actions, way: Way, c: CameraModel?, firmware: String? = null, /** Nothing is there yet, so this is the next thing to do. */ first: Boolean = false) {
    if (c?.id in FILMY) {
        FetchFilmback(s, a, c!!.id, if (c.id == "R") "Magic Lantern for the EOS R with Filmback, a module that develops film rolls in the camera and can be switched off. This Magic Lantern is an unofficial port by riz, version 5.130" else "Starts by itself on this camera: film rolls, developed in the camera")
        Spacer(Modifier.height(12.dp))
        Sheet { RowItem(Sign.OUT, "In the browser instead", "GitHub. Take the zip under Assets, not the source code", end = Sign.OUT) { a.link("https://github.com/au12/Filmback-${if (c.id == "5D") "5DC" else "EOSR"}/releases/latest") }; Divider(); RowItem(Sign.ADD, "I have the zip", "On this phone, as it was downloaded") { a.file(null) } }
        return
    }
    Loading(s, a)
    val page = c?.page != null
    if (first && page && s.fetching == null) { Big("Open Magic Lantern's page", Modifier.fillMaxWidth()) { way.open(Page.WEB, c!!.id) }; Small("It opens in this app. Tap the newest build there, and the app takes the file.", Modifier.padding(4.dp, 8.dp)); Group("Other ways") }
    Sheet {
        if (page) {
            if (!first) { RowItem(Sign.LAMP, "Magic Lantern's own page", "Opens here. Tap the newest build, and the app takes the file") { way.open(Page.WEB, c!!.id) }; Divider() }
            RowItem(Sign.OUT, "The same page in the browser", "Download the zip there, then come back", end = Sign.OUT) { a.link(c!!.page!!) }; Divider()
        } else { RowItem(Sign.OUT, "Magic Lantern's forum", "It has a section for each camera that somebody works on", end = Sign.OUT) { a.link("https://www.magiclantern.fm/forum/") }; Divider() }
        RowItem(Sign.ADD, "I have the zip", "On this phone, as it was downloaded. Sharing it with this app does the same") { a.file(null) }
    }
    if ((c?.firmware?.size ?: 0) > 1) Small("There are builds for firmware ${c!!.firmware.joinToString(" and for ")}. ${if (firmware != null && firmware in c.firmware) "Yours is $firmware." else "Take the one for your camera."}", Modifier.padding(4.dp, 10.dp))
    Explain("Which file is the right one?", (if (c != null && c !== Cameras.OTHER && c.firmware.isNotEmpty()) "The newest one with ${c.firmware.joinToString(" or ") { "${c.id}.${(firmware ?: it).filter(Char::isDigit)}" }} in its name." else "The newest one for your camera, with its name and firmware in the file name.") + " An example for the EOS 6D: magiclantern.2025-06-20.6D.116.zip. For some cameras there are only older ones, with “Nightly” in the name, which means that they were built automatically.\nLeave the zip as it is. The app looks whether it is whole and which camera it is for.")
}
/** A download from Magic Lantern's page, and why it came to nothing. */
@Composable private fun Loading(s: UiState, a: Actions) {
    val f = s.fetching
    if (f != null) Sheet(Modifier.padding(bottom = 12.dp)) { Column(Modifier.padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite }) { Strong(f.version ?: "Downloading"); Spacer(Modifier.height(10.dp)); Bar(if (f.size > 0) f.got.toFloat() / f.size else 0f); Small(if (f.size > 0 && f.got >= f.size) "Looking at the file" else if (f.size > 0) "${size(f.got)} of ${size(f.size)}" else size(f.got), Modifier.padding(vertical = 10.dp)); Outline("Stop", Modifier.fillMaxWidth()) { a.stopFetch() } } }
    else if (s.unfetched != null) Care("Nothing was downloaded", s.unfetched.trimEnd('.') + ". Try it in the browser.")
}

/** Magic Lantern's page of builds for one camera. A tap on a zip there brings it into the app. */
@SuppressLint("SetJavaScriptEnabled")
@Composable internal fun WebPage(s: UiState, a: Actions, way: Way, id: String) {
    val link = Cameras.byId(id)?.page ?: return LaunchedEffect(Unit) { way.back() }
    var web by remember { mutableStateOf<WebView?>(null) }
    var life by remember { mutableIntStateOf(0) }
    var where by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Top("Get the build", { if (web?.canGoBack() == true) web?.goBack() else way.back() }, 900, true) { Quiet("Browser", color = amber()) { a.link(link) } }
        Column(Modifier.widthIn(max = 620.dp).padding(horizontal = 20.dp)) {
            Loading(s, a)
            if (s.fetching == null) Small((Cameras.byId(id)?.firmware.orEmpty().let { f -> if (f.isEmpty()) "Tap the newest build." else "Tap the newest build with ${f.joinToString(" or ") { "$id.${it.filter(Char::isDigit)}" }} in its name." } + " The app takes the file and looks at it.") + if (where.isNotEmpty()) " You are on $where." else "", Modifier.padding(bottom = 10.dp))
        }
        key(life) { AndroidView(factory = { c -> WebView(c).apply {
            settings.apply { javaScriptEnabled = true; domStorageEnabled = true; allowFileAccess = false; allowContentAccess = false; setSupportMultipleWindows(false); builtInZoomControls = true; displayZoomControls = false }
            webViewClient = object : WebViewClient() {
                // only Magic Lantern's own pages open in here
                override fun shouldOverrideUrlLoading(v: WebView, q: WebResourceRequest): Boolean = if (!q.isForMainFrame || Fetch.fine(q.url.toString())) false else { a.link(q.url.toString()); true }
                override fun onPageFinished(v: WebView, url: String?) { where = android.net.Uri.parse(url.orEmpty()).host.orEmpty() }
                override fun onRenderProcessGone(v: WebView, d: android.webkit.RenderProcessGoneDetail): Boolean { web = null; life++; return true }
            }
            setDownloadListener { url, agent, disposition, type, _ -> a.download(url, URLUtil.guessFileName(url, disposition, type).let { n -> if (n.endsWith(".zip", true)) n else android.net.Uri.parse(url).lastPathSegment ?: n }, agent, CookieManager.getInstance().getCookie(url)) }
            web = this; loadUrl(link)
        } }, modifier = Modifier.fillMaxWidth().weight(1f), onRelease = { web = null; it.stopLoading(); it.destroy() }) }
    }
}

@Composable private fun Card(g: Guide, s: UiState, a: Actions, way: Way, back: () -> Unit) {
    val c = Cameras.byId(g.camera); val i = s.card; val r = s.roll
    val safe = r?.safe == true; val none = r?.shots.isNullOrEmpty()
    // larger cards are in exFAT, and older cameras can't read that
    val large = i != null && i.readable && i.kind == "exFAT"; val unread = large && c?.small == true
    val erase = "Copy your photos first: formatting erases them. Then format it in this camera, or use another card."
    val fine = i?.readable == true && !unread && i.findings.isEmpty() && !i.locked && i.strangers.isEmpty()
    Stop(g, if (i == null) "Put the card in" else if (fine && i.hidden) "This card can't be read completely" else if (fine && large && c?.unsure == true) "One question about this card" else if (fine) "This card is fine as it is" else "Something about this card", back, {
        val go = fine && s.busy == null && !s.unfinished
        if (i?.hidden == true) { Big("Look for more photos", Modifier.fillMaxWidth()) { way.open(Page.RECOVER) }; Quiet("Go on all the same", Modifier.fillMaxWidth(), paint.quiet) { if (go) a.guide(g.next()) } }
        else Big("Continue", Modifier.fillMaxWidth(), enabled = go) { a.guide(g.next()) }
    }) {
        if (i == null) {
            if (s.unfinished) { Care("A write was interrupted", "Finish that first, on the card's page."); Quiet("Go there", color = amber()) { way.tab(Tab.CARD) }; return@Stop }
            Body(if (s.trouble != null) s.trouble.trimEnd('.') + ". Try the contacts, or another reader." else if (s.disk != null) "Looking at it. It is only read." else "The one that is meant for the camera. The app only looks at it. Nothing is written before you have seen the plan.", Modifier.padding(bottom = 14.dp))
            if (s.disk == null) { Reader(s); if (s.reader == ReaderState.REFUSED || s.reader == ReaderState.STUCK) Big(if (s.reader == ReaderState.REFUSED) "Allow the reader" else "Try the reader again", Modifier.fillMaxWidth().padding(top = 12.dp)) { a.allowReader() } }
            else if (s.trouble != null) Outline("Try again", Modifier.fillMaxWidth()) { a.look() }
            return@Stop
        }
        if (fine) Body("Magic Lantern goes beside what is on it. You don't have to format it, and photos stay.", Modifier.padding(bottom = 12.dp))
        if (i.locked) Care("The card is locked", "Take it out, move the small switch on its side up, and put it back in.", true)
        if (!i.readable) Care("The camera can't use it like this", "Format it in the camera. If there are photos on it that you need, go to the card's page first and recover them.", true)
        if (unread) Care("${the(c).replaceFirstChar { it.uppercase() }} can't read this card", "It is in the format exFAT, which this camera doesn't know. $erase", true)
        else if (large && c?.unsure == true) Care("Can ${the(c)} read this card?", "It is in the format exFAT. If the camera shows the photos on it in playback, go on. If not: ${erase.replaceFirstChar { it.lowercase() }}")
        Strangers(i)
        Sheet {
            Line("Card", "${size(i.bytes)}${if (i.readable) ", ${i.kind}" else ""}"); if (i.readable) Line("Free", size(i.free))
            if (!none) Line("Photos and clips", if (safe) "${r!!.shots.size}, all on this phone" else "${r!!.shots.size}, ${r.new.size} not on this phone", safe)
            if (i.lantern) Line("On it now", build(s))
        }
        if (i.hidden) Small("A part of its folders can't be read. There may be more photos on it than the app can see.", Modifier.padding(4.dp, 10.dp), paint.care)
        if (i.lantern) Small("The new one takes its place. The app keeps the old one on the phone first, with its settings.", Modifier.padding(4.dp, 10.dp))
        if (r != null && r.new.isNotEmpty()) { Group("Before you go on"); Sheet { RowItem(Sign.PHOTOS, "Copy the photos to the phone", if (fine) "Not needed, but the best time for it: ${Roll.count(r.new)}" else "${Roll.count(r.new)} ${if (r.new.size == 1) "isn't" else "aren't"} on this phone yet", if (fine) null else paint.care) { way.open(Page.PHOTOS) } } }
        if (unread || !i.readable) { Spacer(Modifier.height(12.dp)); Sheet { RowItem(Sign.CAMERA, "How to format it", "In the camera. It erases everything on the card") { way.open(Page.COMPANION, InCamera.Part.FORMAT.name) } } }
        if (!unread && i.readable) Explain("Would formatting be better?", "Not needed. A card that was formatted in the camera is the cleanest start, though. Formatting erases everything on it.") {
            if (i.hidden) Body("A part of this card's folders can't be read, so there may be more photos on it than the app can see. Don't format it before you have looked for them.", Modifier.padding(top = 8.dp), paint.care)
            else if (none || safe) { Spacer(Modifier.height(12.dp)); Steps(InCamera.steps(InCamera.Part.FORMAT, c)) } else Body("Copy all photos to the phone first. Then the steps for it show here.", Modifier.padding(top = 8.dp), paint.care)
        }
    }
}
/** A file that the camera's firmware menu would run in place of the right one, or as well. */
@Composable internal fun Strangers(c: CardInfo) { if (c.strangers.isNotEmpty()) Care("This card also holds ${c.strangers.first()}", "The camera's firmware menu takes any file that ends in .fir, and one of Canon's would really change the camera's firmware. Remove ${if (c.strangers.size == 1) "it" else "them: ${c.strangers.joinToString()}"} first, on a computer or by formatting the card in the camera. The app doesn't delete files that aren't its own.", true) }

/** The EOS R has no installer in its firmware menu: it runs a script of two lines from the card. */
@Composable private fun Script(g: Guide, s: UiState, a: Actions, way: Way, back: () -> Unit) {
    val i = s.card; val idle = s.busy == null
    val right = i?.firmware?.contains("7.3.9") == true; val wrong = i?.firmware?.contains("7.4.0") == true
    val fit = i != null && i.kind == "FAT32" && !i.lantern && !i.locked
    Stop(g, listOf("Look at the exact firmware", "Turn on the camera's boot flag")[g.script.coerceIn(0, 1)], back, {
        if (g.script == 0) Big("Continue", Modifier.fillMaxWidth(), enabled = right) { a.guide(g.copy(script = 1)) }
        else Big("The camera has run it", Modifier.fillMaxWidth(), enabled = idle && (i == null || i.script == Scripts.Job.ON)) { if (i?.script != null) a.script(null); a.guide(g.next()) }
        if (!wrong) Quiet("Skip this, the boot flag is on already", Modifier.fillMaxWidth(), paint.quiet) { a.guide(g.to(Guide.Stop.PLAN)) }
    }) {
        Body(if (g.script == 0) "There are two builds of firmware 1.8.0. Magic Lantern runs on 7.3.9 and not on 7.4.0. The camera can write down which one it has. That changes nothing in it."
            else "The app writes a script of two lines on the card, and the camera runs it. It turns the boot flag on, which stays on until it is turned off the same way.", Modifier.padding(bottom = 14.dp))
        if (g.script == 0 && i?.firmware != null) { if (right) Sheet { Line("Firmware", i.firmware, true) } else if (wrong) { Care("Build 7.4.0", "Magic Lantern doesn't run on it. Nothing in the camera was changed. Canon's own file for 7.3.9 can take its place, and Filmback's install page says how.", true); Sheet { RowItem(Sign.OUT, "From 7.4.0 to 7.3.9", "Filmback's install page, in the browser", end = Sign.OUT) { a.link("https://github.com/au12/Filmback-EOSR/blob/main/docs/install.md") } } } else Sheet { Line("From this card", i.firmware) }; Spacer(Modifier.height(12.dp)) }
        if (g.script == 0 && (right || wrong)) return@Stop
        if (i == null) Care("Put a card in the reader", "One of 32 GB or less, formatted in the camera.")
        else if (!fit) Care("This card can't be used for it", if (i.lantern) "Magic Lantern is on it. Use another card of 32 GB or less for this step, or remove Magic Lantern from this one first." else if (i.locked) "It is locked by the small switch on its side." else "The camera only runs scripts from a card of 32 GB or less that it has formatted itself. Use another one for this step, and the large one afterwards.")
        val job = if (g.script == 0) Scripts.Job.INFO else Scripts.Job.ON; val there = i?.script == job
        Group("1. On the phone")
        Sheet { RowItem(if (there) Sign.CHECK else Sign.CARD, if (there) "The script is on the card" else "Write the script on the card", if (there) "Take the card out now" else "Two small files, which the app takes off again", if (there) paint.good else null) { if (fit && idle && !there) a.script(job) } }
        Group("2. In the camera")
        Steps(InCamera.steps(InCamera.Part.SCRIPT, Cameras.byId("R")))
        if (g.script == 0) Small("When the card is back in the reader, the app shows here what the camera has written down.", Modifier.padding(4.dp, 10.dp))
    }
}

@Composable private fun Begin(g: Guide, s: UiState, a: Actions, way: Way, back: () -> Unit) {
    val c = Cameras.byId(g.camera); val pack = s.packs?.firstOrNull { it.id == g.pack }; val film = pack?.let { it.filmback && it.modules.isEmpty() } == true
    var not by rememberSaveable { mutableStateOf(false) }
    val first = g.ran == Guide.Ran.NO || g.ran == Guide.Ran.UNSURE && not
    val part = if (first && c?.id != "R") InCamera.Part.FIRST else InCamera.Part.NEXT
    val end = rememberSaveable(part.name) { mutableStateOf(false) }
    val none = part == InCamera.Part.FIRST && c?.id != "5D" && installs(c, pack).not()
    Stop(g, part.title, back) {
        Body(if (part == InCamera.Part.FIRST) "Magic Lantern is on the card. Now the camera has to be told once that it may start from cards." else "Take the card out. The rest happens in the camera.", Modifier.padding(bottom = 14.dp))
        if (first && c?.id == "5D") FirstFive(s, a)
        val wait = first && c?.id == "5D" && s.card != null && !s.card.installer
        if (none) Uninstalled(a, c, true)
        else if (!wait) Steps(InCamera.steps(part, c, film), end)
        if (wait) { Quiet("It has run in this camera before", Modifier.fillMaxWidth(), paint.quiet) { a.guide(g.copy(ran = Guide.Ran.YES)) }; return@Stop }
        if (!end.value) { Quiet(if (none) "It is turned on" else "I have done all of this", Modifier.fillMaxWidth(), paint.quiet) { end.value = true }; return@Stop }
        Group("Do you see ${if (film) "Filmback" else "Magic Lantern's menu"}?")
        Big("Yes, it is there", Modifier.fillMaxWidth()) { c?.let { a.ran(it, true) }; a.guide(null); a.seen(); way.tab(Tab.LEARN, Page.TOPIC, if (film) "film" else "first") }
        if (g.ran == Guide.Ran.UNSURE && !not) Quiet(if (c?.id == "R") "No. Turn on the boot flag" else "No. Show me how to turn on the boot flag", Modifier.fillMaxWidth()) { if (c?.id == "R") a.guide(g.copy(ran = Guide.Ran.NO, at = Guide.Stop.SCRIPT, script = 0)) else not = true }
        else Quiet("No, it doesn't start", Modifier.fillMaxWidth()) { way.open(Page.START) }
    }
}
/** Does the camera's firmware menu have something to run? A build that isn't on this phone can't be asked. */
private fun installs(c: CameraModel?, p: Pack?) = p?.fir ?: (c?.installs == true)
/** What the app doesn't know isn't made up. */
@Composable private fun Uninstalled(a: Actions, c: CameraModel?, big: Boolean = false) {
    Care("This build has no installer", "The boot flag of ${the(c)} has to be turned on once, and this build doesn't bring what does it. Its page says how. The app doesn't know a proven way, so it shows none.")
    if (big) c?.page?.let { l -> Big("The build's page", Modifier.fillMaxWidth()) { a.link(l) }; Spacer(Modifier.height(12.dp)) }
    Sheet { c?.page?.takeIf { !big }?.let { l -> RowItem(Sign.OUT, "The build's page", "In the browser", end = Sign.OUT) { a.link(l) }; Divider() }; RowItem(Sign.OUT, "Magic Lantern's forum", "It has a section for each camera", end = Sign.OUT) { a.link("https://www.magiclantern.fm/forum/") } }
}
/** The first 5D's installer isn't in every zip. It has to be on the card, and not only on this phone. */
@Composable private fun FirstFive(s: UiState, a: Actions) {
    if (s.card?.installer == true) return
    if (!s.installer) return Installer(a)
    if (s.card == null) return Small("If the camera finds no update file, put the card back in the reader: the app adds Magic Lantern's installer.", Modifier.padding(4.dp, 0.dp, 4.dp, 12.dp))
    Care("The installer isn't on this card yet", "The camera needs ${OnCard.INSTALLER} for this. It is on the phone, compared with the one that is known.")
    Big("Add the installer", Modifier.fillMaxWidth(), enabled = s.busy == null) { a.addInstaller() }; Spacer(Modifier.height(14.dp))
}
@Composable private fun Installer(a: Actions) {
    Care("One more file is needed", "To turn on its boot flag, the first EOS 5D needs Magic Lantern's installer, ${OnCard.INSTALLER}. The build that you have doesn't bring it. If Magic Lantern has run in this camera before, you don't need it.")
    Sheet { RowItem(Sign.OUT, "Find it on Magic Lantern's forum", "In the browser", end = Sign.OUT) { a.link("https://www.magiclantern.fm/forum/") }; Divider(); RowItem(Sign.ADD, "I have the file", "The app compares it with the one that is known, and nothing else goes on the card") { a.file(null) } }
    Spacer(Modifier.height(14.dp))
}
/** Scrolls to what has just appeared. */
@Composable private fun Seen(content: @Composable () -> Unit) = Column(Modifier.inSight()) { content() }

/** What to do in the camera, one after the other. A tap marks one as done, and the next one opens. */
@Composable internal fun Steps(l: List<CameraStep>, /** All of them are done. */ end: MutableState<Boolean>? = null) {
    var at by rememberSaveable(l.size) { mutableIntStateOf(0) }
    LaunchedEffect(at) { if (at >= l.size) end?.value = true }
    Sheet { l.forEachIndexed { i, x ->
        if (i > 0) Divider(60)
        val done = i < at; val open = i == at
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = if (open) "Done" else "Show it") { at = if (open) i + 1 else i }.padding(16.dp).semantics { stateDescription = if (done) "Done" else if (open) "Now" else "Later" }) {
            Box(Modifier.size(30.dp).background(if (done) paint.good.copy(alpha = .2f) else if (open) paint.lamp else paint.line, CircleShape), Alignment.Center) { if (done) SignIcon(Sign.CHECK, paint.good, 16) else Text("${i + 1}", color = if (open) paint.lampInk else paint.ink, fontWeight = FontWeight.Bold) }
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Strong(x.title, color = if (done) paint.quiet else paint.ink)
                if (open) {
                    Body(x.text, Modifier.padding(top = 2.dp), paint.ink)
                    x.wait?.let { Small("How long: ${it.replaceFirstChar { c -> c.lowercase() }}.", Modifier.padding(top = 6.dp)) }
                    x.other?.let { Row(Modifier.padding(top = 10.dp).clip(RoundedCornerShape(10.dp)).background(paint.line.copy(alpha = .5f)).padding(12.dp)) { Small(it, color = paint.ink) } }
                    if (end?.value == false) Big("Done", Modifier.fillMaxWidth().padding(top = 12.dp)) { at = i + 1 } else Outline("Done", Modifier.padding(top = 12.dp)) { at = i + 1 }
                }
            }
        }
    } }
}

/** The phone beside the camera, for one thing to do in it. */
@Composable internal fun CompanionPage(s: UiState, a: Actions, way: Way, about: String) {
    val c = s.named ?: s.mine
    val part = InCamera.Part.entries.firstOrNull { it.name == about } ?: return Sub("In the camera", way::back) {
        CameraField(c, start = c == null) { a.camera(it) }
        if (c == null) return@Sub
        Spacer(Modifier.height(14.dp))
        Sheet { InCamera.Part.entries.filter { if (c.id == "R") it != InCamera.Part.FIRST && it != InCamera.Part.OFF else it != InCamera.Part.SCRIPT }.forEachIndexed { i, x -> if (i > 0) Divider(); RowItem(when (x) { InCamera.Part.FIRMWARE -> Sign.SEARCH; InCamera.Part.FORMAT -> Sign.CARD; InCamera.Part.OFF -> Sign.REMOVE; else -> Sign.PLAY }, if (x == InCamera.Part.SCRIPT) "Turn its boot flag on or off" else x.title, when (x) { InCamera.Part.FIRMWARE -> "Which version of Canon's program it has"; InCamera.Part.FORMAT -> "The cleanest start for a card. Erases it"; InCamera.Part.FIRST -> "Turns on the camera's boot flag, once"; InCamera.Part.NEXT -> "If it has run in this camera before"; InCamera.Part.SCRIPT -> "With a script that the camera runs"; InCamera.Part.OFF -> "The way back" }) { if (x == InCamera.Part.SCRIPT) way.open(Page.SWITCH) else way.open(Page.COMPANION, x.name) } } }
    }
    val film = s.card?.let { program(it) == "Filmback" } == true
    Sub(part.title, way::back) {
        if (c == null) { CameraField(null, start = true) { a.camera(it) }; Spacer(Modifier.height(14.dp)) }
        else Body("For ${the(c)}. Keep the phone beside the camera.", Modifier.padding(bottom = 14.dp))
        if ((part == InCamera.Part.FIRST || part == InCamera.Part.OFF) && c?.id == "5D") FirstFive(s, a)
        if (part == InCamera.Part.FORMAT) Care("Formatting erases this whole card", if (s.card == null) "Look first if its photos are on this phone: put it in the reader." else if (s.card.hidden) "A part of its folders can't be read, so there may be more photos on it than the app can see." else if (s.roll == null || !s.card.readable) "The app can't see if there are photos on it. Look for them first: More, Recover deleted photos." else if (s.roll!!.safe) (if (s.roll!!.shots.isEmpty()) "There are no photos in its folders." else "Its ${s.roll!!.shots.size} photos are on this phone, compared. That is one copy." + s.rescued.orEmpty().count { !it.copied }.let { n -> if (n == 0) "" else " ${count(n, "photo")} that the search found ${if (n == 1) "isn't" else "aren't"}, and will be lost." }) else if (s.roll!!.new.isEmpty()) "Its photos are on this phone, but ${count(s.roll!!.shots.count { !it.sure }, "clip")} ${if (s.roll!!.shots.count { !it.sure } == 1) "was" else "were"} read only once." else "${Roll.count(s.roll!!.new)} on it ${if (s.roll!!.new.size == 1) "isn't" else "aren't"} on this phone yet.")
        if ((part == InCamera.Part.FIRST || part == InCamera.Part.OFF) && c != null && c.id != "5D" && c.id != "R" && !installs(c, s.pack?.takeIf { it.camera == c.id })) Uninstalled(a, c)
        else Steps(InCamera.steps(part, c, film))
        if (part == InCamera.Part.FORMAT && s.card != null) { val r = s.roll
            if (r != null && !s.card.hidden && s.card.readable && !r.safe) Quiet(if (r.new.isEmpty()) "Read ${if (r.shots.count { !it.sure } == 1) "the clip" else "them"} again first" else "Copy them first", Modifier.fillMaxWidth(), amber()) { if (s.busy == null) { a.twice(true); way.open(Page.COPY); if (r.new.isEmpty()) a.sure() else a.copy(r.new.map { it.path }) } }
            else if (r?.safe != true || s.card.hidden) Quiet("Look for photos on it first", Modifier.fillMaxWidth(), amber()) { way.open(Page.RECOVER) }
        }
        if (part == InCamera.Part.OFF && c != null) { Spacer(Modifier.height(12.dp)); Sheet { RowItem(Sign.CHECK, "The boot flag is off now", "So that the next setup knows that it has to be turned on") { a.ran(c, false); way.back() } } }
        if ((part == InCamera.Part.FIRST || part == InCamera.Part.NEXT) && c != null) {
            Group("Do you see ${if (film) "Filmback" else "Magic Lantern's menu"}?")
            Sheet { RowItem(Sign.CHECK, "Yes", "What to try first", paint.good.takeIf { c.id in s.ran }) { a.ran(c, true); a.seen(); way.tab(Tab.LEARN, Page.TOPIC, if (film) "film" else "first") }; Divider(); RowItem(Sign.DOCTOR, "No", "The app looks for the reason") { way.open(Page.START) } }
            if (part == InCamera.Part.NEXT && c.id !in s.ran) Quiet("It has never run in this camera", color = amber()) { if (c.id == "R") way.turn(Page.SWITCH) else way.turn(Page.COMPANION, InCamera.Part.FIRST.name) }
        }
    }
}

/** Before anybody has decided anything. */
@Composable internal fun SafePage(s: UiState, a: Actions, way: Way) = Sub("Is it safe?", way::back) {
    val c = s.named ?: s.mine
    Body("Magic Lantern runs from the memory card, beside Canon's own firmware and not in place of it. Without the card, or with another one, the camera starts as always.", Modifier.padding(bottom = 14.dp), paint.ink)
    Sheet {
        Now(Sign.CAMERA, "One thing changes in the camera", "Its boot flag: a setting that lets it start from a card. It is turned on once, and can be turned off again"); Divider(62)
        Now(Sign.CARD, "Some files go on the card", "autoexec.bin and the folder ML. Photos stay where they are"); Divider(62)
        Now(Sign.PHOTOS, "Photos are taken as before", "By Canon's firmware, unless you switch on a feature that changes that")
    }
    Group("The honest part")
    Sheet { Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
        Body("Many thousands of people have used it since 2009, and broken cameras are very rare. It is free software that anybody can read. But it isn't from Canon, and nobody gives a guarantee. If something breaks, Canon may refuse to repair it.", color = paint.ink)
        Body("The usual trouble is a camera that freezes. Taking the battery out for ten seconds almost always ends that. The photo or clip that was being written can be lost.", color = paint.ink)
        Body("Don't try it for the first time on the day of an important job.", color = paint.ink)
    } }
    What("What helps against trouble?", "risk", way)
    Group("The way back")
    // the EOS R's script needs a card without Magic Lantern, all others need the installer from it
    val r = c?.id == "R"
    val flag: @Composable (Int) -> Unit = { n -> RowItem(Sign.CAMERA, "$n. Turn off the camera's boot flag", "Only if you give the camera away, or never want it again") { if (r) way.open(Page.SWITCH) else way.open(Page.COMPANION, InCamera.Part.OFF.name) } }
    val off: @Composable (Int) -> Unit = { n -> RowItem(Sign.REMOVE, "$n. Remove it from the card", if (s.card?.lantern == true) "The camera then ignores the card" else "Put a card with Magic Lantern in the reader") { if (s.card?.lantern == true) way.open(Page.LANTERN) else way.open(Page.CONNECT) } }
    Sheet { if (r) { off(1); Divider(); flag(2) } else { flag(1); Divider(); off(2) } }
    Small((if (r) "In that order: what turns the flag off needs a card without Magic Lantern. Most people only do the first one." else "In that order: what turns the flag off runs from the card. Most people only do the second one.") + " Leaving the flag on does no harm, as long as no card is bootable without Magic Lantern on it.", Modifier.padding(4.dp, 10.dp))
}

/** A clean card, without losing a photo or the setup: the format itself is the camera's work. */
@Composable internal fun FreshPage(s: UiState, a: Actions, way: Way) {
    val c = s.card; val r = s.roll; val cam = s.named ?: s.mine
    // are the copies still there? Somebody may have deleted some since
    LaunchedEffect(Unit) { a.recount() }
    // the steps stay when the card goes into the camera, with what was said about the photos
    var ready by rememberSaveable { mutableStateOf<String?>(null) }; var put by rememberSaveable { mutableStateOf<String?>(null) }; var out by rememberSaveable { mutableStateOf(false) }
    val once = r?.shots.orEmpty().filter { it.copied && !it.sure }
    // somebody can give up on what the card doesn't give back any more, by name
    var without by rememberSaveable { mutableStateOf(emptyList<String>()) }; var ask by rememberSaveable { mutableStateOf(false) }; var loose by rememberSaveable { mutableStateOf(false) }; var hidden by rememberSaveable { mutableStateOf(false) }
    // what was given up on one card isn't given up on the next
    LaunchedEffect(c == null) { if (c == null) { without = emptyList(); loose = false; hidden = false; ask = false; if (ready != null) out = true } }
    if (c == null) return Sub("Fresh start", way::back) {
        val say = ready ?: return@Sub Body(if (s.disk != null) "Looking at the card. It is only read." else "Put the card in the reader. Its photos and its setup are made safe first.")
        Formatting(say, cam, put != null)
    }
    // it comes back from the camera, empty
    if (out && ready != null && put != null && c.lantern && c.readable && !c.hidden && r?.shots?.isEmpty() == true) return Sub("Fresh start", way::back, foot = {
        Big("Compare with your setup", Modifier.fillMaxWidth(), enabled = s.busy == null) { a.pick(put!!); way.turn(Page.PLAN) }; Quiet("Done", Modifier.fillMaxWidth(), paint.quiet) { way.tab(Tab.CARD) }
    }) { Title("The card is clean, and Magic Lantern kept itself", Modifier.padding(bottom = 6.dp), 28); Body("That is fine. Your setup is on this phone, too: it may hold modules, scripts or settings that the camera didn't keep. The plan shows it before anything is written.") }
    if (out && ready != null && put != null && !c.lantern && c.readable && r?.shots?.isEmpty() == true) { val p = s.packs?.firstOrNull { it.id == put }
        if (p != null) return Sub("Fresh start", way::back, foot = { Big("Put it back on", Modifier.fillMaxWidth(), enabled = s.busy == null) { a.pick(p.id); way.turn(Page.PLAN) } }) { Title("The card is clean", Modifier.padding(bottom = 6.dp), 28); Body("Now your setup goes back on: “${p.name}”. You see the plan first.") }
    }
    val bad = r?.hurt.orEmpty().filter { it.path !in without }
    val safe = r != null && (r.safe || r.shots.all { it.sure || it.path in without && !it.copied }) && (!c.hidden || hidden); val kept = !c.lantern || s.again != null
    Sub("Fresh start", way::back) {
        Body("A card that was formatted in the camera is the cleanest one there is. Here everything on it is made safe first.", Modifier.padding(bottom = 14.dp))
        if (c.locked && c.lantern) Small("The card is locked. That is fine up to the third step.", Modifier.padding(bottom = 10.dp))
        Sheet {
            Task(1, "Photos on the phone", if (safe) if (r!!.shots.isEmpty()) "There are none on it" else "${Roll.count(r.shots.filter { it.copied })}, copied, and compared with a second reading" + (if (without.isEmpty()) "" else ". Without ${without.joinToString { it.substringAfterLast('/') }}") else null, true) {
                Body(when { r == null -> "Looking at them"; r.new.isEmpty() && once.isEmpty() || r.shots.all { it.sure || it.path in without } -> "A part of this card's folders can't be read. There may be more photos on it than the app can see. Look for them first."; bad.isNotEmpty() -> "${bad.take(4).joinToString { it.name }}${if (bad.size > 4) " and ${bad.size - 4} more" else ""} can't be read whole. Clean the card's contacts and try again, or try another reader."; r.new.isNotEmpty() -> "${Roll.count(r.new)} ${if (r.new.size == 1) "isn't" else "aren't"} on this phone yet."; else -> "${count(once.size, "large clip")} ${if (once.size == 1) "was" else "were"} read only once. Before the card is erased, read ${if (once.size == 1) "it" else "them"} a second time." }, color = if (bad.isEmpty()) paint.ink else paint.care)
                val left = r != null && r.shots.any { !it.sure && it.path !in without }
                if (r != null && !left) { Outline("Look for more photos", Modifier.fillMaxWidth().padding(top = 12.dp)) { way.open(Page.RECOVER) }; if (ask) Sure("Photos that the app can't see are gone for good when the card is formatted.", "Go on", press = { ask = false; hidden = true }) { ask = false } else Quiet("Go on all the same", Modifier.fillMaxWidth(), paint.quiet) { ask = true } }
                if (left) Big(if (r!!.new.isNotEmpty()) (if (r.new.size == bad.size) "Try again" else "Copy and compare") else "Read again and compare", Modifier.fillMaxWidth().padding(top = 12.dp), enabled = s.busy == null) { a.twice(true); way.open(Page.COPY); if (r!!.new.isEmpty()) a.sure() else a.copy(r.new.map { it.path }) }
                if (left && bad.isNotEmpty() && r!!.new.size == bad.size && once.isEmpty()) {
                    if (ask) Sure("${bad.take(4).joinToString { it.name }}${if (bad.size > 4) " and ${bad.size - 4} more" else ""} ${if (bad.size == 1) "is" else "are"} gone for good when the card is formatted. What could be read of ${if (bad.size == 1) "it" else "them"} is on the phone, in “${GalleryPhone.DAMAGED}”.", "Give up on ${if (bad.size == 1) "it" else "them"}", press = { ask = false; without = without + bad.map { it.path } }) { ask = false }
                    else Quiet("Go on without ${if (bad.size == 1) bad[0].name else "these ${bad.size}"}", Modifier.fillMaxWidth(), paint.quiet) { ask = true }
                }
            }
            Divider(60)
            Task(2, "Your setup on the phone", if (!c.lantern) "There is no Magic Lantern on it" else if (kept) "“${s.again!!.name}”, with its settings${if (c.filmback) ", modules and films" else " and modules"}" else null, safe) {
                Body("Magic Lantern as it is on this card, with its settings, modules and scripts${if (c.filmback) ", and your own films" else ""}.", color = paint.ink)
                Big("Save it", Modifier.fillMaxWidth().padding(top = 12.dp), enabled = s.busy == null) { a.remember() }
            }
        }
        // another card: what was said about the last one doesn't hold for it
        if (r != null && !(safe && kept)) LaunchedEffect(Unit) { ready = null; put = null; out = false }
        if (safe && kept) {
            if (c.loose.isNotEmpty() && !loose) {
                Spacer(Modifier.height(14.dp)); Care("${if (c.loose.size >= 500) "500 or more" else c.loose.size} other ${if (c.loose.size == 1) "file" else "files"} on this card", "${c.loose.take(5).joinToString { it.substringAfterLast('/') }}${if (c.loose.size > 5) " and more" else ""}. They aren't photos and not part of Magic Lantern, so they weren't copied. Formatting erases them.")
                Big("Look at them, and save what you need", Modifier.fillMaxWidth()) { way.open(Page.FILES) }; Quiet("I don't need ${if (c.loose.size == 1) "it" else "them"}", Modifier.fillMaxWidth()) { loose = true }
                return@Sub
            }
            val all = r!!.shots.size; val whole = r.shots.count { it.sure }; val more = s.rescued.orEmpty().count { !it.copied }
            val say = (if (all == 0) "There are no photos in its folders." else if (whole == all) "$whole of $all photos are safe on this phone. That is one copy: the safest is to have them on a computer or in a cloud first." else "$whole of $all photos are safe on this phone. ${without.joinToString { it.substringAfterLast('/') }} will be lost.") +
                (if (hidden) " A part of the card can't be read, and what is there will be lost, too." else "") + (if (more > 0) " ${count(more, "photo")} that the search found ${if (more == 1) "isn't" else "aren't"} copied, and will be lost." else "")
            LaunchedEffect(say, s.again?.id) { ready = say; put = s.again?.id; out = false }
            Formatting(say, cam, c.lantern || s.again != null)
        }
    }
}
@Composable private fun Formatting(say: String, cam: CameraModel?, setup: Boolean) {
    Group("Now in the camera")
    Care("Formatting erases this whole card", say)
    Steps(InCamera.steps(InCamera.Part.FORMAT, cam))
    Group("Then")
    Sheet { Now(Sign.CARD, "Put the card back in the reader", if (setup) "This page goes on, and puts your setup back on it" else "Nothing else to do. It is ready for photos") }
}
@Composable private fun Task(n: Int, title: String, done: String?, now: Boolean, todo: @Composable ColumnScope.() -> Unit) = Row(Modifier.fillMaxWidth().padding(16.dp)) {
    Box(Modifier.size(30.dp).background(if (done != null) paint.good.copy(alpha = .2f) else if (now) paint.lamp else paint.line, CircleShape), Alignment.Center) { if (done != null) SignIcon(Sign.CHECK, paint.good, 16) else Text("$n", color = if (now) paint.lampInk else paint.ink, fontWeight = FontWeight.Bold) }
    Column(Modifier.weight(1f).padding(start = 14.dp)) { Strong(title); if (done != null) Small(done) else if (now) todo() else Small("After step ${n - 1}") }
}
