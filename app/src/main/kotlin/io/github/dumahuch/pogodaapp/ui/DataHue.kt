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

/**
 * Уровни предупреждений DWD на «Главной» (макет, доска 9): значок и плашка переходом цвета уровня. Днём у значка и плашки
 * один переход, ночью плашка гуще значка ([nightPlate]), чтобы третий и четвёртый уровень не терялись на тёмном небе.
 */
internal enum class AlertHue(val day: HuePair, val night: HuePair, val nightPlate: HuePair) {
    Level1(HuePair(Color(0xFFB8860F), Color(0xFF76480F)), HuePair(Color(0xFFFFE27E), Color(0xFFF2AA3C)), HuePair(Color(0xFFFAD45C), Color(0xFFDA8E28))),
    Level2(HuePair(Color(0xFFD27220), Color(0xFF8E341E)), HuePair(Color(0xFFFFC468), Color(0xFFFF7F4C)), HuePair(Color(0xFFFFB04C), Color(0xFFE25E3C))),
    Level3(HuePair(Color(0xFFD4503C), Color(0xFF8A284C)), HuePair(Color(0xFFFF9C7A), Color(0xFFF5557C)), HuePair(Color(0xFFFF8260), Color(0xFFCC3662))),
    Level4(HuePair(Color(0xFF9C58C6), Color(0xFF4E3698)), HuePair(Color(0xFFE2ACFF), Color(0xFFA583FF)), HuePair(Color(0xFFD290F4), Color(0xFF7454CC))),
    ;

    fun icon(smoke: Float): HuePair = between(night, smoke)

    fun plate(smoke: Float): HuePair = between(nightPlate, smoke)

    private fun between(dark: HuePair, smoke: Float): HuePair {
        val share = smoke.coerceIn(0f, 1f)
        return HuePair(lerp(day.from, dark.from, share), lerp(day.to, dark.to, share))
    }
}
