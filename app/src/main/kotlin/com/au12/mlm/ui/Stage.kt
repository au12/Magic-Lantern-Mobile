package com.au12.mlm.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.toPath
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import com.au12.mlm.Mood
import com.au12.mlm.UiState
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** What the picture is about. [ALONE]: the lantern and an empty opening, before there is a card. */
enum class Show { ALONE, PLUG, INSERT, CARD, BYE }

/** What the lantern and the badge say about the card. */
enum class Act(val light: Float) { IDLE(.35f), LOOK(.8f), PLUS(.75f), DONE(1f), CARE(.9f), STOP(.45f), WRITE(1f), SIGN(1f) }

internal fun act(s: UiState) = when (s.mood) {
    Mood.UNKNOWN -> Act.IDLE; Mood.CHECKING -> Act.LOOK; Mood.WRITING -> Act.WRITE; Mood.PROBLEMS -> Act.CARE; Mood.UNREADABLE -> if (s.card?.empty == true || s.card?.adopted == true) Act.IDLE else Act.STOP; Mood.VERIFIED -> Act.DONE
    Mood.READY -> if (s.card?.lantern != true) Act.PLUS else if (s.card.off || s.card.installed == null) Act.CARE else Act.DONE
}

/** What has moved already, so that it doesn't again whenever somebody comes back to the page. */
class Once { var card = false; var done = false }
val LocalOnce = staticCompositionLocalOf { Once() }

/**
 * How things are connected, or how the card is doing. The two drawings of the reader are to scale: a phone from the
 * front with its USB-C port in the lower edge, a reader that hangs straight below it, an SD card that goes in from
 * below with its contacts first. They show the movement twice and then stand still.
 *
 * The others are the app's sign come to life: its lantern throws its light through an aperture onto the card. [label] is
 * how large the card is, and “CF” before it makes it a CompactFlash card. Everything that moves is only drawn anew.
 */
@Composable fun Stage(show: Show, act: Act, label: String, modifier: Modifier = Modifier, words: String = "", progress: Float? = null) {
    val p = paint
    val motion = LocalMotion.current
    val once = LocalOnce.current
    val measurer = rememberTextMeasurer(); val density = LocalDensity.current
    val moving = show == Show.PLUG || show == Show.INSERT
    val go = remember(show) { Animatable(if (motion && moving) 0f else 1f) }
    LaunchedEffect(show) { if (motion && moving) repeat(2) { go.snapTo(0f); delay(500); go.animateTo(1f, tween(900, easing = FastOutSlowInEasing)); delay(1400) } }

    val new = motion && show == Show.CARD && !once.card
    // the leaves open once when a card comes in, and the light comes up with them
    val open = remember(show) { Animatable(if (new) .25f else 1f) }
    val light = remember { Animatable(if (new) 0f else act.light) }
    LaunchedEffect(show) { if (show == Show.CARD) once.card = true else if (show == Show.ALONE) once.card = false; open.animateTo(1f, tween(700, easing = FastOutSlowInEasing)) }
    LaunchedEffect(show, act) { light.animateTo(if (show == Show.BYE) .12f else act.light, tween(if (motion) 700 else 0)) }
    // the card slides out when it may be taken out
    val out = remember { Animatable(if (show == Show.BYE && !motion) 1f else 0f) }
    LaunchedEffect(show) { if (show == Show.BYE) out.animateTo(1f, tween(if (motion) 1100 else 0, 350, FastOutSlowInEasing)) else out.snapTo(0f) }
    // when it is done, the check draws itself, and some stars leave the lantern
    val burst = remember(act) { Animatable(if (motion && act == Act.DONE && !once.done) 0f else 1f) }
    LaunchedEffect(act) { if (act == Act.DONE) once.done = true else if (act == Act.WRITE || act == Act.LOOK) once.done = false; burst.animateTo(1f, tween(1300, easing = LinearEasing)) }
    val time = remember { mutableLongStateOf(0L) }
    if (motion && !moving) LaunchedEffect(Unit) { val from = withFrameNanos { it }; while (true) withFrameNanos { val t = (it - from) / 1_000_000; if (t - time.longValue >= 30) time.longValue = t } } // thirty times a second is enough, and easy on the battery

    val cf = label.startsWith("CF ")
    val size = label.removePrefix("CF ")
    val number = remember(size, density) { letters(measurer, density, size.substringBefore(' '), if (cf) 9.6f else 7.2f, if (cf) 28f else 17.5f, Color(0xFF1B1F22)) }
    val unit = remember(size, density) { letters(measurer, density, size.substringAfter(' ', ""), if (cf) 4.6f else 3.4f, 17f, Color(0xFF59626A)) }
    Canvas(modifier.semantics { contentDescription = words }) {
        if (moving) connect(p, show == Show.INSERT, go.value, act == Act.STOP)
        else scene(p, act, if (show == Show.CARD || show == Show.BYE) (if (cf) 2 else 1) else 0, number, unit, light.value, open.value, out.value, burst.value, if (motion) time.longValue / 1000f else -1f, progress)
    }
}

/** Letters [high] units large. Measured eight times as large, so that they stay sharp. */
private class Letters(val text: TextLayoutResult, val scale: Float)
private fun letters(m: TextMeasurer, d: Density, s: String, high: Float, room: Float, c: Color): Letters? {
    if (s.isEmpty()) return null
    val t = m.measure(s, TextStyle(fontFamily = Narrow, fontWeight = FontWeight.Bold, fontSize = with(d) { (high * 8).toSp() }, color = c), maxLines = 1, softWrap = false)
    return Letters(t, min(1 / 8f, room / t.size.width))
}
private fun DrawScope.put(l: Letters?, y: Float) { if (l != null) scale(l.scale, Offset.Zero) { drawText(l.text, topLeft = Offset(-l.text.size.width / 2f, y / l.scale - l.text.size.height / 2f)) } }

// ---- the reader. One unit is a millimeter

private const val PHONE_W = 79f; private const val PHONE_H = 62f; private const val PLUG_H = 7f
private const val READER_W = 28f; private const val READER_H = 45f; private const val CARD_W = 24f; private const val CARD_H = 32f

private fun DrawScope.connect(p: Paint, insert: Boolean, a: Float, stuck: Boolean) {
    val travel = 20f
    val high = PHONE_H + READER_H + (if (insert) CARD_H * 0.36f + travel else travel) + 6f
    val u = min(size.height / high, size.width / (PHONE_W + 30f))
    val x = size.width / 2; val top = (size.height - high * u) / 2
    val edge = if (p.dark) Color(0xFF6B737A) else Color(0xFF7A828A)
    val metal = if (p.dark) Color(0xFFB8BEC4) else Color(0xFF9BA2A9)
    val case = if (p.dark) Color(0xFF363C42) else Color(0xFF454C53)
    val pen = 1.1f * u
    translate(x, top) {
        // the lower part of a phone, seen from the front
        val w = PHONE_W * u; val h = PHONE_H * u; val r = 10f * u
        val outline = Path().apply { moveTo(-w / 2, 0f); lineTo(-w / 2, h - r); quadraticTo(-w / 2, h, -w / 2 + r, h); lineTo(w / 2 - r, h); quadraticTo(w / 2, h, w / 2, h - r); lineTo(w / 2, 0f) }
        val fade = Brush.verticalGradient(listOf(Color.Transparent, p.raised), 0f, h * 0.7f)
        drawPath(Path().apply { addPath(outline); close() }, fade)
        drawPath(outline, Brush.verticalGradient(listOf(Color.Transparent, edge), 0f, h * 0.7f), style = Stroke(pen))
        val b = 3.2f * u // the glass begins a little inside
        val glass = Path().apply { moveTo(-w / 2 + b, 0f); lineTo(-w / 2 + b, h - r); quadraticTo(-w / 2 + b, h - b, -w / 2 + r, h - b); lineTo(w / 2 - r, h - b); quadraticTo(w / 2 - b, h - b, w / 2 - b, h - r); lineTo(w / 2 - b, 0f) }
        drawPath(glass, Brush.verticalGradient(listOf(Color.Transparent, edge.copy(alpha = 0.45f)), 0f, h * 0.7f), style = Stroke(pen * 0.6f))
        // the bar for gestures, which every such phone shows there
        drawRoundRect(edge.copy(alpha = 0.6f), Offset(-11f * u, h - 8f * u), Size(22f * u, 1.2f * u), CornerRadius(u))
        // the port, in the middle of the lower edge
        drawRoundRect(p.room, Offset(-4.6f * u, h - 1.6f * u), Size(9.2f * u, 3.2f * u), CornerRadius(1.6f * u))
        drawRoundRect(edge, Offset(-4.6f * u, h - 1.6f * u), Size(9.2f * u, 3.2f * u), CornerRadius(1.6f * u), style = Stroke(pen * 0.7f))

        // the reader, with its plug upwards
        val gap = if (insert) 0f else (1 - a) * travel * u
        val y = h + gap + 0.8f * u
        clipBelow(h) {
            drawRoundRect(metal, Offset(-4.2f * u, y - PLUG_H * u), Size(8.4f * u, (PLUG_H + 1) * u), CornerRadius(1.4f * u))
        }
        if (insert) {
            // the card goes in from below. A third of it stays outside
            val out = CARD_H * 0.36f + (1 - a) * travel
            clipBelow(y + READER_H * u - 1f * u) { translate(0f, y + (READER_H + out - CARD_H) * u) { sd(u) } }
        }
        drawRoundRect(case, Offset(-READER_W / 2 * u, y), Size(READER_W * u, READER_H * u), CornerRadius(3.5f * u))
        drawRoundRect(edge, Offset(-READER_W / 2 * u, y), Size(READER_W * u, READER_H * u), CornerRadius(3.5f * u), style = Stroke(pen * 0.7f))
        // its slot, in the lower edge
        drawRoundRect(Color(0xFF0B0D0E), Offset(-(CARD_W / 2 + 0.9f) * u, y + (READER_H - 1.5f) * u), Size((CARD_W + 1.8f) * u, 1.9f * u), CornerRadius(0.7f * u))
        val on = insert || a > 0.98f
        drawCircle(if (stuck) p.stop else if (on) p.good else p.quiet.copy(alpha = 0.5f), 1.1f * u, Offset(0f, y + 7f * u))
    }
}

private inline fun DrawScope.clipBelow(y: Float, block: DrawScope.() -> Unit) {
    drawContext.canvas.save(); drawContext.canvas.clipRect(-10_000f, y, 10_000f, 10_000f); block(); drawContext.canvas.restore()
}

/**
 * An SD card from its labelled side, 24 by 32 mm, its upper edge at zero and its middle at x = 0: the cut corner at the
 * top right, the lock on the left. The contacts are on the other side, so they aren't seen.
 */
private val sdFront by lazy { val w = 24f; val h = 32f; val cut = 4.2f; val r = 1.2f; val l = -12f
    Path().apply {
        moveTo(l + r, 0f); lineTo(l + w - cut, 0f); lineTo(l + w, cut); lineTo(l + w, h - r); quadraticTo(l + w, h, l + w - r, h)
        lineTo(l + r, h); quadraticTo(l, h, l, h - r); lineTo(l, 12.2f); lineTo(l + 0.9f, 11.6f); lineTo(l + 0.9f, 6.4f); lineTo(l, 5.8f); lineTo(l, r); quadraticTo(l, 0f, l + r, 0f); close()
    } }
private fun DrawScope.sd(u: Float, number: Letters? = null, unit: Letters? = null, fill: Float? = null) = scale(u, Offset.Zero) {
    drawPath(sdFront, Brush.linearGradient(listOf(Color(0xFF4A525A), Color(0xFF262B30)), Offset(-12f, 0f), Offset(12f, 32f)))
    drawPath(sdFront, Color(0xFF8B949C), style = Stroke(0.4f))
    drawRoundRect(Color(0xFFD9DDE0), Offset(-12.1f, 6.7f), Size(1.1f, 2.4f), CornerRadius(0.3f))
    paper(-9.6f, 6f, 19.2f, 21f, 16f, fill)
    translate(0f, 12.6f) { put(number, 0f) }; put(unit, 18.4f)
}
/** A CompactFlash card, 43 by 36 mm, as the first EOS 5D uses: two metal plates in a frame. */
private fun DrawScope.cf(u: Float, number: Letters?, unit: Letters?, fill: Float?) = scale(u, Offset.Zero) {
    drawRoundRect(Brush.linearGradient(listOf(Color(0xFF4A525A), Color(0xFF262B30)), Offset(-21f, 0f), Offset(21f, 36f)), Offset(-21.4f, 0f), Size(42.8f, 36.4f), CornerRadius(1f))
    drawRoundRect(Color(0xFF8B949C), Offset(-21.4f, 0f), Size(42.8f, 36.4f), CornerRadius(1f), style = Stroke(0.45f))
    drawLine(Color(0xFF14171A), Offset(-21f, 3.4f), Offset(21f, 3.4f), 0.4f)
    paper(-17.5f, 6.6f, 35f, 24f, 18.4f, fill)
    translate(0f, 14f) { put(number, 0f) }; put(unit, 20.4f)
}
/** The label: a stripe of the lamp's color, and below it how much is written. */
private fun DrawScope.paper(x: Float, y: Float, w: Float, h: Float, stripe: Float, fill: Float?) {
    drawRoundRect(Color(0xFFEEF0F1), Offset(x, y), Size(w, h), CornerRadius(0.8f))
    drawRect(Color(0xFFF2B749), Offset(x, y + stripe), Size(w, 1.2f))
    if (fill != null) drawRect(Color(0xFFF2B749), Offset(x + 1.2f, y + h - 2.5f), Size((w - 2.4f) * fill.coerceIn(0f, 1f), 1.5f))
}

// ---- the scene: the icon's lantern, its beam, and the card in a thin ring of nine leaves. 390 by 300 units

private fun shape(d: String) = PathParser().parsePathString(d).toPath()
// the lantern as in tools/icon.py, its flame at 54, 60
private val handle by lazy { shape("M45.2,58.5V52C45.2,38.5 62.8,38.5 62.8,52V58.5") }
private val hood by lazy { shape("M52,45.3h4v2.2h-4zM49.2,47.2h9.6l2.6,4.4h-14.8z") }
private val globe by lazy { shape("M48.3,51.6h11.4c2.4,3.6 2.8,6 2.8,8.2s-.6,4.6 -2.3,7.4h-12.4c-1.7,-2.8 -2.3,-5.2 -2.3,-7.4s.4,-4.6 2.8,-8.2z") }
private val foot by lazy { shape("M46.2,67.2h15.6v2.6h-15.6zM47.4,69.8h13.2l1.6,4.6a1.2,1.2 0 0 1 -1.2,1.6h-14a1.2,1.2 0 0 1 -1.2,-1.6z") }
private fun flame(x: Float, y: Float, s: Float) = Path().apply {
    fun c(a: Float, b: Float, d: Float, e: Float, f: Float, g: Float) = cubicTo(x + a * s, y + b * s, x + d * s, y + e * s, x + f * s, y + g * s)
    moveTo(x, y - 17 * s); c(3f, -9f, 11f, -5f, 11f, 4.5f); c(11f, 11.5f, 6f, 16f, 0f, 16f); c(-6f, 16f, -11f, 11.5f, -11f, 4.5f)
    c(-11f, -.5f, -8f, -3f, -6f, -6.5f); c(-5.4f, -3.6f, -4.4f, -2.2f, -3f, -1.6f); c(-3.6f, -7f, -2.4f, -13f, 0f, -17f); close()
}
private val fire by lazy { flame(54f, 60f, .36f) }
private val core by lazy { flame(54f, 61.6f, .2f) }
/** A star around zero, of size 1. */
private val star by lazy { Path().apply { val k = .16f; moveTo(0f, -1f); quadraticTo(k, -k, 1f, 0f); quadraticTo(k, k, 0f, 1f); quadraticTo(-k, k, -1f, 0f); quadraticTo(-k, -k, 0f, -1f); close() } }
private val INK = Color(0xFF15181B); private val EDGE = Color(0xFFE9A23A)

private const val CX = 200f; private const val CY = 134f; private const val R = 122f; private const val LX = 58f; private const val LY = 268f; private const val LS = 2.6f
private const val HALF = 10.2f // half of the beam where it leaves the glass
private val far = kotlin.math.hypot(CX - LX, CY - LY)
private val along = Offset((CX - LX) / far, (CY - LY) / far); private val across = Offset(-along.y, along.x)
/** From the glass to where it touches the ring on both sides. */
private val beam by lazy {
    val e = R * R / far; val k = kotlin.math.sqrt(R * R - e * e); val c = Offset(CX, CY); val l = Offset(LX, LY)
    val a = c - along * e + across * k; val b = c - along * e - across * k
    Path().apply { (l + across * HALF).let { moveTo(it.x, it.y) }; lineTo(a.x, a.y); lineTo(b.x, b.y); (l - across * HALF).let { lineTo(it.x, it.y) }; close() }
}
private fun corners(open: Float) = List(9) { val a = Math.toRadians(-10.0 + it * 40.0); val r = R * open / cos(Math.PI / 9); Offset((r * cos(a)).toFloat(), (r * sin(a)).toFloat()) }
/** Nine leaves around an opening. Each edge runs on to the rim, as in a real one. */
private fun leaves(open: Float): List<Path> {
    val q = corners(open)
    fun on(a: Offset, b: Offset): Offset { val d = (b - a) / (b - a).getDistance(); val m = a.x * d.x + a.y * d.y; return a + d * (-m + kotlin.math.sqrt(max(0f, m * m - a.getDistanceSquared() + R * R * 1.3f))) }
    return List(9) { i -> val a = q[i]; val b = q[(i + 1) % 9]; val c = on(a, b); val d = on(q[(i + 8) % 9], a); Path().apply { moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(c.x, c.y); lineTo((c.x + d.x) * .8f, (c.y + d.y) * .8f); lineTo(d.x, d.y); close() } }
}
private val opened by lazy { leaves(.8f) }
private val inner by lazy { Path().apply { corners(.8f).forEachIndexed { i, c -> if (i == 0) moveTo(c.x, c.y) else lineTo(c.x, c.y) }; close() } }
private val lens by lazy { Path().apply { addOval(Rect(Offset.Zero, R)) } }

/** Motes of light in the beam: when each one leaves, how far from the middle, how large and how bright. The same ones each time. */
private val motes by lazy { val r = kotlin.random.Random(7); List(34) { floatArrayOf(r.nextFloat(), r.nextFloat() * 1.5f - .75f, .8f + r.nextFloat() * 1.2f, .5f + r.nextFloat() * .5f, .75f + r.nextFloat() * .5f) } }
private val sky = listOf(floatArrayOf(-42f, -56f, 7f), floatArrayOf(-52f, 2f, 4.5f), floatArrayOf(-8f, -84f, 5f), floatArrayOf(58f, 34f, 5f))

/** [time] in seconds, or below zero if nothing moves. [card]: none, SD or CompactFlash. */
private fun DrawScope.scene(p: Paint, act: Act, card: Int, number: Letters?, unit: Letters?, light: Float, open: Float, out: Float, burst: Float, time: Float, progress: Float?) {
    val k = min(size.width / 384f, size.height / 304f)
    val still = time < 0f; val t = max(0f, time)
    // two slow waves and a quick one make a calm flame
    val flicker = if (still) 0f else sin(t * 5.1f) * .5f + sin(t * 8.3f + 1f) * .3f + sin(t * 17f) * .2f
    val lit = light * (1f + flicker * .035f)
    fun glow(c: Color, a: Float) = c.copy(alpha = (a * lit).coerceIn(0f, 1f))
    translate((size.width - 384f * k) / 2, (size.height - 304f * k) / 2) { scale(k, Offset.Zero) {
        val c = Offset(CX, CY); val l = Offset(LX, LY)
        val soft = if (p.dark) 1f else .8f
        drawCircle(Brush.radialGradient(.72f to glow(Color(0xFFF6B94B), .38f * soft), 1f to Color(0x00F6B94B), center = c, radius = R * 1.32f), R * 1.32f, c)
        val ray = Brush.linearGradient(0f to glow(Color(0xFFFFD98C), .95f), .35f to glow(Color(0xFFFFC04D), .55f), 1f to glow(Color(0xFFFFB53E), .14f), start = l, end = c)
        drawPath(beam, ray, alpha = .22f, style = Stroke(9f, join = StrokeJoin.Round)); drawPath(beam, ray, alpha = .3f, style = Stroke(4f, join = StrokeJoin.Round)); drawPath(beam, ray)
        translate(CX, CY) {
            drawCircle(if (p.dark) Color(0xFF14100A) else lerp(Color(0xFF14100A), Color(0xFFB8741C), light.coerceIn(0f, 1f)), R, Offset.Zero)
            drawCircle(Brush.radialGradient(0f to glow(Color(0xFFFFE6AE), .95f), .55f to glow(Color(0xFFFFBE4A), .85f), 1f to glow(Color(0xFFC96F12), .8f), center = Offset.Zero, radius = R), R, Offset.Zero)
            clipPath(lens) { for (f in if (open >= 1f) opened else leaves(.8f * open)) { drawPath(f, STEEL); drawPath(f, Color(0xFF07080A), style = Stroke(1f)) } }
            if (open >= 1f) drawPath(inner, glow(Color(0xFFFFD98C), .75f), style = Stroke(1.4f, join = StrokeJoin.Round))
            drawCircle(Color(0xFF6B737A), R, Offset.Zero, style = Stroke(2.4f))
            if (progress != null) {
                val at = Offset(-R - 7f, -R - 7f); val s = Size(2 * R + 14f, 2 * R + 14f)
                drawCircle(p.line, R + 7f, Offset.Zero, style = Stroke(5f))
                if (progress > 0f) drawArc(Color(0xFFF6B94B), -90f, 360f * progress.coerceIn(0f, 1f), false, at, s, style = Stroke(5f, cap = StrokeCap.Round))
            }
        }
        drawCircle(Brush.radialGradient(0f to glow(Color(0xFFFFC04D), .75f), .4f to glow(Color(0xFFF6A733), .28f), 1f to Color(0x00F6A733), center = l, radius = 34f * LS), 34f * LS, l)
        val w = if (card == 2) 21.4f * 2.95f else 12f * 4.13f; val h = if (card == 2) 18.2f * 2.95f else 16f * 4.13f
        if (card > 0 && out < 1f) {
            val u = if (card == 2) 2.95f else 4.13f
            val come = ((open - .25f) / .75f).coerceIn(0f, 1f)
            translate(CX, CY - h + out * 130f) {
                val shown = (1f - out) * come
                if (shown < 1f) drawContext.canvas.saveLayer(Rect(-w - 10f, -10f, w + 10f, 2 * h + 10f), androidx.compose.ui.graphics.Paint().apply { alpha = shown })
                for ((d, a) in listOf(4.5f to .14f, 2.5f to .2f)) translate(d * .8f, d) { if (card == 2) drawRoundRect(Color.Black.copy(alpha = a), Offset(-w, 0f), Size(2 * w, 2 * h), CornerRadius(3f)) else scale(u, Offset.Zero) { drawPath(sdFront, Color.Black.copy(alpha = a)) } }
                if (card == 2) cf(u, number, unit, progress.takeIf { act == Act.WRITE }) else sd(u, number, unit, progress.takeIf { act == Act.WRITE })
                if (act == Act.LOOK) { // a line of light, down and up again
                    val y = 2 * h * (if (still) .62f else .5f - .5f * cos(t * 2.1f))
                    val down = still || sin(t * 2.1f) > 0f
                    clipRect(-w, 0f, w, 2 * h) {
                        val far = if (down) y - 30f else y + 30f
                        drawRect(Brush.verticalGradient(0f to Color(0x00F6B94B), 1f to Color(0xC0F6B94B), startY = far, endY = y), Offset(-w, min(far, y)), Size(2 * w, 30f))
                        drawRect(Color(0xFFFFF1CC), Offset(-w, y - 1.4f), Size(2 * w, 2.8f))
                    }
                }
                if (shown < 1f) drawContext.canvas.restore()
            }
            if (out == 0f && open >= 1f) badge(p, act, Offset(CX + w - 1f, CY + h - 4f), 17f, burst)
        }
        lantern(lit, flicker)
        // light that drifts up the beam, and into the card while something is written
        if (light > .5f) {
            val busy = act == Act.WRITE; val n = if (busy) 34 else 17; val pace = if (busy) .42f else .09f
            for (i in 0 until n) {
                val m = motes[i]; val f = (m[0] + t * pace * m[4]) % 1f
                val d = .14f + f * (if (busy) .72f else .42f)
                val side = (HALF + (R * .95f - HALF) * d) * m[1] * (if (busy) 1f - .6f * f else 1f)
                val at = l + along * (far * d) + across * side
                if (kotlin.math.abs(at.x - CX) < w + 4f && kotlin.math.abs(at.y - CY) < h + 4f) continue
                drawCircle(Color(0xFFFFF1CC), m[2], at, m[3] * lit.coerceAtMost(1f) * min(1f, min(f, 1f - f) * 6f))
            }
            for ((i, s) in sky.withIndex()) { val tw = if (still) 1f else .72f + .28f * sin(t * 1.3f + i * 1.9f); spark(l + Offset(s[0], s[1]), s[2] * (.85f + .15f * tw), tw, p) }
        }
        if (burst < 1f) for (i in 0 until 9) { // once, when all is well
            val a = Math.toRadians(-200.0 + i * 27.5); val e = 1f - (1f - burst) * (1f - burst)
            spark(l + Offset((cos(a) * (34f + 62f * e)).toFloat(), (sin(a) * (40f + 66f * e) - 8f).toFloat()), 3f + 4f * sin(burst * Math.PI.toFloat()) + (i % 3), sin(burst * Math.PI.toFloat()), p)
        }
    } }
}
private val STEEL = Brush.linearGradient(listOf(Color(0xFF4A525A), Color(0xFF1C2024)), Offset(-90f, -90f), Offset(90f, 90f))
private fun DrawScope.spark(at: Offset, r: Float, a: Float, p: Paint) = translate(at.x, at.y) { scale(r, Offset.Zero) { drawPath(star, if (p.dark) Color(0xFFFFF6DC) else Color(0xFFE39A1E), a.coerceIn(0f, 1f)) } }

private fun DrawScope.lantern(lit: Float, flicker: Float) = translate(LX, LY) { scale(LS, Offset.Zero) { translate(-54f, -60f) {
    val line = Stroke(1.1f, join = StrokeJoin.Round)
    drawPath(handle, EDGE, style = Stroke(2.7f, cap = StrokeCap.Round)); drawPath(hood, EDGE, style = line); drawPath(foot, EDGE, style = line)
    drawPath(handle, INK, style = Stroke(1.7f, cap = StrokeCap.Round)); drawPath(hood, INK); drawPath(foot, INK)
    val g = min(1f, .25f + lit) // the glass is never quite dark
    drawPath(globe, Brush.radialGradient(0f to lerp(Color(0xFF7A6B4C), Color(0xFFFFF7DF), g), .5f to lerp(Color(0xFF5E4A24), Color(0xFFFFD067), g), 1f to lerp(Color(0xFF3F2A0C), Color(0xFFEE8B1F), g), center = Offset(54f, 60f), radius = 11f))
    val low = .55f + .45f * min(1f, lit * 2.2f) // a low flame is a small one
    scale(low * (1f - flicker * .02f), low * (1f + flicker * .05f), Offset(54f, 65.5f)) { drawPath(fire, Color(0xFFC4570C)); drawPath(core, Color(0xFFFFF3CF)) }
} } }

private fun DrawScope.badge(p: Paint, act: Act, c: Offset, r: Float, a: Float) {
    val color = when (act) { Act.CARE -> if (p.dark) Color(0xFFF2B749) else p.care; Act.STOP -> p.stop; Act.DONE -> p.good; Act.LOOK, Act.WRITE -> p.lamp; Act.PLUS -> if (p.dark) Color(0xFFC9CED3) else Color(0xFF555D64); Act.IDLE, Act.SIGN -> return }
    drawCircle(p.room, r * 1.2f, c); drawCircle(color, r, c)
    val ink = if (p.dark || act == Act.LOOK || act == Act.WRITE) Color(0xFF14171A) else Color.White
    val pen = Stroke(r * 0.24f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    fun line(vararg q: Float) = drawPath(Path().apply { moveTo(c.x + q[0] * r, c.y + q[1] * r); for (i in 2 until q.size step 2) lineTo(c.x + q[i] * r, c.y + q[i + 1] * r) }, ink, style = pen)
    when (act) {
        Act.CARE -> { line(0f, -0.5f, 0f, 0.1f); drawCircle(ink, r * 0.15f, Offset(c.x, c.y + r * 0.47f)) }
        Act.STOP -> { line(-0.36f, -0.36f, 0.36f, 0.36f); line(0.36f, -0.36f, -0.36f, 0.36f) }
        Act.PLUS -> { line(0f, -0.45f, 0f, 0.45f); line(-0.45f, 0f, 0.45f, 0f) }
        Act.DONE -> {
            val q = min(1f, a * 2.6f); val b = min(1f, q / 0.4f); val e = max(0f, (q - 0.4f) / 0.6f)
            if (q > 0f) line(-0.46f, 0.02f, -0.46f + 0.33f * b, 0.02f + 0.34f * b)
            if (e > 0f) line(-0.13f, 0.36f, -0.13f + 0.61f * e, 0.36f - 0.7f * e)
        }
        Act.LOOK -> { drawCircle(ink, r * 0.33f, Offset(c.x - r * 0.1f, c.y - r * 0.1f), style = pen); line(0.17f, 0.17f, 0.48f, 0.48f) }
        else -> { line(0f, -0.48f, 0f, 0.42f); line(-0.32f, 0.1f, 0f, 0.42f, 0.32f, 0.1f) }
    }
}
