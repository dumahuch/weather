package io.github.dumahuch.pogodaapp.sky

import io.github.dumahuch.pogodaapp.weather.Condition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileInputStream

/** Облака фона «Ди» по погоде: число, размер и густота растут от ясного неба к грозе; облака на листе не задевают друг друга. */
class CloudLayoutTest {

    private val maps = FileInputStream(File("src/main/assets/${DiMaps.ASSET_PATH}")).use { DiMaps.read(it) }

    private fun clouds(condition: Condition, mm: Double? = null): List<PlacedCloud> = CloudLayout.of(SkyWeather.of(condition, mm))

    /** Облака при проценте облачности [percent] (вид погоды как отдаёт код Open-Meteo для этой облачности). */
    private fun cloudsAt(percent: Double): List<PlacedCloud> {
        val condition = when {
            percent < 50 -> Condition.Clear
            percent < 80 -> Condition.Partly
            else -> Condition.Cloudy
        }
        return CloudLayout.of(SkyWeather.of(condition, null, percent))
    }

    /** Сумма площадей облаков (пиксели листа): грубая мера того, сколько неба закрыто. */
    private fun area(list: List<PlacedCloud>) = list.sumOf { it.width * it.height }

    @Test
    fun cloudsGrowFromClearSkyToStorm() {
        val order = listOf(Condition.Clear, Condition.Partly, Condition.Cloudy, Condition.Rain, Condition.Storm)
        val counts = order.map { clouds(it).size }
        val areas = order.map { area(clouds(it)) }
        for (i in 1 until order.size) {
            assertTrue("${order[i]}: облаков ${counts[i]} не больше, чем у ${order[i - 1]} (${counts[i - 1]})", counts[i] > counts[i - 1])
            assertTrue("${order[i]}: площадь облаков не больше, чем у ${order[i - 1]}", areas[i] > areas[i - 1])
        }
    }

    @Test
    fun partlyCloudyHasFewSeparateCloudsAndCloudyHasManyTimesMore() {
        val partly = clouds(Condition.Partly).size
        val cloudy = clouds(Condition.Cloudy).size
        assertTrue("малооблачно: $partly", partly in 5..10)
        assertTrue("облачно: $cloudy, малооблачно: $partly", cloudy >= 2 * partly)
    }

    @Test
    fun heavyRainHasMoreCloudsThanDrizzle() {
        val drizzle = clouds(Condition.Rain, 0.1)
        val heavy = clouds(Condition.Rain, 6.0)
        assertTrue("${drizzle.size} против ${heavy.size}", heavy.size > drizzle.size)
        assertTrue(area(heavy) > area(drizzle))
        // Даже морось гуще, чем облачно без осадков.
        assertTrue(drizzle.size >= clouds(Condition.Cloudy).size)
        assertTrue(area(drizzle) > area(clouds(Condition.Cloudy)))
    }

    @Test
    fun snowGetsDenserWithHeavierSnowfall() {
        assertTrue(clouds(Condition.Snow, 3.0).size > clouds(Condition.Snow, 0.1).size)
    }

    @Test
    fun rainWithoutKnownPrecipitationIsInBetween() {
        val light = clouds(Condition.Rain, 0.1).size
        val unknown = clouds(Condition.Rain).size
        val heavy = clouds(Condition.Rain, 6.0).size
        assertTrue("$light ≤ $unknown ≤ $heavy", unknown in light..heavy)
    }

    @Test
    fun layoutIsStableAndSortedTopToBottom() {
        val a = clouds(Condition.Cloudy)
        val b = clouds(Condition.Cloudy)
        assertEquals(a.size, b.size)
        for (i in a.indices) {
            assertEquals(a[i].cx, b[i].cx, 0.0)
            assertEquals(a[i].cy, b[i].cy, 0.0)
            assertEquals(a[i].mirrored, b[i].mirrored)
        }
        for (i in 1 until a.size) assertTrue("верхние первыми", a[i].cy >= a[i - 1].cy)
    }

    @Test
    fun everyCloudIsOnTheSheetWithSensibleSizeAndAlpha() {
        for (condition in Condition.entries) for (cloud in clouds(condition)) {
            assertTrue("$condition: прозрачность ${cloud.alpha}", cloud.alpha >= CloudLayout.MIN_ALPHA - 1e-9 && cloud.alpha <= 1.0)
            assertTrue("$condition: размер ${cloud.scale}", cloud.scale in 0.4..1.8)
            assertTrue("$condition: центр по горизонтали ${cloud.cx}", cloud.cx in 0.0..DiArt.SHEET_W)
            assertTrue("$condition: центр по вертикали ${cloud.cy}", cloud.cy in 0.0..DiArt.SHEET_H)
        }
    }

    @Test
    fun neighbouringCloudsUseDifferentPictures() {
        for (condition in Condition.entries) {
            val byX = clouds(condition).sortedBy { it.cx }
            for (i in 1 until byX.size) {
                assertTrue("$condition: два соседних облака одинаковы", byX[i].rect !== byX[i - 1].rect)
            }
        }
    }

    @Test
    fun cloudsFollowCloudCoverSmoothly() {
        val steps = listOf(0.0, 10.0, 20.0, 35.0, 50.0, 65.0, 80.0, 90.0, 100.0)
        val counts = steps.map { cloudsAt(it).size }
        for (i in 1 until steps.size) {
            assertTrue("${steps[i]} %: облаков ${counts[i]} меньше, чем при ${steps[i - 1]} % (${counts[i - 1]})", counts[i] >= counts[i - 1])
        }
        assertTrue("переменная облачность (65 %) гуще прежнего «малооблачно»: ${cloudsAt(65.0).size}", cloudsAt(65.0).size >= 11)
        // Без пелены (её облака добавлены с 0.8.141 сверх прежних): от 80 % не реже прежнего «облачно».
        val cloudyBefore = CloudLayout.of(SkyWeather.of(Condition.Cloudy).copy(deck = 0.0)).size
        assertTrue("от 80 % не реже прежнего «облачно»", cloudsAt(80.0).size >= cloudyBefore - 1)
        assertTrue("при 35 % облака есть, хотя код погоды говорит «ясно»", cloudsAt(35.0).size >= 6)
    }

    @Test
    fun overcastCloudsAreLightGrayAndOnlyAFewAreDark() {
        // Решение Димы 07.11.2026 (step-29): плотные светло-серые облака, не грозовые тучи; грозовой лист в одном из десяти.
        fun darkShare(percent: Double) = cloudsAt(percent).let { list -> list.count { it.storm }.toDouble() / list.size }
        assertEquals(0.0, darkShare(30.0), 0.0)
        assertEquals(0.0, darkShare(60.0), 0.0)
        assertEquals(0.0, darkShare(85.0), 0.0)
        assertTrue("при сплошной облачности тёмных не больше четверти: ${darkShare(100.0)}", darkShare(100.0) <= 0.25)
    }

    @Test
    fun overcastLightCloudsAreShadedToGrayButStormCloudsAreNot() {
        assertEquals(1.0, SkyWeather.of(Condition.Clear, null, 10.0).cloudShade, 0.0)
        assertEquals(1.0, SkyWeather.of(Condition.Rain, 1.0).cloudShade, 0.0)
        assertEquals(1.0, SkyWeather.of(Condition.Storm, 1.0).cloudShade, 0.0)
        val full = SkyWeather.of(Condition.Cloudy, null, 100.0).cloudShade
        assertTrue("при сплошной облачности светлые облака серые, но не тёмные: $full", full in 0.82..0.92)
        assertTrue("при 50 % облака ещё белые: ${SkyWeather.of(Condition.Partly, null, 50.0).cloudShade}", SkyWeather.of(Condition.Partly, null, 50.0).cloudShade > 0.99)
        assertTrue("затемнение неба при сплошной облачности почти нет", SkyWeather.of(Condition.Cloudy, null, 100.0).dark <= 0.05 + 1e-9)
    }

    @Test
    fun lightCloudsAreLiftedWhiterOnlyInFairWeather() {
        // Дима 07.11.2026: при малой облачности облака должны быть белее (лист светлых облаков в среднем серый).
        fun lift(percent: Double) = SkyWeather.of(Condition.Partly, null, percent).cloudLift
        assertTrue("при 20 % подъём заметный: ${lift(20.0)}", lift(20.0) in 1.10..1.14)
        assertTrue("при 40 % подъём ещё есть: ${lift(40.0)}", lift(40.0) > 1.05)
        assertTrue("подъём убывает с облачностью", lift(20.0) > lift(40.0) && lift(40.0) > lift(60.0))
        assertEquals("при сплошной облачности подъёма нет", 1.0, SkyWeather.of(Condition.Cloudy, null, 100.0).cloudLift, 1e-9)
        assertEquals(1.0, SkyWeather.of(Condition.Rain, 1.0).cloudLift, 1e-9)
        assertEquals(1.0, SkyWeather.of(Condition.Storm, 1.0).cloudLift, 1e-9)
        assertEquals(1.0, SkyWeather.of(Condition.Fog).cloudLift, 1e-9)
    }

    @Test
    fun forRainSnowAndStormCloudCoverOnlyThinsTheDeck() {
        for (condition in listOf(Condition.Rain, Condition.Snow, Condition.Storm)) {
            val solid = SkyWeather.of(condition, 1.0)
            val showers = SkyWeather.of(condition, 1.0, 60.0)
            assertEquals("$condition", solid.copy(deck = 0.0), showers.copy(deck = 0.0))
            assertEquals("$condition без облачности затянуто", 1.0, solid.deck, 1e-9)
            assertEquals("$condition ливни с просветами без пелены", 0.0, showers.deck, 1e-9)
        }
    }

    @Test
    fun overcastSkyIsCoveredByADeckWithoutGaps() {
        fun deck(percent: Double) = SkyWeather.of(Condition.Cloudy, null, percent).deck
        assertEquals(0.0, SkyWeather.of(Condition.Partly, null, 70.0).deck, 1e-9)
        assertEquals(0.0, deck(85.0), 1e-9)
        assertTrue(deck(90.0) in 0.3..0.7)
        assertEquals(1.0, deck(95.0), 1e-9)
        assertEquals(1.0, deck(100.0), 1e-9)
        assertEquals("пасмурно без процента тоже затянуто", 1.0, SkyWeather.of(Condition.Cloudy).deck, 1e-9)
        assertEquals("туман под облаками затянут пеленой", 1.0, SkyWeather.of(Condition.Fog).deck, 1e-9)
    }

    @Test
    fun highCloudsGiveLightHazeNotGrayOvercast() {
        val cirrus = SkyWeather.of(Condition.Cloudy, null, 100.0, CloudLayers(low = 0.0, mid = 0.0, high = 1.0))
        val stratus = SkyWeather.of(Condition.Cloudy, null, 100.0, CloudLayers(low = 1.0, mid = 0.2, high = 0.0))
        assertTrue("перистые не серые: ${cirrus.gray}", cirrus.gray < 0.05)
        assertTrue("дымка тоньше пелены: ${cirrus.deck}", cirrus.deck in 0.3..0.5)
        assertTrue(cirrus.density < stratus.density)
        assertEquals(1.0, stratus.deck, 1e-9)
        assertEquals(SkyWeather.of(Condition.Cloudy, null, 100.0).gray, stratus.gray, 1e-9)
    }

    @Test
    fun windFromDataSetsTheCloudSpeed() {
        val calm = SkyWeather.of(Condition.Cloudy, null, 100.0, windKmh = 0.0)
        val breeze = SkyWeather.of(Condition.Cloudy, null, 100.0, windKmh = 20.0)
        val gale = SkyWeather.of(Condition.Cloudy, null, 100.0, windKmh = 80.0)
        val hurricane = SkyWeather.of(Condition.Cloudy, null, 100.0, windKmh = 400.0)
        assertEquals(150.0, calm.driftPeriodSeconds, 1e-9)
        assertEquals(75.0, breeze.driftPeriodSeconds, 1e-9)
        assertEquals(30.0, gale.driftPeriodSeconds, 1e-9)
        assertTrue(hurricane.driftPeriodSeconds >= 25.0)
        assertEquals("ветер действует и в дождь", 20.0, SkyWeather.of(Condition.Rain, 1.0, windKmh = 20.0).wind, 1e-9)
    }

    @Test
    fun fogLiesUnderSolidCloudWhateverTheForecastSays() {
        // Дима 11.11.2026: при коде «туман» фон был почти ясным (три облака); туман это сплошная облачность.
        val overcast = SkyWeather.of(Condition.Cloudy, null, 100.0)
        val withoutCover = SkyWeather.of(Condition.Fog)
        assertEquals(overcast.density, withoutCover.density, 1e-9)
        assertEquals("малый процент поднимается до нижней границы тумана", SkyWeather.of(Condition.Fog, null, 90.0), SkyWeather.of(Condition.Fog, null, 20.0))
        assertEquals(withoutCover, SkyWeather.of(Condition.Fog, null, 100.0))
        assertTrue("туман не реже пасмурного: ${withoutCover.density}", withoutCover.density >= SkyWeather.of(Condition.Cloudy, null, 90.0).density)
        assertTrue("у тумана есть мгла", withoutCover.fog > 0.5)
        val cloudyBefore = CloudLayout.of(SkyWeather.of(Condition.Cloudy).copy(deck = 0.0)).size
        assertTrue("число облаков не меньше, чем при пасмурном без пелены: ${clouds(Condition.Fog).size}", clouds(Condition.Fog).size >= cloudyBefore - 1)
    }

    @Test
    fun sunDiscFadesWithGrayAndFog() {
        assertEquals("ясно: диск как был", 1.0, SkyWeather.of(Condition.Clear).sunAlpha, 1e-9)
        assertTrue("при 30 % облаков диск яркий: ${SkyWeather.of(Condition.Partly, null, 30.0).sunAlpha}", SkyWeather.of(Condition.Partly, null, 30.0).sunAlpha > 0.95)
        for (cover in listOf(50.0, 65.0, 80.0, 100.0)) {
            val lower = SkyWeather.of(Condition.Cloudy, null, cover).sunAlpha
            val higher = SkyWeather.of(Condition.Cloudy, null, cover - 10.0).sunAlpha
            assertTrue("диск бледнее с облачностью: $cover % $lower, ${cover - 10.0} % $higher", lower <= higher)
        }
        assertTrue("сплошная облачность: бледное пятно", SkyWeather.of(Condition.Cloudy, null, 100.0).sunAlpha in 0.2..0.4)
        assertTrue("туман: бледнее всего", SkyWeather.of(Condition.Fog).sunAlpha in 0.2..0.3)
        assertTrue("диск не исчезает совсем", SkyWeather.of(Condition.Storm, 1.0).sunAlpha >= 0.2)
    }

    @Test
    fun withoutCloudCoverTheSkyIsAsBefore() {
        assertEquals(SkyWeather.of(Condition.Partly), SkyWeather.of(Condition.Partly, null, null))
        assertEquals(0.0, SkyWeather.of(Condition.Partly).darkShare, 0.0)
        assertEquals(0.1, SkyWeather.of(Condition.Cloudy).darkShare, 0.0)
        assertEquals(0.0, SkyWeather.of(Condition.Snow).darkShare, 0.0)
    }

    @Test
    fun cloudsAreLargeAtTheTopAndSmallAtTheBottom() {
        // Замечание Димы (step-23): вверху больше крупных облаков, у нижнего края мелкие, середина не тяжелеет.
        for (condition in listOf(Condition.Partly, Condition.Cloudy, Condition.Rain, Condition.Storm)) {
            val list = clouds(condition)
            val mid = (CloudLayout.ROW_TOP + CloudLayout.ROW_BOTTOM) / 2
            val (upper, lower) = list.partition { it.cy < mid }
            fun mean(l: List<PlacedCloud>) = l.map { it.width * it.height / (it.rect.w * it.rect.h) }.average()
            assertTrue("$condition: масштаб площади вверху ${mean(upper)}, внизу ${mean(lower)}", mean(lower) < mean(upper) * 0.75)
            val big = list.filter { it.scale >= CloudLayout.size(SkyWeather.of(condition).density) * 1.0 }
            val small = list.filter { it.scale < CloudLayout.size(SkyWeather.of(condition).density) * 0.9 }
            assertTrue("$condition: крупные внизу ${big.count { it.cy >= mid }} из ${big.size}", big.count { it.cy < mid } >= big.count { it.cy >= mid })
            assertTrue("$condition: мелкие вверху ${small.count { it.cy < mid }} из ${small.size}", small.count { it.cy >= mid } >= small.count { it.cy < mid })
        }
    }

    @Test
    fun cloudsAreSpreadAcrossTheHeight() {
        for (condition in listOf(Condition.Cloudy, Condition.Rain, Condition.Storm)) {
            val list = clouds(condition)
            // Ни одна треть высоты не пустеет: в каждой не меньше пятой доли облаков.
            val third = (CloudLayout.ROW_BOTTOM - CloudLayout.ROW_TOP) / 3
            for (k in 0 until 3) {
                val n = list.count { it.cy >= CloudLayout.ROW_TOP - 20 + k * third && it.cy < CloudLayout.ROW_TOP - 20 + (k + 1) * third }
                assertTrue("$condition: в части $k только $n из ${list.size}", n * 5 >= list.size)
            }
        }
    }

    @Test
    fun theFewDarkCloudsDoNotCluster() {
        // При сплошной облачности тёмные облака редки и не стоят рядом (слева направо).
        val flags = cloudsAt(100.0).sortedBy { it.cx }.map { it.storm }
        for (i in 1 until flags.size) {
            assertTrue("два тёмных рядом: $flags", !(flags[i] && flags[i - 1]))
        }
    }

    @Test
    fun topRowOfCloudsReachesTheTopOfTheScreen() {
        // Лист облаков начинается у верха экрана (2 %): верхние облака должны подходить к его краю, а не висеть ниже пустой полосой.
        for (condition in listOf(Condition.Partly, Condition.Cloudy, Condition.Rain)) {
            val top = clouds(condition).minOf { it.top }
            assertTrue("$condition: самое верхнее облако начинается на $top", top <= 20.0)
        }
    }

    @Test
    fun spritesLieOnTheSheetApartFromEachOther() {
        for ((name, sprites) in listOf("light" to CloudSprites.light, "storm" to CloudSprites.storm)) {
            for ((i, a) in sprites.withIndex()) {
                assertTrue("$name $i: за краем листа", a.x >= 0 && a.y >= 0 && a.x + a.w <= DiArt.SHEET_W && a.y + a.h <= DiArt.SHEET_H)
                for (j in i + 1 until sprites.size) {
                    val b = sprites[j]
                    val apart = a.x + a.w + GAP <= b.x || b.x + b.w + GAP <= a.x || a.y + a.h + GAP <= b.y || b.y + b.h + GAP <= a.y
                    assertTrue("$name $i и $j слишком близко", apart)
                }
            }
        }
    }

    /** Список прямоугольников должен совпадать с листом: в каждом есть облако (иначе скрипт и список разошлись). */
    @Test
    fun spriteRectsMatchTheCloudMaps() {
        val k = maps.sheetW / DiArt.SHEET_W
        for ((storm, sprites) in listOf(false to CloudSprites.light, true to CloudSprites.storm)) {
            val map = maps.clouds(storm)
            fun alphaAt(x: Double, y: Double): Int {
                val ix = (x * k).toInt().coerceIn(0, maps.sheetW - 1)
                val iy = (y * k).toInt().coerceIn(0, maps.sheetH - 1)
                return map[(iy * maps.sheetW + ix) * 4 + 3].toInt() and 0xFF
            }
            for ((i, r) in sprites.withIndex()) {
                var solid = 0
                var y = r.y.toDouble()
                while (y < r.y + r.h) {
                    var x = r.x.toDouble()
                    while (x < r.x + r.w) {
                        if (alphaAt(x, y) > 128) solid++
                        x += 16.0
                    }
                    y += 16.0
                }
                assertTrue("storm=$storm, облако $i: в прямоугольнике нет облака", solid > 10)
            }
        }
    }

    private companion object {
        /** Зазор между облаками на листе: два блока карты (16 пикселей), чтобы они не смешивались при сжатии. */
        const val GAP = 16
    }

    @Test
    fun lowerCloudsAreMoreTransparentThanUpperOnes() {
        assertEquals(1.0, CloudLayout.alpha(0.0), 1e-9)
        assertEquals(CloudLayout.MIN_ALPHA, CloudLayout.alpha(1.0), 1e-9)
        assertTrue(CloudLayout.alpha(0.3) > CloudLayout.alpha(0.7))
        val list = clouds(Condition.Cloudy)
        assertTrue("верхние плотнее нижних", list.first().alpha >= list.last().alpha)
    }

    /** Дима 23.12.2026: «Влажность 88 %» лежала на тёмной туче среди светлых облаков. */
    @Test
    fun aLoneDarkCloudStaysAboveTheCaptions() {
        for (weather in listOf(SkyWeather.of(Condition.Cloudy), SkyWeather.of(Condition.Rain, 0.1, drizzle = true))) {
            for (cloud in CloudLayout.of(weather).filter { it.storm }) {
                val bottom = DiArt.CLOUD_TOP + (cloud.top + cloud.height) / DiArt.SHEET_H * DiArt.CLOUD_HEIGHT
                assertTrue("$bottom", bottom <= CloudLayout.CAPTIONS_FROM)
            }
        }
        val rain = CloudLayout.of(SkyWeather.of(Condition.Rain, 2.0))
        assertTrue("в дождь темно всё небо", rain.all { it.storm })
    }
}
