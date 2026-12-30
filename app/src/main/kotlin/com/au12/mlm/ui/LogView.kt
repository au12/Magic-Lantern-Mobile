package com.au12.mlm.ui

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.au12.mlm.*
import kotlinx.coroutines.delay

/** What a step means for somebody who hasn't seen it before. */
private fun plainly(busy: Busy, step: String) = when {
    busy.writing && step.startsWith("Saving") -> "First, what is there now is copied to the phone, so that everything can be put back."
    busy.writing && step.startsWith("Putting") -> "The card gets back what the phone has saved."
    busy.writing -> "What is new goes onto the card. Each place is read again and compared. Photos aren't touched."
    step.startsWith("Proving") -> "Each place that would be written is compared with the places of all photos."
    step.startsWith("Comparing") -> "Is everything there that Magic Lantern needs, and is it right?"
    step.startsWith("Following") -> "Every photo is followed from its first part to its last."
    step.startsWith("Copying") -> "The photos are only read. They stay on the card."
    else -> "This only reads. Nothing on the card is changed."
}

/** The step, how long it has been at it, what the reader was asked, and the log. */
@Composable internal fun Working(s: UiState, a: Actions) {
    val busy = s.busy ?: return
    val motion = LocalMotion.current
    var pulse by remember { mutableStateOf(a.pulse()) }
    if (motion) LaunchedEffect(Unit) { while (true) { pulse = a.pulse(); delay(150) } }
    val now = if (motion) pulse else remember(s.logged, busy) { a.pulse() }
    val step = busy.step.ifEmpty { now?.step.orEmpty() }.ifEmpty { "Starting" }
    val p = busy.progress ?: now?.progress
    // whoever wants to see the log wants to see it every time
    val prefs = androidx.compose.ui.platform.LocalContext.current.getSharedPreferences("page", 0)
    var more by remember { mutableStateOf(prefs.getBoolean("log", false)) }; val flip = { more = !more; prefs.edit().putBoolean("log", more).apply() }
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        val beside = maxWidth > 700.dp && maxWidth > maxHeight
        val above = !beside && maxHeight > (if (more) 700.dp else 520.dp) * LocalDensity.current.fontScale
        val stage: @Composable (Modifier) -> Unit = { m -> Stage(Show.CARD, if (busy.writing) Act.WRITE else Act.LOOK, label(s), m, progress = if (beside || above) p else null) }
        Row(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterVertically) {
        if (beside) stage(Modifier.weight(0.8f).fillMaxHeight().padding(24.dp))
        Column(Modifier.weight(1f, false).widthIn(max = 760.dp).fillMaxSize()) {
            if (above) stage(if (more) Modifier.fillMaxWidth().padding(top = 8.dp).height(210.dp) else Modifier.fillMaxWidth().weight(1f).padding(vertical = 20.dp).heightIn(max = 380.dp))
            Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!beside && !above) stage(Modifier.size(96.dp, 78.dp))
                Column(Modifier.weight(1f).padding(start = if (beside || above) 0.dp else 12.dp)) {
                    Title(busy.title, Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite }, 26)
                    Text(step, color = paint.ink, fontWeight = FontWeight.SemiBold, maxLines = 2)
                    if (beside || above) Body(plainly(busy, step), Modifier.padding(top = 2.dp))
                }
            }
            if (!beside && !above) Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(paint.line)) { if (p != null) Box(Modifier.fillMaxHeight().fillMaxWidth(p).background(paint.lamp)) }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), Arrangement.SpaceBetween) {
                Small("This step: ${com.au12.mlm.core.Trace.time((now?.elapsed ?: 0) / 1000)}" + (p?.let { ", ${(it * 100).toInt()} %" } ?: ""))
                Small(now?.left?.let { "about ${com.au12.mlm.core.Trace.time(it)} left" } ?: "")
            }
            val slow = (now?.since ?: 0) > 3000
            if (more || slow || (now?.thinking ?: 0) > 1500) Row(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.padding(end = 7.dp).size(8.dp).background(if (slow) paint.care else paint.good, CircleShape))
                Small(when {
                    now == null -> ""
                    slow -> "No answer from the reader for ${now.since / 1000} s: ${now.waiting}"
                    now.thinking > 1500 -> "The phone is calculating. Last answer from the reader ${now.thinking / 1000} s ago"
                    else -> "The reader answers. ${"%,d".format(now.commands)} commands"
                }, color = if (slow) paint.care else paint.quiet)
            }
            if (more) LogView(s, a, Modifier.weight(1f)) else if (!above) Spacer(Modifier.weight(1f))
            Quiet(if (more) "Hide details" else "Details", Modifier.fillMaxWidth(), amber()) { flip() }
            Box(Modifier.fillMaxWidth().padding(vertical = 14.dp).heightIn(min = 54.dp), Alignment.Center) {
                when {
                    busy.writing -> Text("Writing. Leave the card and the reader connected. If the phone goes off, open the app again with this card in: it finishes the write or takes it back.", color = paint.care, textAlign = TextAlign.Center, fontSize = 15.sp)
                    busy.stopping -> Body("Stopping. This can take up to 12 seconds")
                    else -> Outline("Stop", Modifier.fillMaxWidth()) { a.stop() }
                }
            }
        }
        }
    }
}

/** The log, like a terminal: time, kind, what happened, and below it the numbers. It follows its end until somebody scrolls back. */
@Composable internal fun LogView(s: UiState, a: Actions, modifier: Modifier = Modifier) {
    val lines = remember(s.logged, s.busy == null) { a.log() }
    val list = rememberLazyListState(maxOf(0, lines.size - 1))
    var follow by remember { mutableStateOf(true) }
    LaunchedEffect(list.isScrollInProgress) { if (!list.isScrollInProgress) follow = !list.canScrollForward }
    LaunchedEffect(lines.size) { if (follow && lines.isNotEmpty()) list.scrollToItem(lines.size - 1) }
    Box(modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (paint.dark) Color(0xFF0B0D0E) else Color(0xFFFFFFFF))) {
        SelectionContainer { LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(10.dp, 10.dp)) {
            items(lines.size) { i ->
                val l = lines[i]
                val c = when (l.tag) { "STEP", "JOB" -> paint.lamp.let { if (paint.dark) it else Color(0xFF8A5A00) }; "OK", "DONE" -> paint.good; "WARN", "WAIT", "SLOW", "FOUND", "STOP" -> paint.care; "FAIL", "BAD" -> paint.stop; else -> paint.quiet }
                Row(Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
                    Text(com.au12.mlm.core.Trace.stamp(l.ms), Modifier.width(58.dp), color = paint.quiet, fontFamily = Mono, fontSize = 12.sp, lineHeight = 17.sp)
                    Text(l.tag, Modifier.width(44.dp), color = c, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 12.sp, lineHeight = 17.sp)
                    Column(Modifier.weight(1f)) {
                        Text(l.text, color = paint.ink, fontFamily = Mono, fontSize = 12.sp, lineHeight = 17.sp)
                        if (l.tech.isNotEmpty()) Text(l.tech, color = paint.quiet, fontFamily = Mono, fontSize = 11.sp, lineHeight = 15.sp)
                    }
                }
            }
        } }
        if (!follow && s.busy != null) Box(Modifier.align(Alignment.BottomEnd).padding(10.dp).clip(RoundedCornerShape(8.dp)).background(paint.lamp).clickable { follow = true }.heightIn(min = 40.dp).padding(horizontal = 12.dp), Alignment.Center) {
            Row(verticalAlignment = Alignment.CenterVertically) { SignIcon(Sign.DOWN, paint.lampInk, 14); Text(" Newest", color = paint.lampInk, fontWeight = FontWeight.SemiBold, fontSize = 14.sp) }
        }
        LaunchedEffect(follow) { if (follow && lines.isNotEmpty()) list.scrollToItem(lines.size - 1) }
    }
}

@Composable internal fun LogPage(s: UiState, a: Actions, back: () -> Unit) = Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
    Top("Log", back, 780) { Quiet("Share") { a.shareLog() } }
    LogView(s, a, Modifier.widthIn(max = 760.dp).weight(1f).padding(horizontal = 16.dp))
    Small("Of the last job. Everything since the app was installed is in the report, under Settings.", Modifier.padding(16.dp))
}
