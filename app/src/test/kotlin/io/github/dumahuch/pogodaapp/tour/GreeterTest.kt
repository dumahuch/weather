package io.github.dumahuch.pogodaapp.tour

import io.github.dumahuch.pogodaapp.settings.SettingsStorage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GreeterTest {
    private class Memory : SettingsStorage {
        val values = HashMap<String, String>()
        override fun read(name: String) = values[name]
        override fun write(name: String, value: String) {
            values[name] = value
        }
    }

    private val storage = Memory()
    private fun item(id: Int) = NewsItem(title = id, text = id, picture = null)
    private fun items(vararg ids: Int) = ids.map(::item)

    /** 0.9.4, потом выпуск без новостей, потом 0.9.6 и 0.9.7. */
    private val book = listOf(
        NewsRelease("0.9.7", 9_007, items(7, 8, 9)),
        NewsRelease("0.9.6", 9_006, items(6)),
        NewsRelease("0.9.4", 9_004, items(1, 2, 3)),
    )

    private fun greeter(version: Long, updated: Boolean) = Greeter(storage, version, updated, book)

    @Test
    fun aNewPersonIsOfferedTheTourOnce() {
        val greeter = greeter(9_004, updated = false)
        assertEquals(Greeting.Tour, greeter.next())
        greeter.greeted()
        assertNull(greeter.next())
        assertNull(greeter(9_004, updated = false).next())
    }

    /** Версии до 0.9.4 ничего не запоминали: видно только, что приложение обновлялось. */
    @Test
    fun whoeverUpdatedFromAnOldVersionSeesTheNews() =
        assertEquals(Greeting.Updated(News("0.9.4", items(1, 2, 3))), greeter(9_004, updated = true).next())

    @Test
    fun aNewPersonSeesTheNewsOnlyAfterTheNextUpdate() {
        greeter(9_004, updated = false).greeted()
        assertNull(greeter(9_005, updated = true).next())
        assertEquals(Greeting.Updated(News("0.9.6", items(6))), greeter(9_006, updated = true).next())
    }

    @Test
    fun skippedVersionsAddUpAndTheOldestAreCut() {
        greeter(9_003, updated = false).greeted()
        assertEquals(Greeting.Updated(News("0.9.7", items(7, 8, 9, 6))), greeter(9_007, updated = true).next())
    }

    @Test
    fun withNothingToTellTheTourIsOffered() = assertEquals(Greeting.Tour, greeter(1, updated = true).next())

    @Test
    fun theLatestNewsAreAlwaysAtHand() = assertEquals("0.9.4", NewsBook.latest(book.takeLast(1)).version)

    /** Код версии считается так же, как в сборке, новые версии сверху, в каждой есть что показать. */
    @Test
    fun theBookIsInOrder() {
        for (release in NewsBook.releases) {
            val (major, minor, patch) = release.version.split(".").map(String::toLong)
            assertEquals(release.version, major * 1_000_000 + minor * 1_000 + patch, release.code)
            assertEquals(true, release.items.size in 1..NewsBook.MAX_ITEMS)
        }
        assertEquals(NewsBook.releases.map { it.code }.sortedDescending(), NewsBook.releases.map { it.code })
    }

    @Test
    fun whoeverHasSeenEverythingIsToldNothing() = assertNull(NewsBook.between(Long.MAX_VALUE, 9_007, book))
}
