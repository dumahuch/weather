package io.github.dumahuch.pogodaapp.layout

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import io.github.dumahuch.pogodaapp.settings.CardFill
import io.github.dumahuch.pogodaapp.settings.CardShadow
import io.github.dumahuch.pogodaapp.settings.MapPreload
import io.github.dumahuch.pogodaapp.settings.NotificationPrefs
import io.github.dumahuch.pogodaapp.settings.WeatherIconStyle
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.components.Glass
import io.github.dumahuch.pogodaapp.ui.components.LocalGlass
import io.github.dumahuch.pogodaapp.ui.map.FrameStatus
import io.github.dumahuch.pogodaapp.ui.map.MapBackground
import io.github.dumahuch.pogodaapp.ui.map.MapControls
import io.github.dumahuch.pogodaapp.ui.map.MapLayer
import io.github.dumahuch.pogodaapp.ui.map.MapPalette
import io.github.dumahuch.pogodaapp.ui.map.MapUiState
import io.github.dumahuch.pogodaapp.ui.settings.SettingsScreen
import io.github.dumahuch.pogodaapp.ui.settings.UpdateActions
import io.github.dumahuch.pogodaapp.ui.settings.VersionEntry
import io.github.dumahuch.pogodaapp.update.ReleaseOffer
import io.github.dumahuch.pogodaapp.update.UpdateUi
import io.github.dumahuch.pogodaapp.weather.AlertFilter
import io.github.dumahuch.pogodaapp.weather.PollenKind
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** «Настройки» и наложения «Карты» для проверки вёрстки: одни и те же на JVM и на эмуляторе. */
object LayoutScreens {
    /** Понедельник, 19:00 в Берлине: через три часа панель пишет самую широкую подпись («Mo., 22:00», «Mon, 22:00»). */
    private val MAP_NOW: Instant = Instant.parse("2027-01-04T18:00:00Z")

    /** Настройки с раскрытым разделом [section]; все выключатели включены, чтобы строк было как можно больше. */
    @Composable
    fun Settings(section: Int) = SettingsScreen(
        cardShadow = CardShadow.Soft,
        onCardShadow = {},
        cardFill = CardFill.Glass,
        onCardFill = {},
        iconStyle = WeatherIconStyle.Glass,
        onIconStyle = {},
        mapPreload = MapPreload.WifiOnly,
        onMapPreload = {},
        mapMorning = true,
        onMapMorning = {},
        notifications = NotificationPrefs(
            inShade = true,
            inStatusBar = true,
            alerts = true,
            rainSoon = true,
            pollen = true,
            summary = true,
        ),
        onNotification = { _, _ -> },
        onLockScreen = {},
        notificationsBlocked = true,
        onOpenNotificationSettings = {},
        onSummaryTime = {},
        pollenKinds = PollenKind.entries.toSet(),
        onPollenKind = { _, _ -> },
        alertFilter = AlertFilter(),
        onAlertMinLevel = {},
        onAlertKind = { _, _ -> },
        noticeError = null,
        // С вышедшей версией: карточка обновления наверху тоже проверяется на всех окнах.
        update = UpdateUi(installed = "0.8.164", offer = ReleaseOffer("0.8.200", "https://github.com/dumahuch/weather/releases/download/v0.8.200/a.apk", "00", 13_000_000)),
        updateActions = UpdateActions({}, {}, {}),
        openUpdates = false,
        onOpenedUpdates = {},
        version = VersionEntry("Версия 0.8.164 (8164)") {},
        initialSection = section,
    )

    /** Всё, что лежит поверх карты, без самой подложки. */
    @Composable
    fun Map(layer: MapLayer, rain: FrameStatus = FrameStatus.Ready) {
        // Время задано, а не берётся с часов: ширина даты на панели зависит от числа цифр и дня недели.
        val now = MAP_NOW
        val state = MapUiState(
            now = now,
            time = now.plus(3, ChronoUnit.HOURS),
            layer = layer,
            playing = false,
            rain = rain,
            clouds = FrameStatus.Ready,
            field = FrameStatus.Ready,
            framesDone = 1,
            framesTotal = 1,
            modelRun = now,
        )
        CompositionLocalProvider(
            LocalPogodaPalette provides MapPalette,
            LocalGlass provides Glass.flat(MapPalette),
            LocalContentColor provides MapPalette.ink,
        ) {
            Box(Modifier.fillMaxSize().background(MapBackground)) {
                MapControls(
                    state = state,
                    zone = ZoneId.of("Europe/Berlin"),
                    baseFailed = false,
                    canLocate = true,
                    onLocate = {},
                    onLayer = {},
                    onRetry = {},
                    onPlay = {},
                    onTime = {},
                    onSettled = {},
                )
            }
        }
    }
}
