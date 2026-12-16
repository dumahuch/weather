package io.github.dumahuch.pogodaapp.ui.sky

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import io.github.dumahuch.pogodaapp.sky.Ledge
import io.github.dumahuch.pogodaapp.sky.LedgeRain
import io.github.dumahuch.pogodaapp.sky.PrecipSpec
import io.github.dumahuch.pogodaapp.sky.freshSince
import io.github.dumahuch.pogodaapp.sky.RainField
import io.github.dumahuch.pogodaapp.ui.components.RainLedges
import kotlin.math.min

/** Карточка считается на экране, если её рисовали не позже этого (нс): невидимые вкладки не рисуются. */
private const val FRESH_NANOS = 500_000_000L

/** Сколько ударов держать для стекла карточки, пока оно их не забрало. */
private const val MAX_PENDING_HITS = 16

/** Скругление углов карточек, dp (у кнопок-капсул половина высоты). */
private const val CARD_CORNER_DP = 24.0

/** Вода у карточек светлее неба ночью и темнее днём, как струи дождя; блик всегда белый. */
private val WATER_ON_DARK = Color(0xFFDCE6F0)
private val WATER_ON_LIGHT = Color(0xFF3E4C5A)
private const val WATER_ALPHA = 0.42f
private const val DROP_ALPHA = 0.32f
private const val RING_ALPHA = 0.5f
private val RING_ON_DARK = Color(0xFF0A1018)
private const val DETAIL_MIN_DP = 1.6f

/** Скорость падения (dp/с), с которой хвост капли самый длинный. */
private const val FALL_STRETCH_SPEED = 400f
private const val SPLASH_ALPHA = 0.8f
private const val CROWN_SECONDS = 0.07
private const val HIGHLIGHT_ALPHA = 0.75f

/** Хвост падающей капли: путь за столько секунд (смаз движения), не длиннее нескольких радиусов. */
private const val DRIP_SMEAR_SECONDS = 0.012
private const val DRIP_SMEAR_RADII = 6.0

/** Связка слоя дождя с карточками: где слой в окне, когда был прошлый шаг и расчёт брызг и капель. */
internal class LedgeCatcher {
    val rain = LedgeRain()
    var origin = Offset.Zero
    private var last = Double.NaN
    private var lastRun = 0L

    /** Карточки, видимые сейчас, в dp слоя дождя. */
    fun ledges(registry: RainLedges?, density: Float): List<Ledge> {
        if (registry == null) return emptyList()
        val now = System.nanoTime()
        val fresh = registry.fresh(freshSince(lastRun, now, FRESH_NANOS))
        lastRun = now
        entries.clear()
        for (e in fresh) entries[e.id] = e
        return fresh.map {
            val left = (it.left - origin.x) / density.toDouble()
            val top = (it.top - origin.y) / density.toDouble()
            val right = (it.right - origin.x) / density.toDouble()
            val bottom = (it.bottom - origin.y) / density.toDouble()
            Ledge(it.id, left, top, right, bottom, min(CARD_CORNER_DP, (bottom - top) / 2), it.fade?.invoke()?.coerceIn(0f, 1f) ?: 1f)
        }
    }

    private val entries = HashMap<Long, RainLedges.Entry>()

    fun step(field: RainField, spec: PrecipSpec, t: Double, cards: List<Ledge>) {
        // Вода, стёкшая по стеклу карточек, уходит в висящие под ними капли.
        for (card in cards) {
            val entry = entries[card.id] ?: continue
            for (i in 0 until entry.drains.size / 2) rain.drain(card, card.left + entry.drains[2 * i], entry.drains[2 * i + 1])
            entry.drains.clear()
        }
        if (!last.isNaN()) rain.step(field, spec.rainTilt, last, t, cards, spec.strength)
        last = t
        // Удары о верхнюю кромку отдаются стеклу карточки: там иногда собирается стекающая капля. Капля, упавшая с карточки
        // выше, остаётся на стекле всегда, и на малом (нижнее меню, кнопки): так видно, что вода переходит со стекла на стекло.
        for (s in rain.fresh) {
            val entry = entries[s.ledge] ?: continue
            val card = cards.firstOrNull { it.id == s.ledge } ?: continue
            val into = if (s.fromDrip) entry.landed else entry.hits
            if (into.size < MAX_PENDING_HITS) into += s.x - card.left
        }
    }
}

/** Брызги над верхними кромками, висящие под нижними кромками капли и оторвавшиеся капли. */
internal fun DrawScope.drawLedgeWater(rain: LedgeRain, cards: List<Ledge>, t: Double, lightSky: Boolean) {
    val px = density
    val water = if (lightSky) WATER_ON_LIGHT else WATER_ON_DARK
    for (s in rain.splashes) {
        val age = t - s.born
        if (age < 0) continue
        if (age < CROWN_SECONDS) {
            val k = (1 - age / CROWN_SECONDS).toFloat()
            val w = s.crown.toFloat() * px * (0.6f + 0.4f * (1 - k))
            drawOval(water.copy(alpha = SPLASH_ALPHA * k), Offset(s.x.toFloat() * px - w / 2, s.y.toFloat() * px - w * 0.3f), Size(w, w * 0.3f), style = Stroke(0.6f * px))
        }
        val fade = (1 - age / s.life).toFloat().coerceIn(0f, 1f)
        for (i in s.vx.indices) {
            val rise = s.rise(i, age)
            if (rise <= 0) continue
            val c = Offset((s.x + s.dx(i, age)).toFloat() * px, (s.y - rise).toFloat() * px)
            drawCircle(water.copy(alpha = SPLASH_ALPHA * (0.4f + 0.6f * fade)), s.r[i].toFloat() * px, c)
        }
    }
    for (card in cards) {
        // Карточка гаснет (нижняя панель при входе в места и настройки): её висящие капли гаснут вместе с ней.
        val fading = card.fade < 1f
        if (fading) drawContext.canvas.saveLayer(Rect(0f, 0f, size.width, size.height), Paint().apply { alpha = card.fade })
        for (p in rain.pendants(card)) {
            val r = p.radius
            if (r < MIN_PENDANT_DP) continue
            hangingDrop(water, lightSky, (card.left + p.x).toFloat() * px, card.bottom.toFloat() * px, r.toFloat() * px, p.stretch.toFloat(), p.settled.toFloat(), px)
        }
        if (fading) drawContext.canvas.restore()
    }
    for (d in rain.drips) {
        val cx = d.x.toFloat() * px
        val cy = d.y.toFloat() * px
        val rr = d.r.toFloat() * px
        val smear = min(d.v * DRIP_SMEAR_SECONDS, d.r * DRIP_SMEAR_RADII).toFloat() * px
        if (smear > rr) drawLine(water.copy(alpha = WATER_ALPHA * 0.6f), Offset(cx, cy - smear), Offset(cx, cy), rr * 1.2f)
        fallingDrop(water, lightSky, cx, cy, rr, d.v.toFloat(), px)
    }
}

/**
 * Висящая под кромкой капля [edge] радиуса [r]: широкое основание, смоченное вдоль кромки; по мере набухания ([stretch] от
 * 0 до 1) тело вытягивается грушей вниз, основание тончает до нити. После отрыва остаток втягивается к кромке ([settled]
 * от 0 до 1).
 */
private fun DrawScope.hangingDrop(water: Color, lightSky: Boolean, cx: Float, edge: Float, r: Float, stretch: Float, settled: Float, px: Float) {
    val rb = r * (1f - 0.12f * stretch)
    val back = 1f - settled
    val cy = edge + rb * (1.05f + 1.1f * stretch) + rb * back * back
    val a = rb * (1.55f - 1.3f * stretch)
    val top = edge - 0.5f * px
    val h = cy - top
    val path = Path().apply {
        moveTo(cx - a, top)
        cubicTo(cx - a * 0.72f, top + h * 0.12f, cx - rb, cy - h * 0.55f, cx - rb, cy)
        arcTo(Rect(cx - rb, cy - rb, cx + rb, cy + rb), 180f, -180f, false)
        cubicTo(cx + rb, cy - h * 0.55f, cx + a * 0.72f, top + h * 0.12f, cx + a, top)
        close()
    }
    shade(path, water, lightSky, cx, cy, rb, px)
}

/** Падающая капля: круглое тело и заострённый хвост сверху, тем длиннее, чем быстрее она летит. */
private fun DrawScope.fallingDrop(water: Color, lightSky: Boolean, cx: Float, cy: Float, r: Float, speed: Float, px: Float) {
    val tail = r * (1f + 1.8f * (speed / FALL_STRETCH_SPEED).coerceIn(0f, 1f))
    val path = Path().apply {
        moveTo(cx, cy - tail)
        cubicTo(cx + 0.1f * r, cy - tail * 0.45f, cx + r, cy - r * 0.9f, cx + r, cy)
        arcTo(Rect(cx - r, cy - r, cx + r, cy + r), 0f, 180f, false)
        cubicTo(cx - r, cy - r * 0.9f, cx - 0.1f * r, cy - tail * 0.45f, cx, cy - tail)
        close()
    }
    shade(path, water, lightSky, cx, cy, r, px)
}

/**
 * Вид воды: полупрозрачное тело, тонкая тёмная кромка, блик дугой и точкой у верхнего левого края и тихое светлое
 * преломление у низа. Мелким каплям (меньше [DETAIL_MIN_DP]) хватает тела, кромки и точки.
 */
private fun DrawScope.shade(path: Path, water: Color, lightSky: Boolean, cx: Float, cy: Float, r: Float, px: Float) {
    drawPath(path, water.copy(alpha = DROP_ALPHA))
    drawPath(path, (if (lightSky) WATER_ON_LIGHT else RING_ON_DARK).copy(alpha = RING_ALPHA), style = Stroke(0.6f * px))
    val white = Color.White
    drawCircle(white.copy(alpha = HIGHLIGHT_ALPHA), r * 0.09f + 0.15f * px, Offset(cx - r * 0.28f, cy - r * 0.55f))
    if (r < DETAIL_MIN_DP * px) return
    val round = StrokeCap.Round
    drawArc(white.copy(alpha = HIGHLIGHT_ALPHA), 205f, 45f, false, Offset(cx - r * 0.62f, cy - r * 0.62f), Size(r * 1.24f, r * 1.24f), style = Stroke(r * 0.17f, cap = round))
    drawArc(white.copy(alpha = if (lightSky) 0.4f else 0.28f), 35f, 60f, false, Offset(cx - r * 0.74f, cy - r * 0.74f), Size(r * 1.48f, r * 1.48f), style = Stroke(r * 0.14f, cap = round))
}

/** Мельче этого (dp) висящая капля не рисуется: на кромке только мокро. */
private const val MIN_PENDANT_DP = 0.6
