package io.github.dumahuch.pogodaapp.location

import io.github.dumahuch.pogodaapp.data.GeocodingSource
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Название места на языке приложения: ответ службы адресов телефона уточняется поиском Open-Meteo. */
class LocalizedPlaceNamerTest {

    private val hannover = GeoPoint(52.3745, 9.7386)

    private class Inner(private val name: String?) : PlaceNamer {
        override suspend fun nameOf(point: GeoPoint): String? = name
    }

    private class Search(private val raw: String?, val asked: MutableList<Pair<String, String>> = mutableListOf()) : GeocodingSource {
        override suspend fun searchRaw(query: String, language: String): String {
            asked += query to language
            return raw ?: throw java.io.IOException("нет сети")
        }
    }

    private fun result(name: String, lat: Double, lon: Double) = """{"name":"$name","latitude":$lat,"longitude":$lon,"country_code":"DE"}"""

    private fun answer(vararg results: String) = """{"results":[${results.joinToString(",")}]}"""

    private fun namer(name: String?, search: GeocodingSource?, language: String = "ru") =
        LocalizedPlaceNamer(Inner(name), search, { language })

    @Test
    fun nearestResultInTheAppLanguageReplacesTheAnswerOfTheAddressService() = runBlocking {
        val search = Search(answer(result("Ганновер Другой", 50.0, 8.0), result("Ганновер", 52.37, 9.73)))
        assertEquals("Ганновер", namer("Hannover", search).nameOf(hannover))
        assertEquals(listOf("Hannover" to "ru"), search.asked)
    }

    @Test
    fun resultsFartherThanTheRadiusAreAnotherPlace() {
        val far = listOf(Triple("Ганновер", 50.0, 8.0))
        assertNull(LocalizedPlaceNamer.nearest(far, hannover))
        assertEquals("Б", LocalizedPlaceNamer.nearest(listOf(Triple("А", 52.5, 9.9), Triple("Б", 52.38, 9.74)), hannover))
    }

    @Test
    fun withoutResultsOrNetworkTheAnswerOfTheAddressServiceStays() = runBlocking {
        assertEquals("Hannover", namer("Hannover", Search(answer())).nameOf(hannover))
        assertEquals("Hannover", namer("Hannover", Search(null)).nameOf(hannover))
        assertEquals("Hannover", namer("Hannover", null).nameOf(hannover))
    }

    @Test
    fun withoutAnAnswerThereIsNoName() = runBlocking {
        assertNull(namer(null, Search(answer(result("Ганновер", 52.37, 9.73)))).nameOf(hannover))
    }
}
