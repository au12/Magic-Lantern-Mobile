package com.au12.mlm.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import com.au12.mlm.*
import com.au12.mlm.BuildConfig
import com.au12.mlm.core.Film
import kotlinx.coroutines.delay
import java.io.IOException
import kotlin.math.roundToInt

private val KINDS = mapOf("NEGATIVE" to "Color negative", "SLIDE" to "Slide", "BW" to "Black and white", "CINE" to "Cinema", "INFRARED" to "Infrared", "SPECIAL" to "Special")
private fun kind(f: Film) = KINDS[f.kind] ?: f.kind.lowercase().replaceFirstChar { it.uppercase() }

/** A film's cartridge: the picture that the film creator has drawn, or a plain one in the film's colors. */
@Composable private fun Can(f: Film, a: Actions, modifier: Modifier) {
    val pic by produceState<Bitmap?>(null, f.file, f.sum) { value = a.can(f.file) }
    val p = pic
    if (p != null) Image(p.asImageBitmap(), null, modifier)
    else Canvas(modifier) {
        val w = size.width; val h = size.height; val dark = Color(0xFF26292C)
        drawRoundRect(dark, androidx.compose.ui.geometry.Offset(w * .3f, h * .02f), androidx.compose.ui.geometry.Size(w * .2f, h * .1f))
        drawRoundRect(dark, androidx.compose.ui.geometry.Offset(w * .07f, h * .09f), androidx.compose.ui.geometry.Size(w * .68f, h * .88f), androidx.compose.ui.geometry.CornerRadius(w * .06f))
        drawRect(Color(0xFF000000 or f.accent.toLong()), androidx.compose.ui.geometry.Offset(w * .09f, h * .17f), androidx.compose.ui.geometry.Size(w * .64f, h * .72f))
        drawRect(Color(0xFF000000 or f.accent2.toLong()), androidx.compose.ui.geometry.Offset(w * .09f, h * .17f), androidx.compose.ui.geometry.Size(w * .16f, h * .72f))
    }
}

/** The films on the card, in the camera's order, and all that could be there. One button writes them. */
@Composable internal fun FilmsPage(s: UiState, a: Actions, way: Way) {
    LaunchedEffect(s.shelf == null, s.busy == null) { if (s.shelf == null) a.openFilms() }
    val x = s.shelf; val on = x?.card != null; val idle = s.busy == null
    val scroll = rememberScrollState()
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Top("Films", way::back) { Quiet("Make a film") { a.develop(null); way.open(Page.LAB) } }
        Column(Modifier.widthIn(max = 620.dp).fillMaxWidth().weight(1f).verticalScroll(scroll).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            if (x == null) { Body(s.busy?.title ?: "Looking at the films"); return@Column }
            if (!on) {
                Body(if (s.card != null) "Filmback isn't on this card. Add it to Magic Lantern under Modules first." else "Put a card with Filmback in the reader and check it. Then add, remove and sort its films here.")
                Spacer(Modifier.height(12.dp))
                Sheet { if (s.card != null) RowItem(Sign.MODULES, "Modules", "Filmback is at the end") { a.openModules(); way.open(Page.MODULES) } else if (s.disk != null) RowItem(Sign.CARD, "Check the card", "Then its films show here") { way.tab(Tab.CARD); a.check() } else RowItem(Sign.PLUG, "Connect a card reader", "To see the films on a card") { way.open(Page.CONNECT) } }
            } else {
                Body("On the card, in the camera's order. Drag to sort.")
                Small("${x.draft.size} of ${x.most} films", Modifier.padding(top = 4.dp, bottom = 10.dp), if (x.draft.size > x.most) paint.stop else paint.quiet)
                if (s.camera?.id == "5D" && x.most < 56) Care("Newer than the camera's Filmback", "Filmback 0.5.0 and older for the EOS 5D doesn't know all that these films ask for. Newer ones look a little different there than in the film creator, until Filmback 0.6.0 is on the card.")
                if (x.newer.isNotEmpty()) {
                    val n = x.newer.size
                    Sheet { RowItem(Sign.FILM, if (n == 1) "One film has a newer recipe" else "$n films have newer recipes", "Tap to use ${if (n == 1) "it" else "them"}. Films that you have changed or made stay as they are") { if (idle) a.arrange(x.draft.map { f -> x.newer.firstOrNull { it.file.equals(f.file, true) } ?: f }) } }
                    Spacer(Modifier.height(12.dp))
                }
                Sorted(x.draft, scroll, idle, a, { way.open(Page.FILM, it.file) }) { a.arrange(it) }
            }
            val own = x.rest.filter { x.isOwn(it) }; val more = x.rest.filter { !x.isOwn(it) }
            val add: (Film) -> Unit = { f -> a.arrange(listOf(f) + x.draft) }
            for ((t, l) in listOf((if (on) "Your own, not on the card" else "Your own") to own, (if (on) "Not on the card" else "Films in this app") to more)) if (l.isNotEmpty()) {
                Group(t)
                Sheet { l.forEachIndexed { i, f -> if (i > 0) Divider(76); FilmRow(f, a, { way.open(Page.FILM, f.file) }) { if (on) End(Sign.ADD, "Add ${f.name}", idle) { add(f) } else SignIcon(Sign.NEXT, paint.quiet, 16, Modifier.padding(end = 16.dp)) } } }
            }
            if (own.isEmpty() && x.own.isEmpty()) { Group("Your own"); Sheet { RowItem(Sign.PEN, "Make a film", "Colors, tones, grain and a cartridge. Try it on your photos") { a.develop(null); way.open(Page.LAB) } } }
            What("Films and the film creator", "films", way, Modifier.padding(top = 8.dp))
        }
        if (x != null && on && (x.changed || s.trouble != null)) Column(Modifier.widthIn(max = 620.dp).fillMaxWidth().padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 16.dp)) {
            if (s.trouble != null) Small(s.trouble, Modifier.padding(bottom = 8.dp), paint.care)
            if (x.draft.size > x.most) Small("The camera reads ${x.most} films. Take off ${x.draft.size - x.most}.", Modifier.padding(bottom = 8.dp), paint.care)
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { Outline("As before", Modifier.weight(1f)) { a.arrange(x.card!!) }; Big("Put this on the card", Modifier.weight(1.8f), enabled = idle && x.changed && x.draft.size in 1..x.most) { a.writeFilms() } }
        }
    }
}

@Composable private fun End(sign: Sign, label: String, enabled: Boolean, press: () -> Unit) = Box(Modifier.size(48.dp).clip(androidx.compose.foundation.shape.CircleShape).clickable(enabled, onClickLabel = label, role = Role.Button, onClick = press).semantics { contentDescription = label }, Alignment.Center) { SignIcon(sign, paint.quiet, 18) }

@Composable private fun FilmRow(f: Film, a: Actions, open: () -> Unit, modifier: Modifier = Modifier, end: @Composable RowScope.() -> Unit) = Row(modifier.fillMaxWidth().height(ROW.dp), verticalAlignment = Alignment.CenterVertically) {
    Row(Modifier.weight(1f).fillMaxHeight().clickable(role = Role.Button, onClickLabel = "About this film", onClick = open).padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Can(f, a, Modifier.size(38.dp, 54.dp)); Column(Modifier.padding(start = 16.dp)) { Text(f.name, color = paint.ink, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis); Small(listOf(f.maker, kind(f)).filter { it.isNotEmpty() }.joinToString(", ")) }
    }
    end()
}
private const val ROW = 68

/** A list that is sorted by dragging: with a finger, a mouse, or the arrow keys on a handle. It scrolls near its edges, and the move counts when it is let go. */
@Composable private fun Sorted(l: List<Film>, scroll: ScrollState, idle: Boolean, a: Actions, open: (Film) -> Unit, change: (List<Film>) -> Unit) {
    val px = with(LocalDensity.current) { ROW.dp.toPx() }
    var held by remember { mutableStateOf<String?>(null) }; var by by remember { mutableFloatStateOf(0f) }
    val now by rememberUpdatedState(l); val put by rememberUpdatedState(change)
    fun place(from: Int) = (from + (by / px).roundToInt()).coerceIn(0, now.size - 1)
    fun moved(from: Int, to: Int) = now.toMutableList().also { it.add(to, it.removeAt(from)) }
    var pull by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(held) { while (held != null) { if (pull != 0f) by += scroll.scrollBy(pull); delay(16) } }
    val from = l.indexOfFirst { it.file == held }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(paint.raised)) {
        l.forEachIndexed { i, f -> key(f.file) {
            val me = held == f.file; val to = if (from >= 0) place(from) else -1
            val shift = if (from < 0 || me) 0f else if (i in (from + 1)..to) -px else if (i in to until from) px else 0f
            FilmRow(f, a, { open(f) }, Modifier.zIndex(if (me) 1f else 0f).graphicsLayer { translationY = if (me) by else shift }.background(if (me) paint.line else paint.raised)) {
                End(Sign.REMOVE, "Take ${f.name} off", idle) { change(l.filter { it !== f }) }
                Box(Modifier.size(48.dp, ROW.dp).pointerInput(f.file, idle) {
                    if (idle) detectVerticalDragGestures(onDragStart = { held = f.file; by = 0f; pull = 0f }, onDragCancel = { held = null; pull = 0f }, onDragEnd = { val at = now.indexOfFirst { it.file == f.file }; val t = place(at); held = null; pull = 0f; if (at != t && at >= 0) put(moved(at, t)) }) { c, d ->
                        c.consume(); by += d
                        // near the edge of what is seen
                        val y = now.indexOfFirst { it.file == f.file } * px + by + TOP * density - scroll.value; pull = if (y < px) -14f else if (y > scroll.viewportSize - px * 1.6f) 14f else 0f
                    }
                }.onKeyEvent { e ->
                    val at = now.indexOf(f); val t = if (e.key == Key.DirectionUp) at - 1 else if (e.key == Key.DirectionDown) at + 1 else -1
                    if (e.type == KeyEventType.KeyDown && idle && at >= 0 && t in now.indices) { put(moved(at, t)); true } else false
                }.focusable().semantics { contentDescription = "Sort ${f.name}, place ${i + 1}"; customActions = listOf(CustomAccessibilityAction("Earlier") { if (i > 0) { put(moved(i, i - 1)); true } else false }, CustomAccessibilityAction("Later") { if (i < now.size - 1) { put(moved(i, i + 1)); true } else false }) }, Alignment.Center) { SignIcon(Sign.GRIP, paint.quiet, 20) }
            }
        } }
    }
}
/** What is above the list, about. */
private const val TOP = 90

@Composable internal fun FilmPage(s: UiState, a: Actions, way: Way, file: String) {
    val x = s.shelf; val f = x?.find(file)
    LaunchedEffect(f == null) { if (f == null) way.back() }
    if (f == null) return
    var sure by remember { mutableStateOf(false) }
    val own = x.own.any { it.file.equals(file, true) }; val there = x.draft.any { it.file.equals(file, true) }
    Sub(f.name, way::back, foot = if (x.card == null) null else ({ if (there) Outline("Take it off the card's list", Modifier.fillMaxWidth()) { a.arrange(x.draft.filter { !it.file.equals(file, true) }); way.back() } else Big("Add it to the card's films", Modifier.fillMaxWidth()) { a.arrange(listOf(f) + x.draft); way.back() } })) {
        Can(f, a, Modifier.align(Alignment.CenterHorizontally).padding(vertical = 10.dp).size(132.dp, 189.dp))
        if (f.desc.isNotEmpty()) Body(f.desc, Modifier.align(Alignment.CenterHorizontally).padding(bottom = 16.dp))
        Sheet { if (f.maker.isNotEmpty()) Line("Maker", f.maker); Line("Kind", kind(f)); Line("File", "FILMBACK/FILMS/${f.file}") }
        Spacer(Modifier.height(16.dp))
        Sheet {
            RowItem(Sign.PEN, "Open it in the film creator", if (x.isOwn(f)) "To change it, or to develop photos with it" else "To make your own from it, or to develop photos with it") { a.develop(f.file); way.open(Page.LAB) }
            Divider(); RowItem(Sign.SHARE, "Share it", "A small file. It opens in this app, too") { a.shareFilm(f.file) }
            if (own) { Divider(); if (sure) Sure("Delete “${f.name}” from this phone? It stays on cards that have it.", "Delete", press = { sure = false; a.dropFilm(f.file); if (!there) way.back() }) { sure = false } else RowItem(Sign.REMOVE, "Delete it from this phone", "Not from the card", danger = true, end = Sign.DOWN) { sure = true } }
        }
    }
}

// ---------------------------------------------------------------- the film creator

private const val HOST = "appassets.androidplatform.net"
private val TYPES = mapOf("html" to "text/html", "js" to "text/javascript", "css" to "text/css", "json" to "application/json", "wasm" to "application/wasm", "svg" to "image/svg+xml", "png" to "image/png", "jpg" to "image/jpeg", "webp" to "image/webp", "woff2" to "font/woff2", "txt" to "text/plain", "flm" to "text/plain")

/** au12/Filmback's Film Lab, as it is on the web, out of this app. It has the cameras' own programs in it, so a print looks as it does from the camera. */
@Composable internal fun LabPage(s: UiState, a: Actions, way: Way) = Column(Modifier.fillMaxSize().background(Color(0xFF0B0A09)), horizontalAlignment = Alignment.CenterHorizontally) {
    LaunchedEffect(Unit) { if (s.shelf == null && s.busy == null) a.openFilms() }
    CompositionLocalProvider(LocalPaint provides Night) {
        Top("Film creator", way::back, 2000, calm = true) { Quiet("Films", color = paint.quiet) { way.turn(Page.FILMS) } }
        val old = remember { (try { WebView.getCurrentWebViewPackage()?.versionName } catch (_: RuntimeException) { null })?.substringBefore('.')?.toIntOrNull()?.let { it < 92 } == true }
        if (old) Column(Modifier.weight(1f).padding(20.dp).widthIn(max = 500.dp), Arrangement.Center) { Title("This phone's page viewer is too old", size = 26); Body("The film creator needs a newer “Android System WebView”. Update it in the app store, and come back.", Modifier.padding(top = 8.dp)) }
        else Site(s, a, Modifier.weight(1f).fillMaxWidth())
        val d = s.developed
        if (d != null) Column(Modifier.fillMaxWidth().background(paint.raised).padding(16.dp, 12.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
            if (d.note.isNotEmpty()) Small(d.note, Modifier.padding(bottom = 8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) { Strong(d.name); Small("Saved with your films, on this phone") }
                Big(if (s.shelf?.card != null) "Put it on the card" else "To the films") { way.turn(Page.FILMS) }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
@Composable private fun Site(s: UiState, a: Actions, modifier: Modifier) {
    val lab = (androidx.compose.ui.platform.LocalContext.current.applicationContext as? App)?.bench?.lab ?: return Spacer(modifier)
    var ask by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { l -> ask?.onReceiveValue(l.toTypedArray()); ask = null }
    // the phone may take the page's memory back while the app is away
    var life by remember { mutableIntStateOf(0) }
    val camera = when ((s.named ?: s.mine)?.id) { "5D" -> "5dc"; else -> "eosr" }
    key(life) { AndroidView(factory = { c ->
        WebView(c).apply {
            setBackgroundColor(0xFF0B0A09.toInt())
            if (BuildConfig.DEBUG) WebView.setWebContentsDebuggingEnabled(true)
            settings.apply { javaScriptEnabled = true; domStorageEnabled = true; allowFileAccess = false; allowContentAccess = true; setSupportMultipleWindows(false); textZoom = 100; blockNetworkLoads = true }
            addJavascriptInterface(lab, "MobileLab")
            webViewClient = object : WebViewClient() {
                // everything the page asks for is in the app. There is no way out
                override fun shouldInterceptRequest(v: WebView, q: WebResourceRequest): WebResourceResponse? {
                    val u = q.url; if (u.scheme == "blob" || u.scheme == "data") return null
                    val path = u.path.orEmpty().removePrefix("/")
                    return try {
                        if (u.host != HOST || !path.startsWith("lab/") || ".." in path) throw IOException("not in the app")
                        val type = TYPES[path.substringAfterLast('.').lowercase()] ?: "application/octet-stream"
                        WebResourceResponse(type, if (type.startsWith("text/") || type.endsWith("json")) "utf-8" else null, 200, "OK", mapOf("Cache-Control" to "no-cache"), c.assets.open(path))
                    } catch (_: IOException) { WebResourceResponse("text/plain", "utf-8", 404, "Not here", emptyMap(), "".byteInputStream()) }
                }
                override fun shouldOverrideUrlLoading(v: WebView, q: WebResourceRequest): Boolean { if (q.url.host == HOST) return false; if (q.url.scheme == "https" || q.url.scheme == "http") a.link(q.url.toString()); return true }
                override fun onRenderProcessGone(v: WebView, d: RenderProcessGoneDetail): Boolean { life++; return true }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onShowFileChooser(v: WebView, back: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean { ask?.onReceiveValue(null); ask = back; return try { pick.launch(arrayOf("*/*")); true } catch (_: android.content.ActivityNotFoundException) { ask = null; false } }
                override fun onConsoleMessage(m: ConsoleMessage): Boolean { if (m.messageLevel() == ConsoleMessage.MessageLevel.ERROR) android.util.Log.w("filmlab", "${m.message()} ${m.sourceId()?.substringAfterLast('/')}:${m.lineNumber()}"); return true }
            }
            loadUrl("https://$HOST/lab/index.html?camera=$camera")
        }
    }, modifier = modifier, onRelease = { it.removeJavascriptInterface("MobileLab"); it.destroy(); lab.forget() }) }
}
