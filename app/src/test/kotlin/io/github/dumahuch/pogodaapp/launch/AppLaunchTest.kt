package io.github.dumahuch.pogodaapp.launch

import android.Manifest
import android.app.Application
import android.graphics.Color
import android.location.Location
import android.location.LocationManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.crash.CrashKeeper
import io.github.dumahuch.pogodaapp.data.ForecastCache
import io.github.dumahuch.pogodaapp.settings.PreferencesSettingsStorage
import io.github.dumahuch.pogodaapp.sky.SkyOverride
import io.github.dumahuch.pogodaapp.tour.Greeter
import io.github.dumahuch.pogodaapp.weather.Condition
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Приложение запускается целиком, настоящим окном со своим небом, стеклом, сохранением и загрузкой (Robolectric, без
 * телефона): все страницы, восемь погод, без сети, без доступа к месту. До 26.12.2026 собранное приложение до выпуска
 * сам никто не запускал. Не входит «Карта»: её машинного кода (MapLibre) для компьютера нет.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "ru-w412dp-h915dp-420dpi")
class AppLaunchTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val places = shadowOf(app.getSystemService(LocationManager::class.java))

    private fun text(id: Int) = app.getString(id)

    @Before
    fun prepare() {
        FakeWeb.install()
        FakeWeb.asked.clear()
        FakeWeb.online = true
        FakeWeb.weatherCode = RAIN
        FakeWeb.weakRainOutside = false
        FakeWeb.noCities = false
        FakeWeb.warnings = false
        // Знакомство и «Что нового» проверяет TourLaunchTest, здесь человек их уже видел.
        PreferencesSettingsStorage(app).write(Greeter.KEY, Long.MAX_VALUE.toString())
        // Разрешение на уведомления не выдаётся: их окно система покажет сама, приложение работает и так.
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)
        places.setLocationEnabled(true)
        places.setProviderEnabled(LocationManager.NETWORK_PROVIDER, true)
        places.simulateLocation(
            Location(LocationManager.NETWORK_PROVIDER).apply {
                latitude = 52.37
                longitude = 9.73
                accuracy = 100f
                time = System.currentTimeMillis()
                elapsedRealtimeNanos = 1
            },
        )
    }

    @Test
    fun everyPageOpensAndCloses() = AppRobot().use { robot ->
        robot.waitFor(text(R.string.hourly_title))
        robot.page(open = text(R.string.tile_humidity), title = text(R.string.tile_humidity))
        robot.page(open = text(R.string.tile_wind_now), title = text(R.string.tile_wind_now))
        robot.page(open = "${text(R.string.wx_rain)}:", title = text(R.string.tile_precipitation))
        robot.click(text(R.string.tab_details))
        robot.waitForHeading(text(R.string.tab_details))
        for (tile in listOf(R.string.tile_air, R.string.tile_pollen, R.string.tile_pressure, R.string.tile_uv, R.string.tile_sun_moon)) {
            robot.page(open = text(tile), title = text(tile))
        }
        robot.click(text(R.string.tab_forecast))
        robot.waitForHeading(text(R.string.tab_forecast))
        robot.page(open = text(R.string.today), title = text(R.string.today))
        robot.click(text(R.string.tab_home))
        robot.page(open = text(R.string.settings_title), title = text(R.string.settings_title))
        robot.page(open = text(R.string.place_current), title = text(R.string.places_title))
        robot.leaveAndReturn()
        robot.waitFor(text(R.string.hourly_title))
    }

    /** Нажали другую вкладку и сразу прежнюю: остаётся прежняя. До 30.12.2026 недоигранная смена всё равно уводила. */
    @Test
    fun aTabChangedBackAtOnceStays() = AppRobot().use { robot ->
        robot.waitFor(text(R.string.hourly_title))
        robot.click(text(R.string.tab_forecast))
        robot.click(text(R.string.tab_home))
        robot.frames(PAGE_FRAMES)
        assertTrue(robot.has(text(R.string.hourly_title)))
        robot.page(open = text(R.string.tile_humidity), title = text(R.string.tile_humidity))
    }

    private fun AppRobot.page(open: String, title: String) {
        click(open)
        waitForHeading(title)
        frames(PAGE_FRAMES)
        draw("page-$title")
        back()
        frames(PAGE_FRAMES)
    }

    @Test
    fun everyWeatherIsDrawn() {
        for ((name, code) in WEATHERS) {
            FakeWeb.weatherCode = code
            AppRobot().use { robot ->
                robot.waitFor(text(R.string.hourly_title))
                robot.frames(WEATHER_FRAMES)
                robot.draw("weather-$name")
            }
        }
    }

    /** Прогноз сух, а радар видит слабый дождь (Дима 23.12.2026: «показывает сухо, а на улице морось»): шапка, страница и карточка согласны. */
    @Test
    fun weakRainOutsideIsShownEverywhere() {
        FakeWeb.weatherCode = CLOUDY
        FakeWeb.weakRainOutside = true
        AppRobot().use { robot ->
            robot.waitFor("${text(R.string.wx_rain)}:")
            robot.frames(WEATHER_FRAMES)
            robot.draw("now-weak-rain")
            robot.click("${text(R.string.wx_rain)}:")
            robot.waitForHeading(text(R.string.tile_precipitation))
            robot.waitFor(text(R.string.radar_raining))
            robot.frames(PAGE_FRAMES)
            robot.draw("now-weak-rain-page")
        }
    }

    /**
     * Ночью ни на одном кадре не видно дневного фона-подложки: ни когда небо пересчитано и готовая картинка записывается
     * заново, ни после возвращения в приложение. До 27.12.2026 кадр записи был без неба и холмов.
     */
    @Test
    fun theNightSkyIsThereOnEveryFrame() = AppRobot().use { robot ->
        // Точка на холмах, ниже туч: тучи рисуются всегда и пропажу неба закрывали бы.
        fun light() = robot.draw("night-frame") { Color.luminance(it.getPixel(it.width - 40, it.height * 62 / 100)) }
        fun checkFrames(moment: String) = repeat(STILL_FRAMES) { frame ->
            val light = light()
            assertTrue("$moment, кадр $frame: светлота $light", light < NIGHT_LUMINANCE)
        }
        robot.waitFor(text(R.string.hourly_title))
        robot.show(SkyOverride(solarHour = 1.0, condition = Condition.Rain))
        // Картины неба читаются с диска и проявляются поверх подложки: сначала дождаться ночи.
        robot.waitUntil("ночное небо") { light() < NIGHT_LUMINANCE }
        robot.frames(WEATHER_FRAMES)
        robot.show(SkyOverride(solarHour = 2.0, condition = Condition.Rain))
        checkFrames("небо пересчитано")
        robot.leaveAndReturn()
        checkFrames("вернулись")
    }

    /**
     * То же на внутренних страницах, где небо не в фокусе: переход туда и обратно и страница, открытая до первого неба. До
     * 30.12.2026 на один кадр пропадало всё небо, во втором случае заднее небо с холмами. Меряется середина яркостей по
     * всему кадру: карточки едут, и отдельная точка попадает то на букву, то на кромку.
     */
    @Test
    @Config(qualifiers = "+mdpi")
    fun theSoftNightSkyIsThereOnEveryFrame() {
        val night = SkyOverride(solarHour = 1.0, condition = Condition.Clear)
        fun AppRobot.light() = draw("night-frame") { picture ->
            val points = (1..19).flatMap { y -> (1..9).map { x -> picture.getPixel(picture.width * x / 10, picture.height * y / 20) } }
            points.map(Color::luminance).sorted()[points.size / 2]
        }
        fun AppRobot.checkFrames(moment: String) = repeat(FOCUS_FRAMES) { frame ->
            val light = light()
            assertTrue("$moment, кадр $frame: светлота $light", light < NIGHT_LUMINANCE)
        }
        AppRobot().use { robot ->
            robot.waitFor(text(R.string.hourly_title))
            robot.show(night)
            robot.waitUntil("ночное небо") { robot.light() < NIGHT_LUMINANCE }
            robot.frames(WEATHER_FRAMES)
            robot.click(text(R.string.settings_title))
            robot.checkFrames("открыли настройки")
            robot.back()
            robot.checkFrames("вернулись")
        }
        AppRobot().use { robot ->
            robot.click(text(R.string.settings_title))
            robot.show(night)
            // Небо проявилось, но ещё ни разу не нарисовано: его картинки создаются уже на внутренней странице.
            robot.frames(REVEAL_FRAMES)
            robot.checkFrames("настройки сразу после запуска")
            robot.back()
            robot.checkFrames("вернулись с них")
        }
    }

    @Test
    fun withoutNetworkItSaysSoAndRecovers() {
        FakeWeb.online = false
        AppRobot().use { robot ->
            robot.waitFor(text(R.string.nodata_text))
            robot.draw("no-network")
            FakeWeb.online = true
            robot.click(text(R.string.retry))
            robot.waitFor(text(R.string.hourly_title))
            robot.waitUntil("прогноз сохранён") { File(app.filesDir, ForecastCache.CURRENT_PLACE_FILE).exists() }
        }
        // Прогноз сохранён: следующий запуск без сети показывает его, а не пустой экран.
        FakeWeb.online = false
        AppRobot().use { robot ->
            robot.waitFor(text(R.string.offline_title))
            robot.waitFor(text(R.string.hourly_title))
            robot.draw("saved-forecast")
        }
    }

    @Test
    fun withoutPermissionItAsksForIt() {
        shadowOf(app).denyPermissions(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)
        AppRobot().use { robot ->
            robot.waitFor(text(R.string.noloc_allow))
            robot.draw("no-permission")
            for (tab in listOf(R.string.tab_details, R.string.tab_forecast)) {
                robot.click(text(tab))
                robot.waitForHeading(text(tab))
                robot.frames(PAGE_FRAMES)
            }
        }
    }

    @Test
    fun withoutPlaceItOffersToFindACity() {
        places.setLocationEnabled(false)
        AppRobot().use { robot ->
            robot.waitFor(text(R.string.place_lost_text))
            robot.draw("no-place")
            robot.click(text(R.string.places_find))
            robot.waitFor(text(R.string.places_search_hint))
            robot.frames(PAGE_FRAMES)
        }
    }

    /** Радар не ответил, а прогноз есть: на странице осадков вместо карточки радара сценка с повтором. */
    @Test
    fun theSilentRadarHasItsCard() = AppRobot().use { robot ->
        robot.waitFor("${text(R.string.wx_rain)}:")
        robot.click("${text(R.string.wx_rain)}:")
        robot.waitForHeading(text(R.string.tile_precipitation))
        robot.waitFor(text(R.string.radar_silent_text))
        robot.frames(PAGE_FRAMES)
        robot.draw("radar-silent")
    }

    @Test
    fun citySearchSaysWhatWentWrong() {
        places.setLocationEnabled(false)
        AppRobot().use { robot ->
            robot.click(text(R.string.places_find))
            robot.type("Hamburg")
            robot.waitFor(text(R.string.search_offline_text))
            robot.frames(PAGE_FRAMES)
            robot.draw("search-offline")
            FakeWeb.noCities = true
            robot.type("Gannoferr")
            robot.waitFor(text(R.string.search_none_text))
            robot.frames(PAGE_FRAMES)
            robot.draw("search-none")
        }
    }

    /** Предупреждения всех уровней на «Главной»: три плашки и «Ещё». */
    @Test
    fun warningsOfEveryLevelAreDrawn() {
        FakeWeb.warnings = true
        AppRobot().use { robot ->
            robot.waitFor(text(R.string.hourly_title))
            robot.waitFor(app.getString(R.string.alert_level_line, 4, "").trim())
            robot.frames(WEATHER_FRAMES)
            robot.draw("warnings")
            robot.show(SkyOverride(solarHour = 13.0, condition = Condition.Clear))
            robot.frames(WEATHER_FRAMES * 2)
            robot.draw("warnings-day")
        }
    }

    @Test
    fun settingsSectionsAreDrawnAtNight() = AppRobot().use { robot ->
        robot.waitFor(text(R.string.hourly_title))
        robot.show(SkyOverride(solarHour = 1.0, condition = Condition.Clear))
        robot.click(text(R.string.settings_title))
        robot.click(text(R.string.settings_notifications))
        robot.waitFor(text(R.string.settings_group_weather))
        robot.frames(PAGE_FRAMES)
        robot.draw("settings-notices-night")
        robot.click(text(R.string.settings_section_view))
        robot.click(text(R.string.settings_card_fill))
        robot.waitFor(text(R.string.settings_fill_dark))
        robot.frames(PAGE_FRAMES)
        robot.draw("settings-view-night")
    }

    @Test
    fun afterACrashItAsksOnceAboutTheReport() {
        val keeper = CrashKeeper(app)
        Thread.sleep(2)
        keeper.record("main", IllegalStateException("пробное падение"))
        AppRobot().use { robot ->
            robot.waitFor(text(R.string.crash_title))
            robot.click(text(R.string.crash_show_report))
            robot.waitFor("IllegalStateException")
            robot.draw("crash-report")
            robot.click(text(R.string.crash_later))
            robot.waitGone(text(R.string.crash_title))
        }
        AppRobot().use { robot ->
            robot.waitFor(text(R.string.hourly_title))
            robot.frames(WEATHER_FRAMES)
            assertFalse(robot.has(text(R.string.crash_title)))
        }
    }

    private companion object {
        const val RAIN = 63
        const val CLOUDY = 3
        const val PAGE_FRAMES = 40
        const val WEATHER_FRAMES = 60

        /** Кадров с запасом на все шаги готовой картинки неба: напрямую, запись, готовая. */
        const val STILL_FRAMES = 4
        const val NIGHT_LUMINANCE = 0.1f

        /** Кадров по два на снимок: с запасом на уход неба из фокуса (0,3 с). */
        const val FOCUS_FRAMES = 16

        /** Кадров с запасом, чтобы картины прочитались и небо проявилось (0,6 с). */
        const val REVEAL_FRAMES = 150

        val WEATHERS = mapOf(
            "clear" to 0, "partly" to 2, "cloudy" to 3, "fog" to 45, "drizzle" to 53, "rain" to RAIN, "snow" to 73, "storm" to 95,
        )
    }
}
