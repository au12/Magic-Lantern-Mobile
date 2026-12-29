package com.au12.mlm.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.au12.mlm.Mood
import kotlin.math.max
import kotlin.math.min

/** What the picture on the first page is about. */
enum class Show { PLUG, INSERT, CARD, BYE }

/**
 * How things are connected, or how the card is doing. The two drawings of the reader are to scale: a phone from the
 * front with its USB-C port in the lower edge, a reader that hangs straight below it, an SD card that goes in from
 * below with its contacts first. They show the movement twice and then stand still.
 */
@Composable fun Stage(show: Show, mood: Mood, label: String, compact: Boolean, modifier: Modifier = Modifier, words: String = "") {
    val p = paint
    val motion = LocalMotion.current
    val measurer = rememberTextMeasurer()
    val go = remember(show) { Animatable(if (motion && (show == Show.PLUG || show == Show.INSERT)) 0f else 1f) }
    LaunchedEffect(show) {
        if (motion && (show == Show.PLUG || show == Show.INSERT)) repeat(2) { go.snapTo(0f); kotlinx.coroutines.delay(500); go.animateTo(1f, tween(900, easing = FastOutSlowInEasing)); kotlinx.coroutines.delay(1400) }
    }
    val mark = remember(mood) { Animatable(if (motion && mood == Mood.VERIFIED) 0f else 1f) }
    LaunchedEffect(mood) { mark.animateTo(1f, tween(300)) }

    Canvas(modifier.semantics { contentDescription = words }) {
        when (show) {
            Show.PLUG, Show.INSERT -> connect(p, show == Show.INSERT, go.value, mood == Mood.UNREADABLE)
            else -> if (compact) single(p, mood, label, mark.value, measurer) else projector(p, show, mood, label, mark.value, measurer)
        }
    }
}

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
            clipBelow(y + READER_H * u - 1f * u) { translate(0f, y + (READER_H + out - CARD_H) * u) { sd(p, u, "", null) } }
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
private fun DrawScope.sd(p: Paint, u: Float, label: String, measurer: TextMeasurer?) {
    val w = CARD_W * u; val h = CARD_H * u; val cut = 4.2f * u; val r = 1.2f * u; val l = -w / 2
    val body = Path().apply {
        moveTo(l + r, 0f); lineTo(l + w - cut, 0f); lineTo(l + w, cut); lineTo(l + w, h - r); quadraticTo(l + w, h, l + w - r, h)
        lineTo(l + r, h); quadraticTo(l, h, l, h - r); lineTo(l, 12.2f * u)
        // the notch that the lock slides in
        lineTo(l + 0.9f * u, 11.6f * u); lineTo(l + 0.9f * u, 6.4f * u); lineTo(l, 5.8f * u); lineTo(l, r); quadraticTo(l, 0f, l + r, 0f); close()
    }
    drawPath(body, if (p.dark) Color(0xFF3F464D) else Color(0xFF3A4147))
    drawPath(body, if (p.dark) Color(0xFF79828A) else Color(0xFF22272B), style = Stroke(0.45f * u))
    drawRoundRect(Color(0xFFD9DDE0), Offset(l - 0.1f * u, 6.6f * u), Size(1.1f * u, 2.3f * u), CornerRadius(0.3f * u))
    // the label
    drawRoundRect(Color(0xFFE9EBED), Offset(l + 2.6f * u, 6f * u), Size(w - 5.2f * u, 21f * u), CornerRadius(0.8f * u))
    drawRect(p.lamp, Offset(l + 2.6f * u, 21.6f * u), Size(w - 5.2f * u, 1.3f * u))
    if (measurer != null && label.isNotEmpty()) text(measurer, label, 16.5f * u, w - 7f * u, 5.2f * u, Color(0xFF1B1F22))
}

/** A CompactFlash card, 43 by 36 mm, as the first EOS 5D uses. */
private fun DrawScope.cf(p: Paint, u: Float, label: String, measurer: TextMeasurer?) {
    val w = 43f * u; val h = 36.4f * u; val l = -w / 2
    drawRoundRect(if (p.dark) Color(0xFF3F464D) else Color(0xFF3A4147), Offset(l, 0f), Size(w, h), CornerRadius(1f * u))
    drawRoundRect(if (p.dark) Color(0xFF79828A) else Color(0xFF22272B), Offset(l, 0f), Size(w, h), CornerRadius(1f * u), style = Stroke(0.45f * u))
    drawRoundRect(Color(0xFFE9EBED), Offset(l + 3f * u, 4f * u), Size(w - 6f * u, 25f * u), CornerRadius(0.8f * u))
    drawRect(p.lamp, Offset(l + 3f * u, 24f * u), Size(w - 6f * u, 1.3f * u))
    if (measurer != null && label.isNotEmpty()) text(measurer, label, 14f * u, w - 8f * u, 7f * u, Color(0xFF1B1F22))
}

private fun DrawScope.text(m: TextMeasurer, s: String, y: Float, room: Float, high: Float, c: Color) {
    var z = high / density / fontScale
    var t = m.measure(s, TextStyle(fontFamily = Narrow, fontWeight = FontWeight.Bold, fontSize = z.sp, color = c), maxLines = 1)
    if (t.size.width > room) { z *= room / t.size.width; t = m.measure(s, TextStyle(fontFamily = Narrow, fontWeight = FontWeight.Bold, fontSize = z.sp, color = c), maxLines = 1) }
    drawText(t, topLeft = Offset(-t.size.width / 2f, y - t.size.height / 2f))
}

// ---- the card

/** Only the card and its state, for where there is little room. */
private fun DrawScope.single(p: Paint, mood: Mood, label: String, mark: Float, m: TextMeasurer) {
    val u = size.height / 38f
    translate(size.width / 2, 2f * u) { cardIn(p, u, mood, label, mark, m) }
}

private fun DrawScope.cardIn(p: Paint, u: Float, mood: Mood, label: String, mark: Float, m: TextMeasurer) {
    val five = label.startsWith("CF ")
    if (five) cf(p, u, label.drop(3), m) else sd(p, u, label, m)
    val w = if (five) 43f else CARD_W; val h = if (five) 36.4f else CARD_H
    badge(p, mood, Offset((w / 2 - 1.5f) * u, (h - 2f) * u), 5.2f * u, mark)
}

private fun DrawScope.badge(p: Paint, mood: Mood, c: Offset, r: Float, a: Float) {
    val color = when (mood) { Mood.PROBLEMS -> p.care; Mood.UNREADABLE -> p.stop; Mood.READY, Mood.VERIFIED -> p.good; Mood.CHECKING, Mood.WRITING -> p.lamp; Mood.UNKNOWN -> return }
    drawCircle(p.room, r * 1.22f, c); drawCircle(color, r, c)
    val ink = if (p.dark || mood == Mood.CHECKING || mood == Mood.WRITING) Color(0xFF14171A) else Color.White
    val pen = Stroke(r * 0.24f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    fun line(vararg q: Float) = drawPath(Path().apply { moveTo(c.x + q[0] * r, c.y + q[1] * r); for (i in 2 until q.size step 2) lineTo(c.x + q[i] * r, c.y + q[i + 1] * r) }, ink, style = pen)
    when (mood) {
        Mood.PROBLEMS -> { line(0f, -0.5f, 0f, 0.1f); drawCircle(ink, r * 0.15f, Offset(c.x, c.y + r * 0.47f)) }
        Mood.UNREADABLE -> { line(-0.36f, -0.36f, 0.36f, 0.36f); line(0.36f, -0.36f, -0.36f, 0.36f) }
        Mood.READY, Mood.VERIFIED -> {
            val b = min(1f, a / 0.4f); val e = max(0f, (a - 0.4f) / 0.6f)
            if (a > 0f) line(-0.46f, 0.02f, -0.46f + 0.33f * b, 0.02f + 0.34f * b)
            if (e > 0f) line(-0.13f, 0.36f, -0.13f + 0.61f * e, 0.36f - 0.7f * e)
        }
        Mood.CHECKING -> { drawCircle(ink, r * 0.33f, Offset(c.x - r * 0.1f, c.y - r * 0.1f), style = pen); line(0.17f, 0.17f, 0.48f, 0.48f) }
        else -> { line(0f, -0.48f, 0f, 0.42f); line(-0.32f, 0.1f, 0f, 0.42f, 0.32f, 0.1f) }
    }
}

/** The old projector that gives Magic Lantern its name, and the card in its light. */
private fun DrawScope.projector(p: Paint, show: Show, mood: Mood, label: String, mark: Float, m: TextMeasurer) {
    val w = size.width; val h = size.height
    val r = min(w * 0.27f, h * 0.36f)
    val c = Offset(w * 0.56f, r * 1.12f + max(0f, (h - r * 2.9f) * 0.4f))
    val k = r / 150f
    val lens = Offset(c.x - r * 1.42f, min(c.y + r * 1.25f, h - 44 * k))
    val lit = if (show == Show.BYE) 0.25f else if (mood == Mood.UNKNOWN) 0.6f else 1f
    // the beam
    val d = c - lens; val len = d.getDistance(); val n = Offset(-d.y / len, d.x / len)
    val beam = Path().apply {
        moveTo(lens.x - n.x * r * 0.07f, lens.y - n.y * r * 0.07f); lineTo(c.x - n.x * r * 0.985f, c.y - n.y * r * 0.985f)
        lineTo(c.x + n.x * r * 0.985f, c.y + n.y * r * 0.985f); lineTo(lens.x + n.x * r * 0.07f, lens.y + n.y * r * 0.07f); close()
    }
    drawPath(beam, Brush.linearGradient(listOf(p.lamp.copy(alpha = 0.34f * lit), p.lamp.copy(alpha = 0.04f)), lens, c))
    val wall = if (p.dark) lerp(p.raised, p.lamp, 0.16f * lit) else lerp(p.raised, p.lamp, 0.13f * lit)
    drawCircle(wall, r, c)
    drawCircle(p.lamp.copy(alpha = 0.5f * lit), r, c, style = Stroke(1.6f * k))
    lantern(p, lens, k)
    val u = r * 1.42f / 36f
    val z = if (label.startsWith("CF ")) u * 0.8f else u // the wider card fits the light, too
    translate(c.x, c.y - (if (z == u) 16.5f else 18.2f) * z) { cardIn(p, z, mood, label, mark, m) }
}

private fun DrawScope.lantern(p: Paint, lens: Offset, k: Float) {
    val iron = if (p.dark) Color(0xFF454C53) else Color(0xFF4A5158); val light = if (p.dark) Color(0xFF5B636B) else Color(0xFF636B73)
    val brass = Color(0xFFB98A45); val deep = Color(0xFF856030)
    translate(lens.x, lens.y) {
        rotate(-24f, Offset.Zero) {
            drawRoundRect(deep, Offset(-40 * k, -11 * k), Size(30 * k, 22 * k), CornerRadius(2 * k))
            drawRoundRect(brass, Offset(-16 * k, -14 * k), Size(14 * k, 28 * k), CornerRadius(2 * k))
            drawRoundRect(p.lamp, Offset(-3 * k, -11 * k), Size(4 * k, 22 * k), CornerRadius(2 * k))
        }
        val x = -92 * k; val y = -24 * k
        drawRect(iron, Offset(x + 21 * k, y - 26 * k), Size(16 * k, 32 * k))
        drawRoundRect(light, Offset(x + 17 * k, y - 31 * k), Size(24 * k, 7 * k), CornerRadius(2 * k))
        drawPath(Path().apply { moveTo(x + 3 * k, y + 7 * k); lineTo(x + 14 * k, y - 4 * k); lineTo(x + 44 * k, y - 4 * k); lineTo(x + 55 * k, y + 7 * k); close() }, light)
        drawRoundRect(iron, Offset(x, y + 6 * k), Size(58 * k, 48 * k), CornerRadius(3 * k))
        drawRoundRect(brass, Offset(x - 3 * k, y + 52 * k), Size(64 * k, 5 * k), CornerRadius(2 * k))
        val o = Offset(x + 27 * k, y + 29 * k)
        drawCircle(brass, 14 * k, o); drawCircle(Color(0xFF33230F), 11 * k, o)
        drawPath(Path().apply {
            moveTo(o.x, o.y - 8 * k); cubicTo(o.x + 7 * k, o.y - 1 * k, o.x + 5.5f * k, o.y + 7 * k, o.x, o.y + 7 * k)
            cubicTo(o.x - 5.5f * k, o.y + 7 * k, o.x - 7 * k, o.y - 1 * k, o.x, o.y - 8 * k); close()
        }, p.lamp)
    }
}
