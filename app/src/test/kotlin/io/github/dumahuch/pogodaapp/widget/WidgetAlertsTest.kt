package io.github.dumahuch.pogodaapp.widget

import io.github.dumahuch.pogodaapp.weather.AlertFilter
import io.github.dumahuch.pogodaapp.weather.AlertKind
import io.github.dumahuch.pogodaapp.weather.AlertLevel
import io.github.dumahuch.pogodaapp.weather.AlertSet
import io.github.dumahuch.pogodaapp.weather.WeatherAlert
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Duration
import java.time.Instant

class WidgetAlertsTest {
    private val now = Instant.parse("2026-12-08T18:00:00Z")

    private fun stored(level: Int, fromHours: Long, toHours: Long?) =
        WidgetAlerts.Stored(level, now.plus(Duration.ofHours(fromHours)), toHours?.let { now.plus(Duration.ofHours(it)) })

    private fun alert(level: AlertLevel, kind: AlertKind, fromHours: Long, toHours: Long?) = WeatherAlert(
        id = "$level$kind$fromHours", level = level, kind = kind,
        onset = now.plus(Duration.ofHours(fromHours)), expires = toHours?.let { now.plus(Duration.ofHours(it)) }, issued = null,
        headlineDe = "", headlineEn = "", descriptionDe = "", descriptionEn = "", instructionDe = null, instructionEn = null,
    )

    @Test
    fun highestActiveLevelWins() {
        val text = WidgetAlerts.encode(listOf(stored(2, -1, 3), stored(3, -2, null), stored(4, 2, 5)), now)
        // Уровень 4 начнётся через два часа: сейчас самое серьёзное из действующих 3.
        assertEquals(3, WidgetAlerts.levelAt(text, now))
        assertEquals(4, WidgetAlerts.levelAt(text, now.plus(Duration.ofHours(2))))
    }

    @Test
    fun expiredStaleOrBrokenGiveNothing() {
        val text = WidgetAlerts.encode(listOf(stored(2, -3, -1)), now)
        assertNull(WidgetAlerts.levelAt(text, now))
        val fresh = WidgetAlerts.encode(listOf(stored(2, -1, 10)), now)
        assertNull(WidgetAlerts.levelAt(fresh, now.plus(WidgetAlerts.STALE).plusSeconds(1)))
        assertNull(WidgetAlerts.levelAt("мусор", now))
        assertNull(WidgetAlerts.levelAt(null, now))
        assertNull(WidgetAlerts.levelAt(WidgetAlerts.encode(emptyList(), now), now))
    }

    @Test
    fun pickFollowsTheChosenAlerts() {
        val set = AlertSet(
            null,
            listOf(
                alert(AlertLevel.Minor, AlertKind.Wind, -1, 2),
                alert(AlertLevel.Moderate, AlertKind.Fog, -1, 2),
                alert(AlertLevel.Severe, AlertKind.Heat, -1, 2),
                alert(AlertLevel.Moderate, AlertKind.Ice, -1, 2),
            ),
        )
        // По умолчанию: с уровня 2 и выбранные явления (гололёд), уровни 3 и 4 всегда.
        val picked = WidgetAlerts.pick(set, AlertFilter(), now)
        assertEquals(listOf(3, 2), picked.map { it.level })
    }
}
