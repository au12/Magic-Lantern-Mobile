package com.au12.mlm.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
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
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** What the lantern shows in its circle of light. */
enum class Show { PLUG, INSERT, CARD, BYE }

/**
 * The old projector that gives Magic Lantern its name throws its light on the wall, and in it is the card: with a face,
 * because it is easier to see from a face than from a word how a card is doing.
 */
@Composable fun Stage(show: Show, mood: Mood, label: String, progress: Float?, modifier: Modifier = Modifier, words: String = "") {
    val p = paint
    val motion = LocalMotion.current
    val measurer = rememberTextMeasurer()
    // one clock for everything that goes on and on, in seconds
    var t by remember { mutableFloatStateOf(1.2f) }
    if (motion) LaunchedEffect(Unit) { val start = withFrameNanos { it }; while (true) withFrameNanos { t = 1.2f + (it - start) / 1e9f } }

    val here = remember { Animatable(if (show == Show.CARD) 1f else 0f) }
    LaunchedEffect(show) {
        if (!motion) here.snapTo(if (show == Show.CARD) 1f else 0f)
        else if (show == Show.CARD) here.animateTo(1f, spring(0.55f, 180f)) else here.animateTo(0f, tween(260))
    }
    val hop = remember { Animatable(0f) }
    val turn = remember { Animatable(0f) }
    val paper = remember { Animatable(if (motion) 1f else if (mood == Mood.PROUD) 0.35f else 1f) }
    LaunchedEffect(mood) {
        if (!motion) { paper.snapTo(if (mood == Mood.PROUD) 0.3f else 1f); return@LaunchedEffect }
        if (mood == Mood.PROUD) {
            launch { paper.snapTo(0f); paper.animateTo(1f, tween(2600, easing = LinearEasing)) }
            repeat(2) { hop.animateTo(1f, tween(190, easing = FastOutSlowInEasing)); hop.animateTo(0f, tween(170, easing = FastOutLinearInEasing)) }
        } else if (mood == Mood.WORRIED) repeat(3) { turn.animateTo(5f, tween(70)); turn.animateTo(-5f, tween(70)); turn.animateTo(0f, tween(70)) }
    }
    val scope = rememberCoroutineScope()
    val glow by animateFloatAsState(if (show == Show.BYE) 0.35f else if (mood == Mood.SLEEPY) 0.8f else 1f, tween(500), label = "glow")
    val bits = remember { Random(4).let { r -> List(46) { Bit(r.nextFloat(), r.nextFloat(), r.nextFloat(), r.nextInt(5), r.nextFloat()) } } }

    Canvas(modifier.semantics { contentDescription = words }.clickable(remember { MutableInteractionSource() }, null) {
        if (motion) scope.launch { hop.animateTo(0.5f, tween(120)); hop.animateTo(0f, spring(0.35f, 300f)) }
    }) {
        val w = size.width; val h = size.height
        val r = min(w * 0.36f, h * 0.40f)
        val k = r / 150f
        // lantern and light stay together, in the middle of the room there is
        val far = min(h - 50 * k - r * 1.1f, r * 2.05f)
        val top = r * 1.1f + max(0f, (h - 50 * k - r * 1.1f - far) * 0.55f)
        val c = Offset(w * 0.5f + r * 0.22f, top)
        val lens = Offset(w * 0.5f - r * 0.62f, top + far)
        val flicker = 1f + if (motion) 0.03f * sin(t * 9f) * sin(t * 3.1f) else 0f
        light(p, lens, c, r, glow * flicker)
        lantern(p, lens, k, t, mood, motion)

        val lift = if (motion) sin(t * 1.7f) * 3 * k else 0f
        when {
            here.value > 0.01f -> translate(c.x, c.y + lift - hop.value * 34 * k + (1 - here.value) * -r * 1.6f) {
                rotate(turn.value + if (mood == Mood.WORKING && motion) sin(t * 14f) * 1.2f else 0f, Offset.Zero) {
                    val sq = 1f + hop.value * 0.05f
                    scale(1f / sq, sq, Offset.Zero) { card(p, k, mood, label, t, motion, measurer) }
                }
            }
            show == Show.PLUG || show == Show.INSERT -> plug(p, c, k, t, show == Show.INSERT, motion)
            show == Show.BYE -> rest(c, k, p)
        }
        if (mood == Mood.LOOKING && here.value > 0.5f) clip(c, r) { scan(p, c, r, t, progress, motion) }
        if (mood == Mood.WORKING) { sparks(p, c, r, t); if (progress != null) ring(p, c, r, progress) }
        if (mood == Mood.LOOKING && progress != null) ring(p, c, r, progress)
        if (paper.value < 1f) confetti(p, c, r, paper.value, bits)
    }
}

private class Bit(val a: Float, val b: Float, val c: Float, val kind: Int, val d: Float)

private inline fun DrawScope.clip(c: Offset, r: Float, block: DrawScope.() -> Unit) {
    drawContext.canvas.save(); drawContext.canvas.clipPath(Path().apply { addOval(Rect(c, r)) }); block(); drawContext.canvas.restore()
}

private fun DrawScope.light(p: Paint, lens: Offset, c: Offset, r: Float, glow: Float) {
    val d = c - lens; val len = d.getDistance(); val n = Offset(-d.y / len, d.x / len)
    val beam = Path().apply {
        moveTo(lens.x - n.x * r * 0.07f, lens.y - n.y * r * 0.07f); lineTo(c.x - n.x * r * 0.97f, c.y - n.y * r * 0.97f)
        lineTo(c.x + n.x * r * 0.97f, c.y + n.y * r * 0.97f); lineTo(lens.x + n.x * r * 0.07f, lens.y + n.y * r * 0.07f); close()
    }
    val lit = if (p.dark) p.lamp else Color(0xFFFFB92E)
    drawPath(beam, Brush.linearGradient(listOf(lit.copy(alpha = 0.55f * glow.coerceIn(0f, 1f)), lit.copy(alpha = 0.05f)), lens, c))
    drawCircle(Brush.radialGradient(listOf(lit.copy(alpha = (if (p.dark) 0.20f else 0.30f) * glow.coerceIn(0f, 1f)), Color.Transparent), c, r * 1.45f), r * 1.45f, c)
    val dim = if (glow < 0.6f) 0.4f else 1f
    drawCircle(lerp(p.raised, p.beam, dim * glow.coerceIn(0f, 1f)), r, c)
    drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.55f * dim), Color.Transparent), c - Offset(r * 0.25f, r * 0.3f), r * 1.1f), r, c)
}

private val Brass = Color(0xFFC98A3A); private val BrassDark = Color(0xFF8E5B22); private val Iron = Color(0xFF3D3A44); private val IronLight = Color(0xFF5A5664)

/** The magic lantern: a tin box on feet, a chimney, a window with a flame, a brass tube with a lens. */
private fun DrawScope.lantern(p: Paint, lens: Offset, k: Float, t: Float, mood: Mood, motion: Boolean) {
    translate(lens.x, lens.y) {
        rotate(-28f, Offset.Zero) {
            drawRoundRect(BrassDark, Offset(-46 * k, -13 * k), Size(34 * k, 26 * k), CornerRadius(3 * k))
            drawRoundRect(Brass, Offset(-20 * k, -17 * k), Size(18 * k, 34 * k), CornerRadius(4 * k))
            drawRoundRect(p.lamp, Offset(-4 * k, -14 * k), Size(6 * k, 28 * k), CornerRadius(3 * k))
        }
        val x = -108 * k; val y = -28 * k
        // smoke
        if (motion && mood != Mood.SLEEPY) for (i in 0 until 3) {
            val a = (t * 0.45f + i / 3f) % 1f
            drawCircle(p.quiet.copy(alpha = 0.28f * (1 - a)), (4 + 8 * a) * k, Offset(x + 34 * k + sin(a * 5 + i) * 6 * k, y - 42 * k - a * 46 * k))
        }
        drawRoundRect(Iron, Offset(x + 25 * k, y - 34 * k), Size(18 * k, 38 * k), CornerRadius(3 * k))
        drawRoundRect(Brass, Offset(x + 20 * k, y - 40 * k), Size(28 * k, 9 * k), CornerRadius(4 * k))
        val roof = Path().apply { moveTo(x + 4 * k, y + 8 * k); quadraticTo(x + 34 * k, y - 16 * k, x + 64 * k, y + 8 * k); close() }
        drawPath(roof, IronLight)
        drawRoundRect(Iron, Offset(x, y + 6 * k), Size(68 * k, 56 * k), CornerRadius(6 * k))
        drawRoundRect(Brass, Offset(x - 3 * k, y + 60 * k), Size(74 * k, 6 * k), CornerRadius(3 * k))
        for (f in listOf(4f, 54f)) drawRoundRect(BrassDark, Offset(x + f * k, y + 65 * k), Size(10 * k, 6 * k), CornerRadius(2 * k))
        // the window and its flame
        val m = Offset(x + 32 * k, y + 34 * k)
        drawCircle(Brass, 18 * k, m); drawCircle(Color(0xFF3A1F08), 14 * k, m)
        val s = if (motion) 1f + 0.10f * sin(t * 11f) + 0.06f * sin(t * 17f) else 1f
        val lean = if (motion) sin(t * 6f) * 1.6f * k else 0f
        fun flame(c: Color, z: Float) = drawPath(Path().apply {
            moveTo(m.x + lean, m.y - 11 * k * z * s); cubicTo(m.x + 9 * k * z, m.y - 1 * k, m.x + 7 * k * z, m.y + 9 * k, m.x, m.y + 9 * k)
            cubicTo(m.x - 7 * k * z, m.y + 9 * k, m.x - 9 * k * z, m.y - 1 * k, m.x + lean, m.y - 11 * k * z * s); close()
        }, c)
        flame(Color(0xFFFF9A3C), 1f); flame(Color(0xFFFFE08A), 0.6f)
    }
}

private fun body(k: Float): Path = Path().apply {
    val r = 11 * k; val x = 62 * k; val top = -84 * k; val bottom = 84 * k; val cut = 30 * k
    moveTo(-x + r, top); lineTo(x - cut - 3 * k, top); quadraticTo(x - cut + 2 * k, top, x - cut + 6 * k, top + 4 * k)
    lineTo(x - 3 * k, top + cut - 5 * k); quadraticTo(x, top + cut - 1 * k, x, top + cut + 4 * k)
    lineTo(x, bottom - r); quadraticTo(x, bottom, x - r, bottom); lineTo(-x + r, bottom); quadraticTo(-x, bottom, -x, bottom - r)
    lineTo(-x, top + r); quadraticTo(-x, top, -x + r, top); close()
}

/** The card, with its middle at zero. */
private fun DrawScope.card(p: Paint, k: Float, mood: Mood, label: String, t: Float, motion: Boolean, measurer: TextMeasurer) {
    val b = body(k)
    translate(5 * k, 8 * k) { drawPath(b, Color(0x33000000)) }
    val skin = when (mood) { Mood.DIZZY -> Color(0xFF6E6A7C); else -> Color(0xFF2F6F73) }
    drawPath(b, Brush.verticalGradient(listOf(lerp(skin, Color.White, 0.10f), skin), -84 * k, 84 * k))
    // contacts
    for (i in 0 until 6) drawRoundRect(Color(0xFFF0C766), Offset((-50 + i * 13f) * k, -76 * k), Size(8 * k, 22 * k), CornerRadius(2 * k))
    // the sticker, with the face on it
    drawRoundRect(Color(0xFFFBF7EA), Offset(-50 * k, -44 * k), Size(100 * k, 92 * k), CornerRadius(12 * k))
    val ink = Color(0xFF1D2B2B)
    val blink = motion && (t % 3.7f) < 0.13f
    val look = if (motion) when (mood) { Mood.LOOKING -> sin(t * 3f) * 7f; Mood.HAPPY -> sin(t * 0.7f) * 2.5f; else -> 0f } else if (mood == Mood.LOOKING) 5f else 0f
    val eyeY = -12f
    val pen = Stroke(4.5f * k, cap = StrokeCap.Round, join = StrokeJoin.Round)
    for (side in listOf(-1f, 1f)) {
        val e = Offset(side * 22 * k, eyeY * k)
        fun arc(up: Boolean) = drawArc(ink, if (up) 200f else 20f, 140f, false, e - Offset(8 * k, 8 * k), Size(16 * k, 16 * k), style = pen)
        when {
            mood == Mood.PROUD -> arc(true)
            mood == Mood.SLEEPY || blink -> arc(false)
            mood == Mood.WORKING -> drawLine(ink, e + Offset(-side * 8 * k, 4 * k), e + Offset(side * 7 * k, -4 * k), 4.5f * k, StrokeCap.Round)
            mood == Mood.DIZZY -> for (d in listOf(-1f, 1f)) drawLine(ink, e + Offset(-7 * k, -7 * d * k), e + Offset(7 * k, 7 * d * k), 4.5f * k, StrokeCap.Round)
            else -> { drawCircle(ink, 8 * k, e + Offset(look * k, 0f)); drawCircle(Color.White, 2.6f * k, e + Offset((look + 2.8f) * k, -3 * k)) }
        }
        if (mood == Mood.WORRIED) drawLine(ink, e + Offset(-side * 7 * k, -19 * k), e + Offset(side * 9 * k, -13 * k), 4 * k, StrokeCap.Round)
        if (mood == Mood.PROUD || mood == Mood.HAPPY) drawOval(Color(0x44FF7A5C), Offset(side * 35 * k - 7 * k, 1 * k), Size(14 * k, 8 * k))
    }
    val m = Offset(0f, 14 * k)
    when (mood) {
        Mood.HAPPY -> drawArc(ink, 20f, 140f, false, m - Offset(13 * k, 14 * k), Size(26 * k, 20 * k), style = pen)
        Mood.PROUD -> drawPath(Path().apply { moveTo(-15 * k, 8 * k); quadraticTo(0f, 12 * k, 15 * k, 8 * k); quadraticTo(12 * k, 27 * k, 0f, 27 * k); quadraticTo(-12 * k, 27 * k, -15 * k, 8 * k); close() }, ink)
        Mood.WORRIED -> drawArc(ink, 205f, 130f, false, m - Offset(11 * k, 0f), Size(22 * k, 16 * k), style = pen)
        Mood.DIZZY -> drawPath(Path().apply { moveTo(-15 * k, 17 * k); for (i in 0 until 3) { val x = (-15 + i * 10f) * k; quadraticTo(x + 2.5f * k, 9 * k, x + 5 * k, 17 * k); quadraticTo(x + 7.5f * k, 25 * k, x + 10 * k, 17 * k) } }, ink, style = pen)
        Mood.WORKING -> drawLine(ink, m + Offset(-9 * k, 3 * k), m + Offset(9 * k, 3 * k), 4.5f * k, StrokeCap.Round)
        Mood.LOOKING -> drawCircle(ink, 5 * k, m + Offset(0f, 3 * k), style = Stroke(4 * k))
        Mood.SLEEPY -> drawLine(ink, m + Offset(-6 * k, 3 * k), m + Offset(6 * k, 3 * k), 4 * k, StrokeCap.Round)
    }
    // a plaster for a card that has been mended
    if (mood == Mood.PROUD) rotate(-38f, Offset(-40 * k, -34 * k)) {
        drawRoundRect(Color(0xFFF2B38A), Offset(-60 * k, -42 * k), Size(40 * k, 16 * k), CornerRadius(8 * k))
        drawRoundRect(Color(0xFFE39B6E), Offset(-47 * k, -42 * k), Size(14 * k, 16 * k), CornerRadius(1 * k))
        for (i in 0 until 4) drawCircle(Color(0xFFF2B38A), 1.2f * k, Offset((-43 + (i % 2) * 6f) * k, (-37 + (i / 2) * 6f) * k))
    }
    if (label.isNotEmpty()) {
        val l = measurer.measure(label, TextStyle(fontFamily = Narrow, fontWeight = FontWeight.Bold, fontSize = (17 * k / density / fontScale).sp, color = Color(0xFFFBF7EA)))
        drawText(l, topLeft = Offset(-l.size.width / 2f, 54 * k))
    }
}

/** How to begin, without words: the reader goes into the phone, then the card into the reader. */
private fun DrawScope.plug(p: Paint, c: Offset, k: Float, t: Float, insert: Boolean, motion: Boolean) {
    val a = if (motion) (t % 3.2f) / 3.2f else 0.62f
    fun ease(from: Float, to: Float) = FastOutSlowInEasing.transform(((a - from) / (to - from)).coerceIn(0f, 1f))
    val fade = if (motion) (1f - ((a - 0.9f) / 0.1f).coerceIn(0f, 1f)) else 1f
    val ink = Color(0xFF1D2B2B)
    translate(c.x, c.y) {
        val phoneX = -112 * k
        drawRoundRect(ink, Offset(phoneX, -74 * k), Size(74 * k, 148 * k), CornerRadius(14 * k))
        drawRoundRect(Color(0xFF9CC7BF), Offset(phoneX + 7 * k, -64 * k), Size(60 * k, 128 * k), CornerRadius(8 * k))
        val face = Offset(phoneX + 37 * k, -6 * k)
        for (s in listOf(-1f, 1f)) drawCircle(ink, 4 * k, face + Offset(s * 11 * k, 0f))
        drawArc(ink, 20f, 140f, false, face + Offset(-9 * k, 2 * k), Size(18 * k, 13 * k), style = Stroke(3.5f * k, cap = StrokeCap.Round))
        val gap = if (insert) 0f else (1 - ease(0.08f, 0.38f)) * 34 * k
        val x = phoneX + 74 * k + gap
        drawRect(Color(0xFFB9BDC2), Offset(x - 9 * k, -7 * k), Size(12 * k, 14 * k))
        val cardIn = if (insert) ease(0.1f, 0.5f) else 0f
        if (insert) translate(x + 62 * k + (1 - cardIn) * 62 * k, 0f) { rotate(-90f, Offset.Zero) { scale(0.5f, 0.5f, Offset.Zero) {
            drawPath(body(k), Color(0xFF2F6F73).copy(alpha = fade)); drawRoundRect(Color(0xFFFBF7EA).copy(alpha = fade), Offset(-46 * k, -20 * k), Size(92 * k, 84 * k), CornerRadius(12 * k))
        } } }
        drawRoundRect(Color(0xFF4A4654), Offset(x + 1 * k, -34 * k), Size(58 * k, 68 * k), CornerRadius(10 * k))
        drawRoundRect(Color(0xFF2B2833), Offset(x + 53 * k, -26 * k), Size(6 * k, 52 * k), CornerRadius(2 * k))
        val on = if (insert) cardIn >= 1f else ease(0.38f, 0.42f) >= 1f
        drawCircle(if (on) Color(0xFF6EE59B) else Color(0xFF77727F), 4 * k, Offset(x + 14 * k, -20 * k))
        if (on && motion) drawCircle(Color(0xFF6EE59B).copy(alpha = 0.35f * (1 - ((a * 6) % 1f))), (4 + 10 * ((a * 6) % 1f)) * k, Offset(x + 14 * k, -20 * k))
    }
}

private fun DrawScope.rest(c: Offset, k: Float, p: Paint) = translate(c.x, c.y) {
    val pen = Stroke(9 * k, cap = StrokeCap.Round, join = StrokeJoin.Round)
    drawPath(Path().apply { moveTo(-40 * k, 2 * k); lineTo(-10 * k, 32 * k); lineTo(46 * k, -32 * k) }, p.good, style = pen)
}

private fun DrawScope.scan(p: Paint, c: Offset, r: Float, t: Float, progress: Float?, motion: Boolean) {
    val y = c.y + (if (motion) sin(t * 2.4f) else 0.2f) * r * 0.72f
    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0x66FFB92E), Color.Transparent), y - r * 0.22f, y + r * 0.22f), Offset(c.x - r, y - r * 0.22f), Size(2 * r, r * 0.44f))
    drawLine(Color(0xFFE98A15), Offset(c.x - r, y), Offset(c.x + r, y), r * 0.018f)
}

private fun DrawScope.sparks(p: Paint, c: Offset, r: Float, t: Float) {
    for (i in 0 until 9) {
        val a = (t * 1.3f + i * 0.37f) % 1f
        val ang = i * 2.399f + (t * 1.3f + i * 0.37f).toInt() * 1.7f
        val from = Offset(c.x + cos(ang) * r * 0.42f, c.y + sin(ang) * r * 0.52f)
        val d = Offset(cos(ang), sin(ang)) * (r * 0.42f * a)
        star(from + d, r * 0.055f * (1 - a) + 1f, listOf(Color(0xFFE98A15), Color(0xFFD5543F), Color(0xFF2F8C86))[i % 3], ang + t * 3)
    }
}

private fun DrawScope.star(o: Offset, r: Float, c: Color, turn: Float) = drawPath(Path().apply {
    for (i in 0 until 8) { val q = if (i % 2 == 0) r else r * 0.4f; val a = turn + i * PI.toFloat() / 4; val x = o.x + cos(a) * q; val y = o.y + sin(a) * q; if (i == 0) moveTo(x, y) else lineTo(x, y) }
    close()
}, c)

private fun DrawScope.ring(p: Paint, c: Offset, r: Float, f: Float) {
    val q = r * 1.07f; val pen = Stroke(r * 0.045f, cap = StrokeCap.Round)
    drawCircle(p.line, q, c, style = Stroke(r * 0.045f))
    drawArc(p.lamp, -90f, 360f * f, false, c - Offset(q, q), Size(2 * q, 2 * q), style = pen)
}

/** Little frames of film, stars and dots. */
private fun DrawScope.confetti(p: Paint, c: Offset, r: Float, a: Float, bits: List<Bit>) {
    val colors = listOf(Color(0xFFFFC857), Color(0xFFE9695A), Color(0xFF4FB3A5), Color(0xFF7D8FE0), Color(0xFFF3F1E8))
    val fade = (1f - ((a - 0.7f) / 0.3f).coerceIn(0f, 1f))
    for (b in bits) {
        val ang = -PI.toFloat() / 2 + (b.a - 0.5f) * 2.9f
        val v = r * (1.5f + 1.7f * b.b)
        val o = Offset(c.x + cos(ang) * v * a * 1.5f, c.y + sin(ang) * v * a * 2f + r * 3.6f * a * a * (0.7f + 0.6f * b.c))
        val s = r * (0.045f + 0.045f * b.d); val col = colors[(b.a * 5).toInt().coerceIn(0, 4)].copy(alpha = fade)
        when (b.kind) {
            0 -> star(o, s * 1.2f, col, a * 9 * b.c)
            1 -> drawCircle(col, s * 0.6f, o)
            2, 3 -> rotate(360 * a * (b.c * 2 - 1) * 2 + b.d * 90, o) {
                drawRoundRect(Color(0xFF2B2833).copy(alpha = fade), o - Offset(s * 1.3f, s), Size(s * 2.6f, s * 2), CornerRadius(s * 0.2f))
                drawRect(col, o - Offset(s * 0.95f, s * 0.55f), Size(s * 1.9f, s * 1.1f))
            }
            else -> rotate(300 * a * b.c, o) { drawRoundRect(col, o - Offset(s * 0.35f, s), Size(s * 0.7f, s * 2 * abs(cos(a * 12 * b.d)).coerceAtLeast(0.2f)), CornerRadius(s * 0.2f)) }
        }
    }
}
