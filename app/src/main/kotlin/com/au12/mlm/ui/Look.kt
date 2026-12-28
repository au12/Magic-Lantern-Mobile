package com.au12.mlm.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.au12.mlm.R

/** A dark room with a warm lamp in it, or a bright room with the same lamp. */
class Paint(
    val room: Color, val raised: Color, val line: Color, val ink: Color, val quiet: Color,
    val lamp: Color, val lampInk: Color, val good: Color, val care: Color, val stop: Color, val beam: Color, val dark: Boolean,
)

val Night = Paint(Color(0xFF0F1A1A), Color(0xFF1A2828), Color(0xFF2C3D3C), Color(0xFFF3F1E8), Color(0xFFA3B3AF),
    Color(0xFFFFC857), Color(0xFF231A05), Color(0xFF7FD8A4), Color(0xFFFFA45C), Color(0xFFFF7A6B), Color(0xFFFFE2A0), true)
val Day = Paint(Color(0xFFE9F0ED), Color(0xFFFFFFFF), Color(0xFFCFDAD6), Color(0xFF13211F), Color(0xFF51635F),
    Color(0xFFFFC23D), Color(0xFF231A05), Color(0xFF1F8A56), Color(0xFFB65410), Color(0xFFC23A2B), Color(0xFFFFF6DC), false)

val LocalPaint = staticCompositionLocalOf { Night }
/** False when the phone is told to hold still, and for pictures. */
val LocalMotion = staticCompositionLocalOf { true }
/** For the pictures of the pages: the confetti in the air. */
val LocalPose = staticCompositionLocalOf { false }
val paint: Paint @Composable get() = LocalPaint.current

val Barlow = FontFamily(Font(R.font.barlow_medium, FontWeight.Medium), Font(R.font.barlow_semibold, FontWeight.SemiBold), Font(R.font.barlow_bold, FontWeight.Bold))
val Narrow = FontFamily(Font(R.font.barlowcond_bold, FontWeight.Bold))

@Composable fun Room(dark: Boolean = isSystemInDarkTheme(), motion: Boolean = true, pose: Boolean = false, content: @Composable () -> Unit) {
    val p = if (dark) Night else Day
    CompositionLocalProvider(LocalPaint provides p, LocalMotion provides motion, LocalPose provides pose, LocalTextStyle provides TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Medium, color = p.ink, fontSize = 16.sp, lineHeight = 22.sp)) { content() }
}

@Composable fun Title(text: String, modifier: Modifier = Modifier, size: Int = 30, middle: Boolean = false) =
    Text(text, modifier, textAlign = if (middle) TextAlign.Center else null, color = paint.ink, fontFamily = Narrow, fontWeight = FontWeight.Bold, fontSize = size.sp, lineHeight = (size * 1.1).sp)
@Composable fun Body(text: String, modifier: Modifier = Modifier, color: Color = paint.quiet) = Text(text, modifier, color = color)
@Composable fun Strong(text: String, modifier: Modifier = Modifier, color: Color = paint.ink) = Text(text, modifier, color = color, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
@Composable fun Small(text: String, modifier: Modifier = Modifier, color: Color = paint.quiet) = Text(text, modifier, color = color, fontSize = 14.sp, lineHeight = 19.sp)

/** The one button that matters on a page. It gives way a little under the finger. */
@Composable fun Big(text: String, modifier: Modifier = Modifier, color: Color = paint.lamp, ink: Color = paint.lampInk, enabled: Boolean = true, onClick: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    val down by press.collectIsPressedAsState()
    val s by animateFloatAsState(if (down) 0.96f else 1f, spring(0.4f, 600f), label = "press")
    Box(
        modifier.scale(s).clip(RoundedCornerShape(20.dp)).background(if (enabled) color else paint.line).clickable(press, null, enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 60.dp).padding(horizontal = 24.dp, vertical = 14.dp), Alignment.Center,
    ) { Text(text, color = if (enabled) ink else paint.quiet, fontWeight = FontWeight.Bold, fontSize = 19.sp) }
}

@Composable fun Quiet(text: String, modifier: Modifier = Modifier, color: Color = paint.ink, onClick: () -> Unit) {
    Box(modifier.clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 16.dp), Alignment.Center) {
        Text(text, color = color, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
    }
}

@Composable fun Outline(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.clip(RoundedCornerShape(16.dp)).border(BorderStroke(1.5.dp, paint.line), RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 18.dp), Alignment.Center) {
        Text(text, color = paint.ink, fontWeight = FontWeight.SemiBold)
    }
}

@Composable fun Sheet(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(paint.raised), content = content)

/** A switch like a lamp's: it glows when it is on. */
@Composable fun Switch(on: Boolean, label: String, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    val x by animateFloatAsState(if (on) 1f else 0f, spring(0.55f, 500f), label = "switch")
    val c by animateColorAsState(if (on) paint.lamp else paint.line, label = "switch color")
    val knob = if (on) paint.lampInk else paint.quiet
    Box(Modifier.size(56.dp, 48.dp).toggleable(on, enabled = enabled, role = Role.Switch, onValueChange = onChange).semantics { contentDescription = label }, Alignment.Center) {
        Canvas(Modifier.size(52.dp, 30.dp)) {
            drawRoundRect(c, cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2))
            drawCircle(knob, size.height * 0.34f, Offset(size.height / 2 + (size.width - size.height) * x, size.height / 2))
        }
    }
}

@Composable fun RowItem(icon: Sign, title: String, status: String, dot: Color? = null, danger: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 68.dp).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        SignBox(icon)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Strong(title, color = if (danger) paint.stop else paint.ink)
            if (status.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                if (dot != null) Box(Modifier.padding(end = 7.dp).size(8.dp).background(dot, CircleShape))
                Small(status)
            }
        }
        SignIcon(Sign.NEXT, paint.quiet, 18)
    }
}
@Composable fun Divider(from: Int = 70) = Box(Modifier.fillMaxWidth().padding(start = from.dp).height(1.dp).background(paint.line))

enum class Sign { PHOTOS, MODULES, MORE, BACK, NEXT, EJECT, CHECK, FIX, CARD, UNDO, CAMERA, SEARCH, REPORT, HELP, PLAY, LAMP, ADD, REMOVE, FILM, DOWN }

@Composable fun SignBox(s: Sign, color: Color = paint.ink) = Box(Modifier.size(40.dp).background(paint.line.copy(alpha = if (paint.dark) 0.7f else 0.5f), RoundedCornerShape(12.dp)), Alignment.Center) { SignIcon(s, color, 22) }

/** The app's own signs, all drawn with one pen. */
@Composable fun SignIcon(s: Sign, color: Color, dp: Int = 24, modifier: Modifier = Modifier) = Canvas(modifier.size(dp.dp)) { sign(s, color) }

private fun DrawScope.sign(s: Sign, c: Color) {
    val u = size.width / 24f
    val pen = Stroke(2f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
    fun line(vararg p: Float, close: Boolean = false) {
        val path = Path().apply { moveTo(p[0] * u, p[1] * u); for (i in 2 until p.size step 2) lineTo(p[i] * u, p[i + 1] * u); if (close) close() }
        drawPath(path, c, style = pen)
    }
    fun dot(x: Float, y: Float, r: Float) = drawCircle(c, r * u, Offset(x * u, y * u))
    fun ring(x: Float, y: Float, r: Float) = drawCircle(c, r * u, Offset(x * u, y * u), style = pen)
    fun box(x: Float, y: Float, w: Float, h: Float, r: Float) = drawRoundRect(c, Offset(x * u, y * u), Size(w * u, h * u), androidx.compose.ui.geometry.CornerRadius(r * u), style = pen)
    fun arc(x: Float, y: Float, r: Float, from: Float, sweep: Float) = drawArc(c, from, sweep, false, Offset((x - r) * u, (y - r) * u), Size(2 * r * u, 2 * r * u), style = pen)
    when (s) {
        Sign.PHOTOS -> { box(3f, 5f, 18f, 14f, 3f); dot(8.5f, 9.8f, 1.7f); line(4f, 17f, 10f, 13f, 13f, 15.5f, 16.5f, 11.5f, 20.5f, 15.5f) }
        Sign.MODULES -> { box(3.5f, 3.5f, 7f, 7f, 2f); box(13.5f, 3.5f, 7f, 7f, 2f); box(3.5f, 13.5f, 7f, 7f, 2f); line(17f, 13.7f, 17f, 20.3f); line(13.7f, 17f, 20.3f, 17f) }
        Sign.MORE -> { dot(5f, 12f, 1.9f); dot(12f, 12f, 1.9f); dot(19f, 12f, 1.9f) }
        Sign.BACK -> line(14.5f, 5f, 7.5f, 12f, 14.5f, 19f)
        Sign.NEXT -> line(9f, 5f, 16f, 12f, 9f, 19f)
        Sign.DOWN -> line(5f, 9f, 12f, 16f, 19f, 9f)
        Sign.EJECT -> { line(5f, 14f, 12f, 5.5f, 19f, 14f, close = true); line(5f, 19f, 19f, 19f) }
        Sign.CHECK -> line(4.5f, 12.5f, 10f, 18f, 19.5f, 6.5f)
        Sign.FIX -> { rotate(45f) { box(8f, 1.5f, 8f, 21f, 4f); line(8f, 9f, 16f, 9f); line(8f, 15f, 16f, 15f) }; dot(12f, 12f, 1f) }
        Sign.CARD -> { line(5f, 21f, 5f, 3f, 14.5f, 3f, 19f, 7.5f, 19f, 21f, close = true); line(9f, 6.5f, 9f, 9.5f); line(12.5f, 6.5f, 12.5f, 9.5f) }
        Sign.UNDO -> { line(8.5f, 4.5f, 4f, 9f, 8.5f, 13.5f); val p = Path().apply { moveTo(4.5f * u, 9f * u); lineTo(14.5f * u, 9f * u); cubicTo(21.5f * u, 9f * u, 21.5f * u, 19.5f * u, 14.5f * u, 19.5f * u); lineTo(10f * u, 19.5f * u) }; drawPath(p, c, style = pen) }
        Sign.CAMERA -> { box(3f, 7f, 18f, 13f, 3f); line(8f, 7f, 9.5f, 4f, 14.5f, 4f, 16f, 7f); ring(12f, 13.3f, 3.6f) }
        Sign.SEARCH -> { ring(10.5f, 10.5f, 6.5f); line(15.5f, 15.5f, 20.5f, 20.5f) }
        Sign.REPORT -> { box(5f, 3f, 14f, 18f, 2.5f); line(9f, 8f, 15f, 8f); line(9f, 12f, 15f, 12f); line(9f, 16f, 12.5f, 16f) }
        Sign.HELP -> { ring(12f, 12f, 9f); line(12f, 11.3f, 12f, 16.5f); dot(12f, 7.8f, 1.2f) }
        Sign.PLAY -> { ring(12f, 12f, 9f); line(10f, 8.5f, 16f, 12f, 10f, 15.5f, close = true) }
        Sign.LAMP -> { arc(12f, 10f, 6.5f, 130f, 280f); line(9f, 16f, 15f, 16f); line(10f, 20f, 14f, 20f) }
        Sign.ADD -> { line(12f, 5f, 12f, 19f); line(5f, 12f, 19f, 12f) }
        Sign.REMOVE -> { line(6f, 6f, 18f, 18f); line(18f, 6f, 6f, 18f) }
        Sign.FILM -> { box(3f, 5f, 18f, 14f, 2f); for (x in listOf(7f, 12f, 17f)) { dot(x, 8f, 0.9f); dot(x, 16f, 0.9f) } }
    }
}
private inline fun DrawScope.rotate(d: Float, block: DrawScope.() -> Unit) { drawContext.canvas.save(); drawContext.transform.rotate(d, center); block(); drawContext.canvas.restore() }
