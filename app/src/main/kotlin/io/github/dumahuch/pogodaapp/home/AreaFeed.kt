package io.github.dumahuch.pogodaapp.home

import io.github.dumahuch.pogodaapp.location.GeoPoint
import io.github.dumahuch.pogodaapp.location.PollenRegionLocator
import io.github.dumahuch.pogodaapp.location.areaOf
import io.github.dumahuch.pogodaapp.location.distanceKm
import io.github.dumahuch.pogodaapp.places.PlacesLogic
import io.github.dumahuch.pogodaapp.weather.Area
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * В какой области ([Area]) места на экране и место самого телефона: по этому прячется то, чего для места нет (вкладка «Карта»,
 * переключатели уведомлений). Пока область не определена, считается Германия: приложение в первую очередь для неё.
 */
internal class AreaFeed(
    private val regions: PollenRegionLocator?,
    private val worker: CoroutineDispatcher,
) {
    private val known = ArrayList<Pair<GeoPoint, Area>>()

    private val mutableHome = MutableStateFlow(Area.Germany)

    /** Область текущего места телефона: по ней работают уведомления, даже когда на экране другое место. */
    val home: StateFlow<Area> = mutableHome.asStateFlow()

    fun of(point: GeoPoint): Area = known.lastOrNull { distanceKm(it.first, point) < PlacesLogic.SAME_PLACE_KM }?.second ?: Area.Germany

    /** Определяет область [point]; [current] значит, что это место телефона. Без файла границ остаётся Германия. */
    suspend fun learn(point: GeoPoint, current: Boolean): Area {
        val locator = regions ?: return Area.Germany
        val area = withContext(worker) { locator.areaOf(point) }
        known.removeAll { it.first == point }
        known.add(point to area)
        if (current) mutableHome.value = area
        return area
    }
}
