package io.github.dumahuch.pogodaapp.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/** Переход цвета: [from] сверху или слева, [to] снизу или справа. */
internal data class HuePair(val from: Color, val to: Color)

/**
 * Цвета показателей (макет «Единый вид», доски 0 и 21, приняты Димой 27.12.2026). Один показатель, один цвет везде: на
 * линии, в воде, у значка. Цвет не бывает плоским, он идёт внутри своего оттенка; только ветер идёт из бирюзового в
 * синий. Фиолетовый только у давления. [day] на светлом небе под тёмным текстом, [night] под светлым.
 */
internal enum class DataHue(val day: HuePair, val night: HuePair) {
    Temperature(HuePair(Color(0xFF1571B8), Color(0xFF0F4C9A)), HuePair(Color(0xFFA6E0F7), Color(0xFF5CB2E8))),
    Rain(HuePair(Color(0xFF1C86CC), Color(0xFF0D4F96)), HuePair(Color(0xFFA9DCFF), Color(0xFF4FA3EE))),
    Wind(HuePair(Color(0xFF16A9B2), Color(0xFF2C62E0)), HuePair(Color(0xFF45E3DC), Color(0xFF4A86FF))),
    Humidity(HuePair(Color(0xFF14788C), Color(0xFF0B566B)), HuePair(Color(0xFF9CE8EE), Color(0xFF45B7C8))),
    Pressure(HuePair(Color(0xFF6A3FB0), Color(0xFF9A3F9E)), HuePair(Color(0xFFCDB8FF), Color(0xFFE39BF0))),
    Sun(HuePair(Color(0xFFC86A00), Color(0xFFA34A06)), HuePair(Color(0xFFFFD873), Color(0xFFFFA24A))),
    Moon(HuePair(Color(0xFF3F7FC4), Color(0xFF285C9C)), HuePair(Color(0xFFCFE2FF), Color(0xFF86B2F2))),
    Cloud(HuePair(Color(0xFF66809A), Color(0xFF3C5674)), HuePair(Color(0xFFE2EBF5), Color(0xFF93A9C2))),
    ;

    /** Переход под нынешнее небо: [smoke] 0 при тёмном тексте, 1 при светлом (см. [PogodaPalette.smoke]). */
    fun at(smoke: Float): HuePair {
        val share = smoke.coerceIn(0f, 1f)
        return HuePair(lerp(day.from, night.from, share), lerp(day.to, night.to, share))
    }
}

internal fun PogodaPalette.hue(hue: DataHue): HuePair = hue.at(smoke)

/** Контур линии и столбика на светлом стекле: тёмный конец перехода; на тёмном небе прозрачный. */
internal fun PogodaPalette.hueEdge(pair: HuePair): Color = pair.to.copy(alpha = 1f - smoke.coerceIn(0f, 1f))
