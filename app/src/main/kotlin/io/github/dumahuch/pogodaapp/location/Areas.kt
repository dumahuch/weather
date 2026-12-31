package io.github.dumahuch.pogodaapp.location

import io.github.dumahuch.pogodaapp.weather.Area
import io.github.dumahuch.pogodaapp.weather.Coverage

/** В какой области точка: районы DWD дают Германию, остальное решает [Coverage]. */
suspend fun PollenRegionLocator.areaOf(point: GeoPoint): Area = when {
    keyOf(point.latitude, point.longitude) != null -> Area.Germany
    Coverage.inCamsEurope(point.latitude, point.longitude) -> Area.Europe
    else -> Area.Elsewhere
}
