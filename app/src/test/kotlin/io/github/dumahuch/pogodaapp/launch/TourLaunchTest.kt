package io.github.dumahuch.pogodaapp.launch

import android.Manifest
import android.app.Application
import android.location.Location
import android.location.LocationManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.settings.PreferencesSettingsStorage
import io.github.dumahuch.pogodaapp.tour.Greeter
import io.github.dumahuch.pogodaapp.tour.TourStep
import io.github.dumahuch.pogodaapp.ui.tour.TOUR_HOLE_TAG
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Знакомство с приложением на настоящих экранах: предложение при первом запуске, каждая подсказка открывает свой экран и
 * находит на нём своё место, а после показа приложение на «Главной». «Карту» показать нечем (её машинного кода для
 * компьютера нет), метки на ней проверяет `TourLayoutTest`.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "ru-w412dp-h915dp-420dpi")
class TourLaunchTest {
    private val app: Application = ApplicationProvider.getApplicationContext()

    private fun text(id: Int) = app.getString(id)

    @Before
    fun prepare() {
        FakeWeb.install()
        FakeWeb.asked.clear()
        FakeWeb.online = true
        FakeWeb.weatherCode = 63
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.POST_NOTIFICATIONS)
        val places = shadowOf(app.getSystemService(LocationManager::class.java))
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

    /** Ждёт подсказку [step] и того, что карточка проявилась; снимок в app/build/launch. */
    private fun AppRobot.tip(step: TourStep) {
        waitFor(text(step.title))
        // Без места карточка встала бы посреди затемнения: человек увидел бы текст ни о чём.
        if (step.target != null) waitUntil("окно у подсказки $step") { hasTag(TOUR_HOLE_TAG) }
        frames(SETTLED_FRAMES)
        draw("tour-${step.ordinal + 1}-${step.name}")
    }

    @Test
    fun theFirstLaunchOffersATourAndItLeadsThroughTheApp() = AppRobot().use { robot ->
        robot.waitFor(text(R.string.tour_offer_title))
        robot.frames(SETTLED_FRAMES)
        robot.draw("tour-0-offer")
        robot.click(text(R.string.tour_offer_yes))
        for (step in TourStep.entries.takeWhile { it != TourStep.MapLayers }) {
            robot.tip(step)
            if (step != TourStep.Days) robot.click(text(R.string.tour_next))
        }
        robot.jumpTo(TourStep.Notices)
        for (step in listOf(TourStep.Notices, TourStep.Widget)) {
            robot.tip(step)
            robot.click(text(R.string.tour_next))
        }
        robot.tip(TourStep.About)
        robot.click(text(R.string.tour_done))
        robot.waitFor(text(R.string.hourly_title))
        robot.frames(SETTLED_FRAMES)
        robot.draw("tour-after")
        assertFalse(robot.has(text(R.string.tour_about_title)))
        // Второй раз не предлагается, а в настройках знакомство есть.
        robot.leaveAndReturn()
        robot.frames(QUIET_FRAMES)
        assertFalse(robot.has(text(R.string.tour_offer_title)))
    }

    @Test
    fun backGoesToThePreviousTipAndClosesTheFirst() = AppRobot().use { robot ->
        robot.click(text(R.string.tour_offer_yes))
        robot.tip(TourStep.Place)
        robot.click(text(R.string.tour_next))
        robot.tip(TourStep.Captions)
        robot.back()
        robot.tip(TourStep.Place)
        robot.back()
        robot.waitGone(text(TourStep.Place.title))
        robot.waitFor(text(R.string.hourly_title))
    }

    /** Крестик посреди перехода на другой экран: приложение всё равно возвращается на «Главную». */
    @Test
    fun closingOnTheWayReturnsHome() = AppRobot().use { robot ->
        robot.click(text(R.string.tour_offer_no))
        robot.waitGone(text(R.string.tour_offer_title))
        for (step in listOf(TourStep.Tomorrow, TourStep.Days, TourStep.About)) {
            robot.jumpTo(step)
            robot.click(text(R.string.tour_close))
            robot.waitFor(text(R.string.hourly_title))
            robot.frames(SETTLED_FRAMES)
            assertTrue("после $step", robot.has(text(R.string.home_show_tomorrow)))
        }
    }

    @Test
    fun afterAnUpdateItTellsWhatIsNewOnce() {
        shadowOf(app.packageManager).getInternalMutablePackageInfo(app.packageName).apply {
            longVersionCode = 9_004
            firstInstallTime = 1
            lastUpdateTime = 2
        }
        AppRobot().use { robot ->
            robot.waitFor(text(R.string.news_rain_title))
            // Виджет для картинки рисуется в фоне, настоящим временем.
            robot.frames(QUIET_FRAMES * 3)
            robot.draw("news")
            robot.click(text(R.string.news_ok))
            robot.waitGone(text(R.string.news_rain_title))
        }
        AppRobot().use { robot ->
            robot.waitFor(text(R.string.hourly_title))
            robot.frames(QUIET_FRAMES)
            assertFalse(robot.has(text(R.string.news_rain_title)))
            robot.click(text(R.string.settings_title))
            robot.click(text(R.string.settings_section_about))
            robot.frames(SETTLED_FRAMES)
            robot.draw("tour-settings")
            robot.click(text(R.string.news_title))
            robot.waitFor(text(R.string.news_rain_title))
            robot.frames(SETTLED_FRAMES)
            robot.click(text(R.string.news_tour))
            robot.tip(TourStep.Place)
        }
    }

    /** Нет прогноза: предлагать нечего, встретить приложение успеет потом. */
    @Test
    fun withoutWeatherNobodyIsGreeted() {
        FakeWeb.online = false
        AppRobot().use { robot ->
            robot.waitFor(text(R.string.nodata_text))
            robot.frames(QUIET_FRAMES)
            assertFalse(robot.has(text(R.string.tour_offer_title)))
        }
        check(PreferencesSettingsStorage(app).read(Greeter.KEY) == null)
    }

    private companion object {
        const val SETTLED_FRAMES = 30

        /** Дольше, чем приложение выжидает перед приветствием. */
        const val QUIET_FRAMES = 120
    }
}
