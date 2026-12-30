package com.au12.mlm.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.toPath
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.au12.mlm.R

/** Neutral greys, and one warm color for what can be pressed. */
class Paint(
    val room: Color, val raised: Color, val line: Color, val ink: Color, val quiet: Color,
    val lamp: Color, val lampInk: Color, val good: Color, val care: Color, val stop: Color, val beam: Color, val dark: Boolean,
)

val Night = Paint(Color(0xFF121416), Color(0xFF1C1F22), Color(0xFF2E3338), Color(0xFFECEDEE), Color(0xFFA0A7AD),
    Color(0xFFF2B84B), Color(0xFF1F1704), Color(0xFF6CC48F), Color(0xFFF0A05A), Color(0xFFF07B6C), Color(0xFF2A2C2B), true)
val Day = Paint(Color(0xFFF4F5F6), Color(0xFFFFFFFF), Color(0xFFD5D9DD), Color(0xFF15181A), Color(0xFF555D64),
    Color(0xFFF0B23C), Color(0xFF1F1704), Color(0xFF1C7F4E), Color(0xFFA9500C), Color(0xFFB93526), Color(0xFFFFFFFF), false)

val LocalPaint = staticCompositionLocalOf { Night }
/** False when the phone is told to hold still, and for pictures. */
val LocalMotion = staticCompositionLocalOf { true }
val paint: Paint @Composable get() = LocalPaint.current

val Barlow = FontFamily(Font(R.font.barlow_medium, FontWeight.Medium), Font(R.font.barlow_semibold, FontWeight.SemiBold), Font(R.font.barlow_bold, FontWeight.Bold))
val Narrow = FontFamily(Font(R.font.barlowcond_bold, FontWeight.Bold))

@Composable fun Room(dark: Boolean = isSystemInDarkTheme(), motion: Boolean = true, content: @Composable () -> Unit) {
    val p = if (dark) Night else Day
    CompositionLocalProvider(LocalPaint provides p, LocalMotion provides motion, LocalTextStyle provides TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Medium, color = p.ink, fontSize = 16.sp, lineHeight = 22.sp)) { content() }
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
    val s by animateFloatAsState(if (down) 0.985f else 1f, tween(90), label = "press")
    Box(
        modifier.scale(s).clip(RoundedCornerShape(12.dp)).background(if (enabled) color else paint.line).clickable(press, null, enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 54.dp).padding(horizontal = 20.dp, vertical = 12.dp), Alignment.Center,
    ) { Text(text, color = if (enabled) ink else paint.quiet, fontWeight = FontWeight.Bold, fontSize = 17.sp, textAlign = TextAlign.Center) }
}

@Composable fun Quiet(text: String, modifier: Modifier = Modifier, color: Color = paint.ink, onClick: () -> Unit) {
    Box(modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 16.dp), Alignment.Center) {
        Text(text, color = color, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
    }
}

@Composable fun Outline(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.clip(RoundedCornerShape(12.dp)).border(BorderStroke(1.5.dp, paint.line), RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 18.dp), Alignment.Center) {
        Text(text, color = paint.ink, fontWeight = FontWeight.SemiBold)
    }
}

@Composable fun Sheet(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(paint.raised), content = content)

@Composable fun Switch(on: Boolean, label: String, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    val x by animateFloatAsState(if (on) 1f else 0f, tween(140), label = "switch")
    val c by animateColorAsState(if (on) paint.lamp else paint.line, label = "switch color")
    val knob = if (on) paint.lampInk else paint.quiet
    Box(Modifier.size(56.dp, 48.dp).toggleable(on, enabled = enabled, role = Role.Switch, onValueChange = onChange).semantics { contentDescription = label }, Alignment.Center) {
        Canvas(Modifier.size(52.dp, 30.dp)) {
            drawRoundRect(c, cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2))
            drawCircle(knob, size.height * 0.34f, Offset(size.height / 2 + (size.width - size.height) * x, size.height / 2))
        }
    }
}

@Composable fun RowItem(icon: Sign, title: String, status: String, dot: Color? = null, danger: Boolean = false, end: Sign = Sign.NEXT, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 68.dp).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        SignBox(icon)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(title, color = if (danger) paint.stop else paint.ink, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (status.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                if (dot != null) Box(Modifier.padding(end = 7.dp).size(8.dp).background(dot, CircleShape))
                Small(status)
            }
        }
        SignIcon(end, paint.quiet, 18)
    }
}
@Composable fun Divider(from: Int = 70) = Box(Modifier.fillMaxWidth().padding(start = from.dp).height(1.dp).background(paint.line))

enum class Sign { PHOTOS, MODULES, MORE, BACK, NEXT, EJECT, CHECK, FIX, CARD, UNDO, CAMERA, SEARCH, REPORT, HELP, PLAY, LAMP, ADD, REMOVE, FILM, DOWN, LOG, UP, LIBRARY, BUNDLE, DISK, SHARE, OUT, FILE, ZIP, PEN, BOOK, PLUG, DOCTOR, KEEP, GEAR, FOLDER, TWO, SPEED, GRIP }

@Composable fun SignBox(s: Sign, color: Color = paint.ink) = Box(Modifier.size(36.dp).background(paint.line.copy(alpha = if (paint.dark) 0.7f else 0.5f), RoundedCornerShape(8.dp)), Alignment.Center) { SignIcon(s, color, 20) }

/** The app's own signs, all drawn with one pen. */
@Composable fun SignIcon(s: Sign, color: Color, dp: Int = 24, modifier: Modifier = Modifier) = Canvas(modifier.size(dp.dp)) { sign(s, color) }

/** The signs with curves, as paths on a grid of 24. */
private val drawn by lazy { mapOf(
    // the lantern of the icon: its handle, hood, glass with the flame, and foot
    Sign.LAMP to "M7.2,11V8.4a4.8,4.8 0 0 1 9.6,0V11M9.4,8.4h5.2l1.9,3.2c.8,2.2 .6,3.8 -.5,6.2h-8c-1.100,-2.400 -1.300,-4 -.5,-6.200zM6.800,21.200h10.400M12,12.800c1.400,1.300 1.300,2.700 0,2.700s-1.400,-1.400 0,-2.700z",
    Sign.LIBRARY to "M4,4v16M9,4v16M13.500,4.600l5.500,15",
    Sign.BUNDLE to "M4,7.500l8,-4l8,4l-8,4zM4,12l8,4l8,-4M4,16.500l8,4l8,-4",
    Sign.DISK to "M4,6c0,-4 16,-4 16,0c0,4 -16,4 -16,0zM4,6v12c0,4 16,4 16,0V6M4,12c0,4 16,4 16,0",
    Sign.SHARE to "M12,15V4M7.500,8L12,3.500L16.500,8M5,13v7h14v-7",
    Sign.OUT to "M9,5H5v14h14v-4M13,4h7v7M20,4l-9,9",
    Sign.FILE to "M6,3h8l4,4v14H6zM14,3v4h4",
    Sign.ZIP to "M4.500,3h15v18h-15zM12,3v2M12,8v2M10.500,13.500h3v3.500h-3z",
    Sign.BOOK to "M12,6.500C10,4.500 6.500,4.200 3.500,4.700v13.600c3,-.5 6.500,-.2 8.500,1.800c2,-2 5.500,-2.300 8.500,-1.800V4.700c-3,-.5 -6.500,-.2 -8.500,1.800zM12,6.500v13.500",
    Sign.PLUG to "M9,3h6v5h-6zM6.500,8h11v13h-11zM10,17.500h4",
    Sign.DOCTOR to "M3,12.500h4l2.500,-7l4.500,13l2.500,-6h4.500",
    Sign.KEEP to "M4,4h13l3,3v13H4zM8,4v5h7V4M8,20v-6h8v6",
    Sign.FOLDER to "M4,18.500v-13h5.500l2,2.500h8.500v10.500z",
    // three sliders
    Sign.GEAR to "M4,6h9M18,6h2M15.500,8.500a2.500,2.500 0 1 0 0,-5a2.500,2.500 0 1 0 0,5zM4,12h2M11,12h9M8.500,14.500a2.500,2.500 0 1 0 0,-5a2.500,2.500 0 1 0 0,5zM4,18h9M18,18h2M15.500,20.500a2.500,2.500 0 1 0 0,-5a2.500,2.500 0 1 0 0,5z",
    Sign.TWO to "M4,4h6.500v16h-6.500zM13.500,4h6.500v16h-6.500zM6,8.500h2.500M15.500,8.500h2.500M15.500,12h2.500M6,12h2.500",
    Sign.SPEED to "M4.500,18.500a9,9 0 1 1 15,0M12,14l4,-5",
    Sign.GRIP to "M5,8.500h14M5,12h14M5,15.500h14",
    Sign.PEN to "M4,20l1,-4.500L16,4.500l3.500,3.500L8.500,19zM13.500,7l3.500,3.500",
).mapValues { listOf(PathParser().parsePathString(it.value).toPath()) } }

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
        Sign.UP -> line(5f, 15f, 12f, 8f, 19f, 15f)
        Sign.LOG -> { box(3f, 4f, 18f, 16f, 2.5f); line(7f, 9f, 10f, 12f, 7f, 15f); line(12.5f, 15f, 17f, 15f) }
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
        Sign.ADD -> { line(12f, 5f, 12f, 19f); line(5f, 12f, 19f, 12f) }
        Sign.REMOVE -> { line(6f, 6f, 18f, 18f); line(18f, 6f, 6f, 18f) }
        Sign.FILM -> { box(3f, 5f, 18f, 14f, 2f); for (x in listOf(7f, 12f, 17f)) { dot(x, 8f, 0.9f); dot(x, 16f, 0.9f) } }
        else -> drawn[s]?.let { d -> scale(u, Offset.Zero) { for (x in d) drawPath(x, c, style = Stroke(2f, cap = StrokeCap.Round, join = StrokeJoin.Round)) } }
    }
}

/** Letters of one width, for the log. */
val Mono = FontFamily.Monospace

private inline fun DrawScope.rotate(d: Float, block: DrawScope.() -> Unit) { drawContext.canvas.save(); drawContext.transform.rotate(d, center); block(); drawContext.canvas.restore() }
