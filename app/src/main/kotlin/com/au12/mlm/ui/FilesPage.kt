package com.au12.mlm.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.au12.mlm.*
import com.au12.mlm.core.CardFile
import com.au12.mlm.core.Inside
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/** The way to the logs, from wherever somebody looks for them. */
@Composable internal fun LogsRow(s: UiState, way: Way) = RowItem(Sign.FOLDER, "Logs and files", if (s.disk == null) "Of Magic Lantern and its modules. Needs a card in the reader" else "Read and save what is on the card") { way.open(if (s.disk == null) Page.CONNECT else Page.LOGS) }

internal fun day(t: Long) = if (t <= 0) "" else DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(t))
internal fun exact(b: Long) = if (b < 10_000) count(b.toInt(), "byte") else size(b)
private fun line(vararg x: String) = x.filter { it.isNotEmpty() }.joinToString(", ")

/** Asks again when a job is over, because then the card may be another one. */
@Composable internal fun <T> asked(s: UiState, vararg key: Any?, ask: suspend () -> T?): T? {
    var got by remember(*key) { mutableStateOf<T?>(null) }
    LaunchedEffect(s.busy == null, s.disk, *key) { if (s.busy == null) ask()?.let { got = it } }
    return got
}

/** All that Magic Lantern and its modules have written down, and one button that takes all of it along. */
@Composable internal fun LogsPage(s: UiState, a: Actions, way: Way) {
    val l = asked(s) { a.logs() }
    var clean by rememberSaveable { mutableStateOf(true) }
    var all by rememberSaveable { mutableStateOf(false) }
    val idle = s.busy == null
    Sub("Logs and files", way::back, foot = {
        if (s.trouble != null) Small(s.trouble, Modifier.padding(bottom = 8.dp), paint.care)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Outline("Share", Modifier.weight(1f)) { if (idle && l != null) a.saveLogs(clean, true) }
            Big(if (idle) "Save all logs" else s.busy!!.title, Modifier.weight(1.6f), enabled = idle && l != null && l.trouble == null) { a.saveLogs(clean, false) }
        }
    }) {
        Body("Saving makes one zip with all logs, Magic Lantern's settings and a list of the modules. The card is only read.")
        Spacer(Modifier.height(14.dp))
        Sheet {
            Option("Leave out names and serial numbers", if (clean) "Safe to send to somebody" else "Everything goes along as it is", clean) { clean = it }; Divider(16)
            RowItem(Sign.CARD, "All files on the card", "Look into every folder") { way.open(Page.FILES) }
        }
        Group(if (l == null || l.files.isEmpty()) "Logs" else "${count(l.files.size, "log")}, newest first")
        Sheet {
            if (l == null) Small("Reading the card", Modifier.padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite })
            else if (l.trouble != null) Small(l.trouble, Modifier.padding(16.dp), paint.care)
            else if (l.files.isEmpty()) Small("There are none on this card. A module writes one only if it is made to, or if you switch it on in its menu.", Modifier.padding(16.dp))
            else (if (all) l.files else l.files.take(12)).forEachIndexed { i, f ->
                if (i > 0) Divider()
                RowItem(Sign.REPORT, f.name, line(if (f.key in l.new) "New" else "", if (f.crash) "After a crash" else "", day(f.time), exact(f.size)), if (f.crash) paint.care else if (f.key in l.new) paint.good else null) { way.open(Page.FILE, f.path) }
            }
        }
        if (l != null && !all && l.files.size > 12) Quiet("Show all ${l.files.size}", color = amber()) { all = true }
        Spacer(Modifier.height(14.dp))
        Sheet { RowItem(Sign.TWO, "Compare two sets of logs", "A good start with a bad one: only what differs") { way.open(Page.COMPARE) } }
        What("What is in a log?", "logs", way, Modifier.padding(top = 6.dp))
    }
}

/** One folder. The way back leads through the folders above it. */
@Composable internal fun FolderPage(s: UiState, a: Actions, way: Way, path: String) {
    val l = asked(s, path) { a.folder(path) }
    val idle = s.busy == null
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Top(if (path.isEmpty()) "Card" else path.substringAfterLast('/'), way::back)
        LazyColumn(Modifier.widthIn(max = 620.dp).weight(1f).padding(horizontal = 20.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
            item { Small(if (path.isEmpty()) "The card is only read here. Nothing can be changed or deleted." else "Card / " + path.replace("/", " / "), Modifier.padding(start = 4.dp, bottom = 10.dp)) }
            val none = if (l == null) (s.busy?.title ?: "Reading the folder") else l.trouble ?: if (l.files.isEmpty()) "This folder is empty" else null
            if (none != null) item { Sheet { Small(none, Modifier.padding(16.dp)) } }
            val all = l?.files.orEmpty()
            items(all.size, key = { all[it].path + it }) { i ->
                val f = all[i]
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = if (i == 0) 14.dp else 0.dp, topEnd = if (i == 0) 14.dp else 0.dp, bottomStart = if (i == all.lastIndex) 14.dp else 0.dp, bottomEnd = if (i == all.lastIndex) 14.dp else 0.dp)).background(paint.raised)) {
                    if (i > 0) Divider()
                    RowItem(if (f.dir) Sign.FOLDER else if (com.au12.mlm.core.Photos.isPhoto(f.name)) Sign.PHOTOS else Sign.FILE, f.name, if (f.dir) "Folder" else line(exact(f.size), day(f.time))) { way.open(if (f.dir) Page.FILES else Page.FILE, f.path) }
                }
            }
        }
        // photos have a page of their own, that knows which ones are on the phone already
        if (path.isNotEmpty() && !path.startsWith("DCIM", true) && l?.files?.isNotEmpty() == true) Foot(s, idle, "Save as a zip", a::stop, { a.saveFile(path, true, true) }) { a.saveFile(path, true, false) }
    }
}

@Composable private fun Foot(s: UiState, idle: Boolean, title: String, stop: () -> Unit, send: () -> Unit, save: () -> Unit) = Column(Modifier.widthIn(max = 620.dp).fillMaxWidth().padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 16.dp)) {
    if (s.trouble != null) Small(s.trouble, Modifier.padding(bottom = 8.dp), paint.care)
    val p = s.busy?.progress
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        if (idle) Outline("Share", Modifier.weight(1f), send) else Outline("Stop", Modifier.weight(1f), stop)
        Big(if (idle) title else "Copying" + (p?.let { ", ${(it * 100).toInt()} %" } ?: ""), Modifier.weight(1.6f), enabled = idle, onClick = save)
    }
}

private val TROUBLE = Regex("(?i)\\b(err(or)?|fail(ed|ure)?|assert|crash|panic|exception|can't|cannot|timeout)\\b")

/** What is in a file: its lines, with a search, or its first bytes. */
@Composable internal fun FilePage(s: UiState, a: Actions, way: Way, path: String) {
    val got = asked(s, path) { a.inside(path) }
    val x: Inside? = got?.getOrNull()
    val name = path.substringAfterLast('/')
    var find by rememberSaveable(path) { mutableStateOf("") }
    val lines = remember(x) { x?.text?.trimEnd('\n')?.split('\n').orEmpty() }
    val shown = remember(lines, find) { lines.indices.filter { find.isBlank() || lines[it].contains(find.trim(), true) } }
    val list = rememberLazyListState(); val scope = rememberCoroutineScope()
    val photo = com.au12.mlm.core.Photos.isPhoto(name) || name.endsWith(".bmp", true)
    var pic by remember(path) { mutableStateOf<Bitmap?>(null) }
    if (photo) LaunchedEffect(path, s.busy == null, x) { if (pic == null) pic = a.thumb(path) }
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Top(name, way::back, 780)
        Column(Modifier.widthIn(max = 780.dp).weight(1f).fillMaxWidth().padding(horizontal = 16.dp)) {
            val text = x?.text
            Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Small(line(path.substringBeforeLast('/', ""), x?.let { exact(it.size) } ?: "", if (text != null) count(lines.size, "line") else ""), Modifier.weight(1f))
                if (text != null && lines.size > 30) Quiet(if (list.canScrollForward) "To the end" else "To the top", color = amber()) { scope.launch { list.scrollToItem(if (list.canScrollForward) maxOf(0, shown.size - 1) else 0) } }
            }
            if (x != null && x.from > 0) Small("It is large, so this shows the last ${size(x.size - x.from)}. Saving takes all of it.", Modifier.padding(bottom = 8.dp), paint.care)
            if (text != null && lines.size > 8) { SearchField(find, "Search in this file", "Search in this file") { find = it }; Spacer(Modifier.height(10.dp)) }
            Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(12.dp)).background(if (paint.dark) Color(0xFF0B0D0E) else Color.White)) {
                val p = pic
                when {
                    x == null -> Small(got?.exceptionOrNull()?.message ?: s.busy?.title ?: "Reading the file", Modifier.padding(16.dp))
                    p != null -> Image(p.asImageBitmap(), name, Modifier.fillMaxSize().padding(8.dp), contentScale = ContentScale.Fit)
                    x.size == 0L -> Small("This file is empty.", Modifier.padding(16.dp))
                    text == null -> SelectionContainer { LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp)) {
                        item { Small("This isn't text. Its first ${count(x.first.size, "byte")}:", Modifier.padding(bottom = 8.dp)) }
                        items((x.first.indices step 8).toList()) { o -> Mono11("%04x  %s".format(o, x.first.drop(o).take(8).joinToString(" ") { "%02x".format(it) }.padEnd(23) + "  " + x.first.drop(o).take(8).joinToString("") { if (it in 32..126) it.toInt().toChar().toString() else "." }), paint.ink) }
                    } }
                    shown.isEmpty() -> Small("Nothing in this file has “${find.trim()}”.", Modifier.padding(16.dp))
                    else -> SelectionContainer { LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(10.dp)) {
                        items(shown.size) { i ->
                            val n = shown[i]; val t = lines[n]
                            Row(Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
                                Text("${n + 1}", Modifier.width(38.dp).padding(end = 8.dp).clearAndSetSemantics {}, color = paint.quiet, fontFamily = Mono, fontSize = 10.sp, lineHeight = 17.sp, textAlign = TextAlign.End, maxLines = 1)
                                Mono11(t.replace("\t", "    "), if (TROUBLE.containsMatchIn(t)) paint.care else paint.ink, Modifier.weight(1f))
                            }
                        }
                    } }
                }
            }
        }
        if (x?.text != null && s.busy == null) Small("Share leaves out names and serial numbers. Save keeps the file as it is.", Modifier.widthIn(max = 580.dp).fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 8.dp))
        Foot(s, s.busy == null, "Save", a::stop, { a.saveFile(path, false, true) }) { a.saveFile(path, false, false) }
    }
}

@Composable internal fun Mono11(t: String, color: Color, modifier: Modifier = Modifier) = Text(t, modifier, color = color, fontFamily = Mono, fontSize = 12.sp, lineHeight = 17.sp)
