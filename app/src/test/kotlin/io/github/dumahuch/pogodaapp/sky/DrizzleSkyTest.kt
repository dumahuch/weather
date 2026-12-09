package io.github.dumahuch.pogodaapp.sky

import io.github.dumahuch.pogodaapp.weather.Condition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Морось на небе и на стекле (0.8.153): мелкая медленная взвесь, ровное серое небо, бисер и плёнка на стекле. */
class DrizzleSkyTest {

    @Test
    fun drizzleFallsSlowerShorterThinnerAndDenserThanRain() {
        val rain = RainField.create(0.0, 390.0, 844.0)
        val drizzle = RainField.create(0.0, 390.0, 844.0, drizzle = true)
        assertTrue("капель мороси больше", drizzle.drops.size > rain.drops.size * 1.5)
        assertTrue("морось медленнее", drizzle.drops.maxOf { it.speed } < rain.drops.maxOf { it.speed } * 0.3)
        assertTrue("крапинки, а не штрихи: ${drizzle.drops.maxOf { it.length }}", drizzle.drops.maxOf { it.length } < 7.0)
        assertTrue("тоньше", drizzle.drops.maxOf { it.width } < rain.drops.maxOf { it.width })
    }

    @Test
    fun drizzleIsOnlyForRainAndTheWindCarriesItFurther() {
        assertTrue(PrecipSpec.of(Condition.Rain, 0.1, 20.0, 270, drizzle = true)!!.drizzle)
        assertFalse(PrecipSpec.of(Condition.Storm, 0.1, 20.0, 270, drizzle = true)!!.drizzle)
        assertEquals(PrecipKind.Snow, PrecipSpec.of(Condition.Snow, 0.1, 20.0, 270, drizzle = true)!!.kind)
        val rain = PrecipSpec.of(Condition.Rain, 0.1, 20.0, 270)!!
        val drizzle = PrecipSpec.of(Condition.Rain, 0.1, 20.0, 270, drizzle = true)!!
        assertTrue("морось сносит сильнее", drizzle.rainTilt > rain.rainTilt)
        assertTrue("наклон в пределах", drizzle.rainTilt <= 0.5 + 1e-9)
    }

    @Test
    fun drizzleSkyIsEvenGrayNotStormClouds() {
        val rain = SkyWeather.of(Condition.Rain, 0.1)
        val drizzle = SkyWeather.of(Condition.Rain, 0.1, drizzle = true)
        assertTrue("светлее дождя", drizzle.dark < rain.dark)
        assertTrue("дымки больше", drizzle.fog > rain.fog)
        assertTrue("облака в основном светлые", drizzle.darkShare <= 0.1 + 1e-9)
        assertEquals("небо затянуто", 1.0, drizzle.deck, 1e-9)
        assertEquals("у других видов признак не действует", SkyWeather.of(Condition.Snow, 0.1), SkyWeather.of(Condition.Snow, 0.1, drizzle = true))
    }

    @Test
    fun drizzleFogsTheGlassEvenWhenItIsDense() {
        val dense = GlassFog.density(Condition.Rain, 1.0, null, null, drizzle = true)
        assertTrue("густая морось плёнку не смывает: $dense", dense > 0.3)
        assertEquals("дождь той же силы плёнку смывает", 0.0, GlassFog.density(Condition.Rain, 1.2, null, null), 1e-9)
        assertEquals("без количества тоже плёнка", dense, GlassFog.density(Condition.Rain, null, null, null, drizzle = true), 1e-9)
    }

    @Test
    fun drizzleOnGlassIsFineBeads() {
        val rain = WetGlassMap.generate(200.0, 120.0, 0.0, share = 1.0)
        val drizzle = WetGlassMap.generate(200.0, 120.0, 0.0, share = 1.0, drizzle = true)
        assertTrue("бисер мельче, капель больше: ${drizzle.drops} против ${rain.drops}", drizzle.drops > rain.drops * 1.3)
        assertTrue(WetGlassMap.DRIZZLE_MAX_RADIUS_DP < WetGlassMap.maxRadius(0.0))
    }

    @Test
    fun checkScreenDrizzleOverridesRealDataAndIsOffByDefault() {
        assertFalse(SkyOverride().active)
        assertFalse(SkyOverride().drizzleOr(false))
        assertTrue("настоящая морось без подстановки погоды", SkyOverride().drizzleOr(true))
        val picked = SkyOverride(condition = Condition.Rain, drizzle = true)
        assertTrue(picked.active)
        assertTrue("подставленная морось без настоящей", picked.drizzleOr(false))
        // Другой вид погоды, подставленный на экране проверки, настоящую морось отменяет.
        assertFalse(SkyOverride(condition = Condition.Cloudy).drizzleOr(true))
    }
}
