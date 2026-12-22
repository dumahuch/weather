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
import io.github.dumahuch.pogodaapp.update.UpdateUi
import io.github.dumahuch.pogodaapp.weather.AlertFilter
import io.github.dumahuch.pogodaapp.weather.PollenKind
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** «Настройки» и наложения «Карты» для проверки вёрстки: одни и те же на JVM и на эмуляторе. */
object LayoutScreens {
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
        update = UpdateUi(installed = "0.8.164"),
        updateActions = UpdateActions({}, {}, {}),
        openUpdates = false,
        onOpenedUpdates = {},
        version = VersionEntry("Версия 0.8.164 (8164)") {},
        initialSection = section,
    )

    /** Всё, что лежит поверх карты, без самой подложки. */
    @Composable
    fun Map(layer: MapLayer) {
        val now = Instant.now()
        val state = MapUiState(
            now = now,
            time = now.plus(3, ChronoUnit.HOURS),
            layer = layer,
            playing = false,
            rain = FrameStatus.Ready,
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
