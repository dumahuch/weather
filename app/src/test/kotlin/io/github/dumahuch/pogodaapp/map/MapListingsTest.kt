package io.github.dumahuch.pogodaapp.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Списки папок DWD и выбор прогона, когда папка недоступна (03.12.2026 папка свежего прогона ICON-D2 отвечала 404, пока
 * DWD её перезаписывал, и кадр пропадал целиком, хотя прошлый прогон лежал рядом).
 */
class MapListingsTest {

    private val now = Instant.parse("2026-11-09T19:52:00Z")

    /** Час 20:00: прогоны по порядку 18, 15, 12, 09 и 03 UTC. */
    private val hour = Instant.parse("2026-11-09T20:00:00Z")
    private val fresh = IconD2Frame(Instant.parse("2026-11-09T18:00:00Z"), 2)
    private val previous = IconD2Frame(Instant.parse("2026-11-09T15:00:00Z"), 5)

    private fun missing(url: String): Nothing = throw IOException("DWD answered with code 404 для $url")

    @Test
    fun missingFolderOfFreshRunFallsBackToPreviousRun() {
        val asked = mutableListOf<String>()
        val loader = FieldLoader(
            listings = FolderListings { url ->
                asked += url
                when {
                    url.endsWith("/18/clct_mod/") -> missing(url)
                    url.endsWith("/15/clct_mod/") -> "<a href=\"${IconD2Files.fileName(previous)}\">"
                    else -> ""
                }
            },
            bytes = { error("не должно скачиваться") },
            unpack = { it },
        )
        assertEquals(previous, loader.resolve(hour, now, listOf(IconD2Files.CLOUDS)))
        assertEquals(listOf("/18/clct_mod/", "/15/clct_mod/"), asked.map { it.takeLast(13) })
    }

    @Test
    fun noListingReadIsAnErrorNotMissingData() {
        val loader = FieldLoader(listings = FolderListings { url -> missing(url) }, bytes = { error("нет") }, unpack = { it })
        assertThrows(IOException::class.java) { loader.resolve(hour, now, listOf(IconD2Files.CLOUDS)) }
    }

    @Test
    fun unreadFolderAndNoFileElsewhereIsAnErrorNotMissingData() {
        // Свежая папка не прочитана, в прочих часа нет: неизвестно, есть ли час, кадр повторят позже.
        val loader = FieldLoader(
            listings = FolderListings { url -> if (url.endsWith("/18/clct_mod/")) missing(url) else "" },
            bytes = { error("нет") },
            unpack = { it },
        )
        assertThrows(IOException::class.java) { loader.resolve(hour, now, listOf(IconD2Files.CLOUDS)) }
    }

    @Test
    fun allFoldersReadAndNoFileMeansNoData() {
        val loader = FieldLoader(listings = FolderListings { "" }, bytes = { error("нет") }, unpack = { it })
        assertNull(loader.resolve(hour, now, listOf(IconD2Files.CLOUDS)))
    }

    @Test
    fun modelRainAlsoFallsBackToPreviousRun() {
        val rainNow = Instant.parse("2026-11-12T16:30:00Z")
        val older = Instant.parse("2026-11-12T12:00:00Z")
        // Кадр 22:30 считается из накоплений 22:15 и 22:30: у прогона 12 UTC оба в файле 010.
        val loader = ModelRainLoader(
            listings = FolderListings { url ->
                when {
                    url.endsWith("/15/tot_prec/") -> missing(url)
                    url.endsWith("/12/tot_prec/") -> "<a href=\"${IconD2Rain.fileName(older, 10)}\">"
                    else -> ""
                }
            },
            bytes = { error("не должно скачиваться") },
            unpack = { it },
            width = 16,
            height = 12,
        )
        assertEquals(older, loader.runFor(Instant.parse("2026-11-12T22:30:00Z"), rainNow))
    }

    @Test
    fun failedListingIsRememberedForAMinuteByRealClock() {
        var clock = Instant.parse("2026-11-09T20:00:00Z")
        var calls = 0
        var broken = true
        val listings = FolderListings(clock = { clock }) {
            calls++
            if (broken) throw IOException("404") else "<a>"
        }
        val folder = IconD2Files.runFolder(fresh.run)
        assertThrows(IOException::class.java) { listings.get(folder, now) }
        broken = false
        clock = clock.plusSeconds(30)
        // Через 30 секунд та же ошибка без нового запроса, даже если `now` у вызывающего не менялся.
        assertThrows(IOException::class.java) { listings.get(folder, now) }
        assertEquals(1, calls)
        clock = clock.plusSeconds(31)
        assertEquals("<a>", listings.get(folder, now))
        assertEquals(2, calls)
    }

    @Test
    fun slowFolderDoesNotHoldOtherFolders() {
        val slowStarted = CountDownLatch(1)
        val release = CountDownLatch(1)
        val listings = FolderListings { url ->
            if (url.endsWith("/18/clct_mod/")) {
                slowStarted.countDown()
                release.await(10, TimeUnit.SECONDS)
            }
            "<a>"
        }
        val slow = thread { listings.get(IconD2Files.runFolder(fresh.run), now) }
        assertTrue(slowStarted.await(5, TimeUnit.SECONDS))
        var other: String? = null
        val fast = thread { other = listings.get(IconD2Files.runFolder(previous.run), now) }
        fast.join(3_000)
        val doneWhileSlowWaits = other == "<a>"
        release.countDown()
        slow.join(10_000)
        assertTrue("другая папка ждала медленную", doneWhileSlowWaits)
    }
}
