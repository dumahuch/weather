package io.github.dumahuch.pogodaapp.location

import io.github.dumahuch.pogodaapp.data.GeocodingParser
import io.github.dumahuch.pogodaapp.data.GeocodingSource
import kotlinx.coroutines.CancellationException

/**
 * Название места на языке приложения. Служба адресов телефона отвечает по-русски не всегда: на Pixel при языке ru она
 * отдаёт «Hannover» (замер 01.12.2026). Поэтому ответ [inner] уточняется поиском Open-Meteo (данные GeoNames): в нём ищется то же
 * название на языке [language], берётся ближайший результат не дальше [RADIUS_KM] от точки. Нет результата, нет сети
 * или ошибка: остаётся ответ службы адресов.
 */
class LocalizedPlaceNamer(
    private val inner: PlaceNamer,
    private val geocoding: GeocodingSource?,
    private val language: () -> String,
) : PlaceNamer {

    override suspend fun nameOf(point: GeoPoint): String? {
        val raw = inner.nameOf(point) ?: return null
        return localized(raw, point) ?: raw
    }

    override suspend fun countryCodeOf(point: GeoPoint): String? = inner.countryCodeOf(point)

    override suspend fun postalCodeOf(point: GeoPoint): String? = inner.postalCodeOf(point)

    override suspend fun diagnose(point: GeoPoint): String? = inner.diagnose(point)

    private suspend fun localized(raw: String, point: GeoPoint): String? {
        val source = geocoding ?: return null
        return try {
            val found = GeocodingParser.parse(source.searchRaw(raw, language()))
            nearest(found.map { Triple(it.name, it.latitude, it.longitude) }, point)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    companion object {
        /** Дальше этого результат поиска считается другим городом с тем же названием. */
        const val RADIUS_KM = 25.0

        /** Название ближайшей к [point] записи не дальше [RADIUS_KM]; пусто, если таких нет. */
        internal fun nearest(candidates: List<Triple<String, Double, Double>>, point: GeoPoint): String? =
            candidates
                .map { it to distanceKm(point, GeoPoint(it.second, it.third)) }
                .filter { it.second <= RADIUS_KM }
                .minByOrNull { it.second }
                ?.first?.first
    }
}
