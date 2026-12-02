package io.github.dumahuch.pogodaapp.ui.sky

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import io.github.dumahuch.pogodaapp.sky.Ledge
import io.github.dumahuch.pogodaapp.sky.LedgeRain
import io.github.dumahuch.pogodaapp.sky.PrecipSpec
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
private const val RIM_ALPHA = 0.5f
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

    /** Карточки, видимые сейчас, в dp слоя дождя. */
    fun ledges(registry: RainLedges?, density: Float): List<Ledge> {
        if (registry == null) return emptyList()
        val fresh = registry.fresh(System.nanoTime() - FRESH_NANOS)
        entries.clear()
        for (e in fresh) entries[e.id] = e
        return fresh.map {
            val left = (it.left - origin.x) / density.toDouble()
            val top = (it.top - origin.y) / density.toDouble()
            val right = (it.right - origin.x) / density.toDouble()
            val bottom = (it.bottom - origin.y) / density.toDouble()
            Ledge(it.id, left, top, right, bottom, min(CARD_CORNER_DP, (bottom - top) / 2))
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
        for (p in rain.pendants(card)) {
            val r = p.radius
            if (r < MIN_PENDANT_DP) continue
            val neck = if (p.neck < 0) 0.0 else (p.neck / LedgeRain.NECK_TIME).coerceIn(0.0, 1.0)
            val cx = (card.left + p.x).toFloat() * px
            val cy = (card.bottom + r * (0.55 + 0.7 * neck)).toFloat() * px
            val rr = r.toFloat() * px
            // Перемычка к кромке: широкая у висящей капли, тонкая на перешейке перед отрывом.
            val w = rr * 1.4f * (1f - 0.75f * neck.toFloat())
            val top = card.bottom.toFloat() * px - 0.5f * px
            drawOval(water.copy(alpha = WATER_ALPHA), Offset(cx - w / 2, top), Size(w, cy - top))
            waterDrop(water, cx, cy, rr)
        }
    }
    for (d in rain.drips) {
        val cx = d.x.toFloat() * px
        val cy = d.y.toFloat() * px
        val rr = d.r.toFloat() * px
        val smear = min(d.v * DRIP_SMEAR_SECONDS, d.r * DRIP_SMEAR_RADII).toFloat() * px
        if (smear > rr) drawLine(water.copy(alpha = WATER_ALPHA * 0.6f), Offset(cx, cy - smear), Offset(cx, cy), rr * 1.2f)
        waterDrop(water, cx, cy, rr)
    }
}

/** Капля воды: полупрозрачное тело, тёмная или светлая кромка снизу и блик сверху слева. */
private fun DrawScope.waterDrop(water: Color, cx: Float, cy: Float, r: Float) {
    drawCircle(water.copy(alpha = WATER_ALPHA), r, Offset(cx, cy))
    drawArc(water.copy(alpha = RIM_ALPHA), 20f, 140f, false, Offset(cx - r, cy - r), Size(2 * r, 2 * r), style = Stroke(r * 0.35f))
    drawCircle(Color.White.copy(alpha = HIGHLIGHT_ALPHA), r * 0.28f, Offset(cx - r * 0.35f, cy - r * 0.38f))
}

/** Мельче этого (dp) висящая капля не рисуется: на кромке только мокро. */
private const val MIN_PENDANT_DP = 0.6
