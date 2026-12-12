package io.github.dumahuch.pogodaapp.places

import io.github.dumahuch.pogodaapp.location.GeoPoint
import io.github.dumahuch.pogodaapp.location.distanceKm
import java.util.Locale

/**
 * Подсказка поиска города: название, область, страна и координаты. Область и страна подписаны на языке интерфейса,
 * если у службы поиска есть перевод (иначе английское или местное название).
 */
data class PlaceSuggestion(
    val name: String,
    val admin1: String?,
    val country: String?,
    val countryCode: String?,
    val latitude: Double,
    val longitude: Double,
)

/**
 * Закреплённое место. [id] выводится из координат ([placeId]), по нему лежит файл с сохранённым прогнозом.
 * [language] язык, на котором записаны [name], [admin1] и [country]; пусто у записей старых файлов (язык неизвестен).
 */
data class PinnedPlace(
    val id: String,
    val name: String,
    val admin1: String?,
    val country: String?,
    val latitude: Double,
    val longitude: Double,
    val language: String? = null,
) {
    val point: GeoPoint get() = GeoPoint(latitude, longitude)

    companion object {
        fun of(suggestion: PlaceSuggestion, language: String? = null): PinnedPlace = PinnedPlace(
            id = placeId(suggestion.latitude, suggestion.longitude),
            name = suggestion.name,
            admin1 = suggestion.admin1,
            country = suggestion.country,
            latitude = suggestion.latitude,
            longitude = suggestion.longitude,
            language = language,
        )

        /** Место, найденное по геолокации: службе адресов известно только название. */
        fun ofPoint(point: GeoPoint, name: String, language: String? = null): PinnedPlace = PinnedPlace(
            id = placeId(point.latitude, point.longitude),
            name = name,
            admin1 = null,
            country = null,
            latitude = point.latitude,
            longitude = point.longitude,
            language = language,
        )
    }
}

/**
 * Название закреплённого места на языке приложения. Имя пишется в список на языке момента закрепления, после смены
 * языка оно остаётся прежним («Франкенберг» в немецком интерфейсе, 11.12.2026). Поэтому имя места, записанное на другом
 * языке, спрашивается заново у поиска (как у текущего места, [io.github.dumahuch.pogodaapp.location.LocalizedPlaceNamer]).
 */
object PlaceRelocalizer {
    /** Дальше этого результат поиска считается другим городом с тем же названием. */
    const val RADIUS_KM = 25.0

    /** Нужно ли спрашивать название заново: язык записи не тот, что у приложения (или неизвестен). */
    fun isStale(place: PinnedPlace, language: String): Boolean = place.language != language

    /** Ближайшая к месту запись поиска не дальше [RADIUS_KM]; пусто, если таких нет. */
    fun pick(place: PinnedPlace, found: List<PlaceSuggestion>): PlaceSuggestion? =
        found
            .map { it to distanceKm(place.point, GeoPoint(it.latitude, it.longitude)) }
            .filter { it.second <= RADIUS_KM }
            .minByOrNull { it.second }
            ?.first

    /**
     * Место с названием на языке [language]. Координаты и номер не меняются (по номеру лежит сохранённый прогноз).
     * Нет подходящей записи: название остаётся прежним, но язык помечается, чтобы не спрашивать снова.
     */
    fun apply(place: PinnedPlace, picked: PlaceSuggestion?, language: String): PinnedPlace =
        if (picked == null) {
            place.copy(language = language)
        } else {
            place.copy(name = picked.name, admin1 = picked.admin1, country = picked.country, language = language)
        }
}

/**
 * Какое место показывает приложение: то, где телефон сейчас, одно из закреплённых или найденный поиском город,
 * открытый для просмотра ([Preview]): он нигде не сохраняется, пока его не закрепят (решение Димы 30.10.2026).
 */
sealed interface PlaceChoice {
    data object Current : PlaceChoice
    data class Pinned(val id: String) : PlaceChoice
    data class Preview(val place: PinnedPlace) : PlaceChoice
}

/** Чем кончилась попытка закрепить место. */
enum class PinResult {
    /** Место добавлено в список. */
    Added,

    /** Такое место (в пределах [PlacesLogic.SAME_PLACE_KM]) уже закреплено, показывается оно. */
    AlreadyPinned,

    /** В списке уже [PlacesLogic.MAX_PINNED] мест. */
    ListFull,
}

/** Сообщение на экране мест. Текст подбирает экран (на трёх языках). */
enum class PlacesMessage {
    /** Список полон: чтобы добавить место, надо открепить одно из пяти. */
    ListFull,

    /** Телефон определяет, где он. */
    Locating,

    /** Место определить не удалось (геолокация выключена, нет сигнала или нет доступа). */
    LocateFailed,
}

object PlacesLogic {
    /** Сколько мест можно закрепить (решение Димы 30.10.2026). */
    const val MAX_PINNED = 5

    /** Места ближе этого расстояния считаются одним и тем же (как в остальном приложении). */
    const val SAME_PLACE_KM = 2.0

    /** Короче запрос не отправляется: служба поиска на один знак ничего не отвечает, на два ищет только точное имя. */
    const val MIN_QUERY_LENGTH = 2

    /**
     * Подсказки в порядке показа: сначала места страны, где находится телефон ([homeCountryCode]), потом остальные.
     * Внутри каждой группы остаётся порядок службы поиска (по значимости). Одинаковые места (в пределах километра)
     * показываются один раз.
     */
    fun rank(suggestions: List<PlaceSuggestion>, homeCountryCode: String?): List<PlaceSuggestion> {
        val unique = ArrayList<PlaceSuggestion>()
        for (item in suggestions) {
            val duplicate = unique.any {
                it.name == item.name && distanceKm(GeoPoint(it.latitude, it.longitude), GeoPoint(item.latitude, item.longitude)) < 1.0
            }
            if (!duplicate) unique += item
        }
        val home = homeCountryCode?.takeIf { it.isNotBlank() }
        if (home == null) return unique
        return unique.sortedBy { if (it.countryCode.equals(home, ignoreCase = true)) 0 else 1 }
    }

    /** Закреплённое место, которое совпадает с точкой (в пределах [SAME_PLACE_KM]), если есть. */
    fun findSame(pinned: List<PinnedPlace>, latitude: Double, longitude: Double): PinnedPlace? {
        val point = GeoPoint(latitude, longitude)
        return pinned.firstOrNull { distanceKm(it.point, point) < SAME_PLACE_KM }
    }
}

/** Область и страна без названия: вторая строка подсказки. Пусто, если ни того ни другого нет. */
fun placeRegionLine(name: String, admin1: String?, country: String?): String =
    listOfNotNull(admin1, country)
        .map { it.trim() }
        .filter { it.isNotEmpty() && it != name.trim() }
        .distinct()
        .joinToString(" · ")

/** Устойчивый номер места по координатам, округлённым до сотых долей градуса: «52.37_9.74». */
fun placeId(latitude: Double, longitude: Double): String =
    String.format(Locale.ROOT, "%.2f_%.2f", latitude, longitude)
