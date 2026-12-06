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
                    Grib2Test.tag(url) == "CLCT_MOD 18" -> missing(url)
                    Grib2Test.tag(url) == "CLCT_MOD 15" -> "<a href=\"${IconD2Files.fileName(previous)}\">"
                    else -> ""
                }
            },
            bytes = { error("не должно скачиваться") },
            decode = Grib2Test.decoder(columns = 2),
        )
        assertEquals(previous, loader.resolve(hour, now, listOf(IconD2Files.CLOUDS)))
        assertEquals(listOf("CLCT_MOD 18", "CLCT_MOD 15"), asked.map { Grib2Test.tag(it) })
    }

    @Test
    fun noListingReadIsAnErrorNotMissingData() {
        val loader = FieldLoader(listings = FolderListings { url -> missing(url) }, bytes = { error("нет") }, decode = Grib2Test.decoder(columns = 2))
        assertThrows(IOException::class.java) { loader.resolve(hour, now, listOf(IconD2Files.CLOUDS)) }
    }

    @Test
    fun unreadFolderAndNoFileElsewhereIsAnErrorNotMissingData() {
        // Свежая папка не прочитана, в прочих часа нет: неизвестно, есть ли час, кадр повторят позже.
        val loader = FieldLoader(
            listings = FolderListings { url -> if (Grib2Test.tag(url) == "CLCT_MOD 18") missing(url) else "" },
            bytes = { error("нет") },
            decode = Grib2Test.decoder(columns = 2),
        )
        assertThrows(IOException::class.java) { loader.resolve(hour, now, listOf(IconD2Files.CLOUDS)) }
    }

    @Test
    fun allFoldersReadAndNoFileMeansNoData() {
        val loader = FieldLoader(listings = FolderListings { "" }, bytes = { error("нет") }, decode = Grib2Test.decoder(columns = 2))
        assertNull(loader.resolve(hour, now, listOf(IconD2Files.CLOUDS)))
    }

    @Test
    fun modelRainAlsoFallsBackToPreviousRun() {
        val rainNow = Instant.parse("2026-11-12T16:30:00Z")
        val older = Instant.parse("2026-11-12T12:00:00Z")
        // Кадр 22:30 считается из накоплений 22:15 и 22:30: у прогона 12 UTC это файлы PT010H15M и PT010H30M.
        val loader = ModelRainLoader(
            listings = FolderListings { url ->
                when {
                    Grib2Test.tag(url) == "TOT_PREC 15" -> missing(url)
                    Grib2Test.tag(url) == "TOT_PREC 12" -> listOf("22:15", "22:30").joinToString("") {
                        "<a href=\"${IconD2Rain.fileName(older, Instant.parse("2026-11-12T$it:00Z"))}\">"
                    }
                    else -> ""
                }
            },
            bytes = { error("не должно скачиваться") },
            decode = Grib2Test.decoder(columns = 2),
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
            if (Grib2Test.tag(url) == "CLCT_MOD 18") {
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
