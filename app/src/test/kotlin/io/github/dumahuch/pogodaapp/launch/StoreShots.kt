package io.github.dumahuch.pogodaapp.launch

import android.Manifest
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.location.Location
import android.location.LocationManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.data.OpenMeteoParser
import io.github.dumahuch.pogodaapp.places.FilePinnedPlacesStorage
import io.github.dumahuch.pogodaapp.places.PinnedPlace
import io.github.dumahuch.pogodaapp.settings.WeatherIconStyle
import io.github.dumahuch.pogodaapp.settings.PreferencesSettingsStorage
import io.github.dumahuch.pogodaapp.tour.Greeter
import io.github.dumahuch.pogodaapp.weather.Place
import io.github.dumahuch.pogodaapp.widget.WidgetLayouts
import io.github.dumahuch.pogodaapp.widget.WidgetModel
import io.github.dumahuch.pogodaapp.widget.WidgetModels
import io.github.dumahuch.pogodaapp.widget.WidgetRenderer
import io.github.dumahuch.pogodaapp.widget.WidgetSky
import io.github.dumahuch.pogodaapp.widget.WidgetStyle
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.net.URL
import java.time.Instant

/**
 * Снимки «Главной», «Подробно», «Солнца и Луны» и «Прогноза» для README и магазинов, на немецком: приложение в первую очередь для Германии. Обычный прогон
 * тестов это пропускает: снимает `store/shots.sh`, он задаёт сцену и подменяет часы (libfaketime), чтобы небо, часы в
 * ленте и восход с закатом были от одного и того же времени. Погода выдуманная, место Берлин.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "de-w412dp-h892dp-420dpi")
class StoreShots {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val scene = System.getenv("STORE_SCENE")

    private fun text(id: Int) = app.getString(id)

    @Before
    fun prepare() {
        assumeTrue(scene != null)
        FakeWeb.install()
        FakeWeb.online = true
        FakeWeb.own = StoreWeather(checkNotNull(scene))::answer
        PreferencesSettingsStorage(app).write(Greeter.KEY, Long.MAX_VALUE.toString())
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)
        val places = shadowOf(app.getSystemService(LocationManager::class.java))
        places.setLocationEnabled(true)
        places.setProviderEnabled(LocationManager.NETWORK_PROVIDER, true)
        places.simulateLocation(
            Location(LocationManager.NETWORK_PROVIDER).apply {
                latitude = LATITUDE
                longitude = LONGITUDE
                accuracy = 100f
                time = System.currentTimeMillis()
                elapsedRealtimeNanos = 1
            },
        )
    }

    @Test
    fun shoot() {
        FilePinnedPlacesStorage(File(app.filesDir, "pinned_places.json"))
            .save(listOf(PinnedPlace("berlin", BERLIN, null, null, LATITUDE, LONGITUDE, "de")))
        AppRobot().use { robot -> robot.scene() }
    }

    private fun AppRobot.scene() {
        // Место берётся из закреплённых: так в шапке название, а не «Текущее место».
        waitFor(text(R.string.hourly_title))
        if (!has(BERLIN)) {
            click(text(R.string.place_current))
            waitForHeading(text(R.string.places_title))
            click(BERLIN)
            waitFor(BERLIN)
            frames(PAGE)
        }
        waitFor(text(R.string.hourly_title))
        frames(SETTLE)
        if (scene != "day") {
            // Капли на стекле копятся полторы минуты (GlassDrops, SOAK_SECONDS): первый снимок запускает отсчёт.
            draw(checkNotNull(scene))
            if (scene == "rain") frames(SOAKING)
            draw(checkNotNull(scene))
            return
        }
        widgets()
        draw("home-day")
        click(text(R.string.tab_details))
        waitForHeading(text(R.string.tab_details))
        frames(SETTLE)
        draw("details")
        click(text(R.string.tile_sun_moon))
        waitForHeading(text(R.string.tile_sun_moon))
        frames(SETTLE)
        draw("sunmoon")
        back()
        frames(PAGE)
        click(text(R.string.tab_forecast))
        waitForHeading(text(R.string.tab_forecast))
        frames(SETTLE)
        draw("forecast")
    }

    /** Три размера виджета теми же картинками, что приложение кладёт на рабочий стол (сам стол без телефона не нарисовать). */
    private fun widgets() {
        val forecast = OpenMeteoParser.parse(checkNotNull(FakeWeb.own?.invoke(URL("https://api.open-meteo.com/v1/forecast"))))
        val model = checkNotNull(WidgetModels.ofStored(Place(LATITUDE, LONGITUDE, BERLIN), forecast, Instant.now()))
        val density = app.resources.displayMetrics.density
        val out = File("build/launch").apply { mkdirs() }
        for ((name, width, height) in WIDGETS) {
            val picture = WidgetRenderer(app).render(
                model,
                WidgetLayouts.pick(width, height),
                (width * density).toInt(),
                (height * density).toInt(),
                density,
                WidgetStyle(),
                WeatherIconStyle.Glass,
            )
            File(out, "widget-$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
            picture.recycle()
        }
        backgrounds(model)
    }

    /** Небо приложения без интерфейса: подложка картинок для магазинов (store/compose.py). */
    private fun backgrounds(model: WidgetModel) {
        for ((name, width, height) in BACKGROUNDS) {
            val picture = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val scale = width / BACKGROUND_DP
            val canvas = Canvas(picture)
            canvas.scale(scale, scale)
            WidgetSky(app, screen = true).draw(canvas, BACKGROUND_DP, height / scale, scale, model)
            File("build/launch", "sky-$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
            picture.recycle()
        }
    }

    private companion object {
        /** Размеры в dp: клетки 4×2, 2×2 и 4×1 на Pixel. */
        val WIDGETS = listOf(Triple("wide", 367, 243), Triple("square", 180, 228), Triple("strip", 367, 117))
        val BACKGROUNDS = listOf(Triple("phone", 1080, 1920), Triple("feature", 1024, 500))
        const val BACKGROUND_DP = 411f
        const val BERLIN = "Berlin"
        const val LATITUDE = 52.52
        const val LONGITUDE = 13.405
        const val PAGE = 40
        const val SETTLE = 200
        const val SOAKING = 6000
    }
}
