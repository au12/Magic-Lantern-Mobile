package com.au12.mlm.ui

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.au12.mlm.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import com.au12.mlm.core.CameraModel
import com.au12.mlm.core.Cameras
import com.au12.mlm.core.Medium
import com.au12.mlm.core.Pack

fun size(bytes: Long): String = when {
    bytes >= 1_000_000_000_000 -> "%.1f TB".format(bytes / 1e12)
    bytes >= 10_000_000_000 -> "${Math.round(bytes / 1e9)} GB"
    bytes >= 1_000_000_000 -> "%.1f GB".format(bytes / 1e9)
    bytes >= 1_000_000 -> "${Math.round(bytes / 1e6)} MB"
    else -> "${maxOf(1, bytes / 1000)} KB"
}
internal fun count(n: Int, one: String, many: String = one + "s") = if (n == 1) "1 $one" else "%,d $many".format(n)

@Composable internal fun Pick(text: String, on: Boolean, press: () -> Unit) = Box(
    Modifier.clip(CircleShape).background(if (on) paint.ink else paint.raised).selectable(on, role = Role.RadioButton, onClick = press).heightIn(min = 44.dp).padding(horizontal = 18.dp), Alignment.Center,
) { Text(text, color = if (on) paint.room else paint.ink, fontWeight = FontWeight.SemiBold) }


@Composable internal fun Sub(title: String, back: () -> Unit, calm: Boolean = false, foot: (@Composable ColumnScope.() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Top(title, back, calm = calm)
        Column(Modifier.widthIn(max = 620.dp).fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp), content = content)
        if (foot != null) Column(Modifier.widthIn(max = 620.dp).fillMaxWidth().padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 16.dp), content = foot)
    }
}

@Composable internal fun Top(title: String, back: () -> Unit, wide: Int = 640, /** Only says where one is; the page has a title of its own. */ calm: Boolean = false, more: @Composable RowScope.() -> Unit = {}) =
    Row(Modifier.widthIn(max = wide.dp).fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 8.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = back).semantics { contentDescription = "Back" }, Alignment.Center) { SignIcon(Sign.BACK, paint.ink) }
        if (calm) Text(title, Modifier.weight(1f).padding(start = 4.dp), color = paint.quiet, fontWeight = FontWeight.SemiBold) else Title(title, Modifier.weight(1f).padding(start = 4.dp).semantics { heading() }, 28)
        more()
    }

@Composable internal fun Group(text: String) = Text(text, Modifier.padding(start = 4.dp, top = 22.dp, bottom = 8.dp), color = paint.quiet, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)

@Composable internal fun Option(title: String, text: String, on: Boolean, enabled: Boolean = true, change: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 10.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f).padding(end = 10.dp)) { Strong(title); Small(text) }
    Switch(on, title, enabled, change)
}

@Composable internal fun Choice(title: String, text: String, on: Boolean, press: () -> Unit) = Row(Modifier.fillMaxWidth().selectable(on, role = Role.RadioButton, onClick = press).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(24.dp).border(2.dp, if (on) paint.lamp else paint.quiet, CircleShape), Alignment.Center) { if (on) Box(Modifier.size(12.dp).background(paint.lamp, CircleShape)) }
    Column(Modifier.padding(start = 16.dp)) { Strong(title); Small(text) }
}

@Composable internal fun Step(n: Int, title: String, text: String, more: @Composable ColumnScope.() -> Unit = {}) = Row(Modifier.fillMaxWidth().padding(16.dp)) {
    Box(Modifier.size(30.dp).background(paint.line, RoundedCornerShape(8.dp)), Alignment.Center) { Text("$n", color = paint.ink, fontWeight = FontWeight.Bold) }
    Column(Modifier.padding(start = 14.dp)) { Strong(title); Body(text, Modifier.padding(top = 2.dp)); more() }
}


/** What has to be read before going on. */
@Composable internal fun Care(title: String, text: String, stop: Boolean = false) {
    val c = if (stop) paint.stop else paint.care
    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(12.dp)).background(c.copy(alpha = 0.13f)).border(1.dp, c.copy(alpha = 0.5f), RoundedCornerShape(12.dp)).padding(16.dp).semantics(mergeDescendants = true) {}) {
        SignIcon(Sign.HELP, c, 22, Modifier.rotated())
        Column(Modifier.padding(start = 12.dp)) { Strong(title); Body(text, Modifier.padding(top = 2.dp), paint.ink) }
    }
}
private fun Modifier.rotated() = graphicsLayer { rotationZ = 180f } // the i of a hint is the ! of a warning

/** A line that is only read. */
@Composable internal fun Line(k: String, v: String, good: Boolean? = null) = Row(Modifier.fillMaxWidth().padding(16.dp, 12.dp).semantics(mergeDescendants = true) {}, Arrangement.SpaceBetween, Alignment.CenterVertically) {
    Body(k); Text(v, Modifier.weight(1f).padding(start = 16.dp), color = paint.ink, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End)
    if (good != null) Box(Modifier.padding(start = 10.dp).size(8.dp).background(if (good) paint.good else paint.care, CircleShape))
}

/** Scrolls there when it opens, so that no question is asked below the edge. */
@Composable private fun Modifier.inSight(): Modifier {
    val r = remember { BringIntoViewRequester() }
    LaunchedEffect(Unit) { withFrameNanos {}; r.bringIntoView() }
    return bringIntoViewRequester(r)
}

/** Asks for a name, in the page itself. */
@Composable internal fun Naming(was: String, button: String, done: (String) -> Unit, cancel: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(was) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Column(Modifier.fillMaxWidth().inSight().padding(16.dp)) {
        BasicTextField(text, { text = it.take(60) }, Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(paint.room).border(1.5.dp, paint.line, RoundedCornerShape(10.dp)).focusRequester(focus).padding(14.dp).semantics { contentDescription = "Name" },
            textStyle = TextStyle(color = paint.ink, fontFamily = Barlow, fontWeight = FontWeight.SemiBold, fontSize = 17.sp), singleLine = true, cursorBrush = SolidColor(paint.lamp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { if (text.isNotBlank()) done(text.trim()) }))
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.spacedBy(8.dp)) {
            Outline("Cancel", Modifier.weight(1f), cancel)
            Big(button, Modifier.weight(1f), enabled = text.isNotBlank()) { done(text.trim()) }
        }
    }
}

/** Asks once more, in the place where it was tapped. */
@Composable internal fun Sure(text: String, yes: String, no: String = "Keep", press: () -> Unit, cancel: () -> Unit) = Column(Modifier.fillMaxWidth().inSight().padding(16.dp)) {
    Body(text, color = paint.ink)
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.spacedBy(8.dp)) { Outline(no, Modifier.weight(1f), cancel); Big(yes, Modifier.weight(1f), paint.stop, if (paint.dark) Color(0xFF14171A) else Color.White, onClick = press) }
}

internal fun name(camera: String?) = Cameras.byId(camera)?.name ?: "an unknown camera"
internal fun firmwares(c: CameraModel) = if (c.firmware.isEmpty()) "Any firmware" else "Firmware " + c.firmware.joinToString(" or ")
internal fun medium(c: CameraModel) = when (c.medium) { Medium.SD -> "SD card"; Medium.CF -> "CompactFlash card"; Medium.BOTH -> "CompactFlash and SD card" }
/** “6 of 21 modules on”, and nothing if there are none. */
internal fun modules(p: Pack) = if (p.modules.isEmpty()) "" else "${p.on.size} of ${p.modules.size} modules on"

/** What somebody has to know before this is written. A stop: it can't run there. */
internal class Warning(val title: String, val text: String, val stop: Boolean = false)
internal fun warnings(s: UiState): List<Warning> {
    val c = s.card ?: return emptyList(); val p = s.pack
    c.refused?.let { return listOf(Warning("Not for this camera", it.trimEnd('.') + ". It won't be installed.", true)) }
    if (p == null || !s.wish.install || c.findings.any { it.id == "ml-own" }) return emptyList()
    c.otherCamera?.let { return listOf(Warning("Is this the right camera?", "The newest photo was taken with a $it. This build is for ${if (p.camera == Cameras.OTHER.id) "a camera that isn't on the list" else "the ${name(p.camera)}"}, and runs in no other.")) }
    val has = c.firmware?.let { Regex("\\d+\\.\\d+\\.\\d+").find(it)?.value }
    if (has != null && p.firmware != null && has != p.firmware) return listOf(Warning("Another firmware", "The camera has firmware $has. This build is made for ${p.firmware}, and doesn't start with any other."))
    return emptyList()
}
