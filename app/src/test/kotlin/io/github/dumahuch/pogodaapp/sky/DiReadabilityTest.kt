package io.github.dumahuch.pogodaapp.sky

import io.github.dumahuch.pogodaapp.weather.Condition
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileInputStream

/**
 * Фон «Ди»: текст читаем на всём пути солнца,
 * во всех видах погоды, при разных положениях облаков и подъёме гряд прокруткой.
 */
class DiReadabilityTest {

    private val sampler = SkySampler(DiRaster(FileInputStream(File("src/main/assets/${DiMaps.ASSET_PATH}")).use { DiMaps.read(it) }))

    private class Moment(val name: String, val elevation: Double, val solarHour: Double)

    private val moments = listOf(
        Moment("глубокая ночь", -40.0, 2.0), Moment("ночь перед рассветом", -14.0, 5.0), Moment("предрассветная синева", -9.0, 5.8),
        Moment("рассвет", -3.0, 6.7), Moment("восход", 1.0, 7.0), Moment("раннее утро", 5.0, 8.0), Moment("утро", 12.0, 9.5),
        Moment("полдень", 26.0, 12.0), Moment("день", 20.0, 14.0), Moment("предзакатное", 8.0, 15.7),
        Moment("закат", 0.0, 17.0), Moment("после заката", -5.0, 17.5), Moment("сумерки", -10.0, 18.2),
        Moment("поздние сумерки", -14.0, 18.8), Moment("вечерняя ночь", -30.0, 21.0),
    )
    private val phases = listOf(0.0, 1.6, 3.2, 4.7)
    private val lifts = listOf(-DiArt.MAX_LIFT, 0.0, DiArt.MAX_LIFT)

    /** Небо для проверки: вид погоды без процента облачности (как прежде) или с ним (плавная облачность, смесь светлых и тёмных облаков). */
    private class Sky(val name: String, val condition: Condition, val cloudCover: Double? = null) {
        override fun toString() = name
    }

    private val skies = Condition.entries.map { Sky("$it", it) } +
        listOf(0.0, 20.0, 35.0, 50.0, 65.0, 80.0, 90.0, 100.0).map { percent ->
            val condition = when {
                percent < 50 -> Condition.Clear
                percent < 80 -> Condition.Partly
                else -> Condition.Cloudy
            }
            Sky("облачность ${percent.toInt()} %", condition, percent)
        }

    private fun palette(m: Moment, sky: Sky, phase: Double, lift: Double): SkyPalette {
        val state = SkyState.of(SunPosition.Sun(m.elevation, m.solarHour), sky.condition, null, sky.cloudCover)
        val q = SkyTheme.scores(sampler.backdrops(state.look(SkyDrift.position(state.pan, phase), lift)))
        val k = if (q.lightInk.score > q.darkInk.score) 1.0 else 0.0
        return SkyTheme.palette(q, k)
    }

    @Test
    fun textIsReadableEverywhere() {
        val worst = mutableMapOf("цифры" to (Double.MAX_VALUE to ""), "карточки" to (Double.MAX_VALUE to ""),
            "оповещения" to (Double.MAX_VALUE to ""), "кнопки" to (Double.MAX_VALUE to ""), "строки под температурой" to (Double.MAX_VALUE to ""),
            "вложенное S2" to (Double.MAX_VALUE to ""), "выбранное S3" to (Double.MAX_VALUE to ""))
        for (m in moments) for (c in skies) for (phase in phases) for (lift in lifts) {
            val p = palette(m, c, phase, lift)
            val name = "${m.name} / $c / облака $phase / подъём $lift"
            fun track(key: String, value: Double) { if (value < worst.getValue(key).first) worst[key] = value to name }
            track("цифры", p.contrast.hero)
            track("карточки", p.contrast.cards)
            track("оповещения", p.contrast.alerts)
            track("кнопки", p.contrast.buttons)
            track("строки под температурой", p.contrast.info)
            track("вложенное S2", p.contrast.nested)
            track("выбранное S3", p.contrast.selected)
        }
        println("«Ди», худшие контрасты: " + worst.entries.joinToString { "${it.key} ${it.value.first} (${it.value.second})" })
        // Строки под температурой: 3,4 вместо 4,5 (step-21): второстепенные надписи приглушены до 3,6 : 1, решение Димы.
        // С 25.11.2026 подложки под этими строками нет (решение Димы: серая полоса на сером небе), худший случай закат
        // при ясном небе 2,13; на сером небе днём около 3,4. Предел 2,1 держит именно это, а не «читаемо».
        // Цифры: с 26.11.2026 подложки (вуали) под большими цифрами нет совсем, решение Димы: она ложилась светлой или
        // тёмной полосой с мягкими краями. Цвет текста выбирается по голому небу; из 2700 состояний 162 ниже 3,0, худшее
        // 1,92: закат при облачности 20–35 % и после заката, светлый текст на оранжевом небе. Предел 1,9 держит именно это.
        val limits = mapOf("цифры" to 1.9, "карточки" to 4.0, "оповещения" to 4.0, "кнопки" to 4.0, "строки под температурой" to 2.1,
            // Белая вуаль S2 и S3 внутри стекла (claude/design-system.md, раздел 1) чуть роняет вторичный светлый текст: стекло
            // карточек заморожено по макету (SkyGoldenTest) и уже стоит у 4,5. Худшее: восход в тумане, S2 3,81 и S3 3,31;
            // днём с тёмным текстом вуаль контраст только повышает. Пределы держат именно это, а не «читаемо».
            "вложенное S2" to 3.5, "выбранное S3" to 3.0)
        // Все нарушения одним сообщением: видно сразу, где и насколько не хватает.
        val failed = limits.filter { (key, limit) -> worst.getValue(key).first < limit }
            .map { (key, limit) -> "$key ${worst.getValue(key).first} < $limit (${worst.getValue(key).second})" }
        assertTrue(failed.joinToString("; "), failed.isEmpty())
    }

    @Test
    fun nightGetsLightTextAndStormIsDarkerThanClearSky() {
        val night = palette(moments.first { it.name == "глубокая ночь" }, Sky("ясно", Condition.Clear), 0.0, 0.0)
        assertTrue("ночью текст светлый", !night.darkInk)
        val noon = moments.first { it.name == "полдень" }
        val clear = sampler.backdrops(SkyState.of(SunPosition.Sun(noon.elevation, noon.solarHour), Condition.Clear).look(0.5)).card.mean
        val storm = sampler.backdrops(SkyState.of(SunPosition.Sun(noon.elevation, noon.solarHour), Condition.Storm).look(0.5)).card.mean
        assertTrue("гроза темнее ясного неба", luminance(storm) < luminance(clear))
    }

    @Test
    fun liftChangesWhatLiesUnderTheCards() {
        val state = SkyState.of(SunPosition.Sun(26.0, 12.0), Condition.Clear)
        val down = sampler.backdrops(state.look(0.5, -DiArt.MAX_LIFT)).card.mean
        val up = sampler.backdrops(state.look(0.5, DiArt.MAX_LIFT)).card.mean
        assertTrue("подъём гряд меняет фон под карточкой", luminance(down) != luminance(up))
    }
}
