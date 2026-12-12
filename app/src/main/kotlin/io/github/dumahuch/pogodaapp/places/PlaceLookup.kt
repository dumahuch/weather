package io.github.dumahuch.pogodaapp.places

import io.github.dumahuch.pogodaapp.data.GeocodingParser
import io.github.dumahuch.pogodaapp.data.GeocodingSource
import io.github.dumahuch.pogodaapp.location.PlaceNamer
import kotlinx.coroutines.CancellationException

/** Итог поиска названия закреплённого места: найденная запись и была ли ошибка хотя бы в одном запросе. */
data class RelocalizeLookup(val picked: PlaceSuggestion?, val failed: Boolean)

/**
 * Ищет закреплённому месту запись на языке [language]. Сначала по почтовому индексу точки (индекс одинаков на любом
 * языке, названий-тёзок не бывает), затем по прежнему названию. Берётся ближайшая запись не дальше [PlaceRelocalizer.RADIUS_KM].
 */
suspend fun PlaceRelocalizer.lookup(
    place: PinnedPlace,
    language: String,
    namer: PlaceNamer,
    source: GeocodingSource,
): RelocalizeLookup {
    val postal = try {
        namer.postalCodeOf(place.point)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }
    var picked: PlaceSuggestion? = null
    var failed = false
    for (query in listOfNotNull(postal, place.name).distinct()) {
        try {
            picked = pick(place, GeocodingParser.parse(source.searchRaw(query, language)))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed = true
        }
        if (picked != null) break
    }
    return RelocalizeLookup(picked, failed)
}
