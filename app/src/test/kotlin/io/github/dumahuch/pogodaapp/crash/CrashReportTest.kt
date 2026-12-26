package io.github.dumahuch.pogodaapp.crash

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class CrashReportTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private val at = Instant.parse("2026-12-26T12:42:35Z")
    private val device = ReportDevice("0.9.3 (9003)", "17 (CP1A)", "Google Pixel 6 Pro", "ru-RU")

    private fun crash(seconds: Long = 0, kind: CrashKind = CrashKind.Java, details: String = "", onScreen: Boolean? = true) =
        Crash(at.plusSeconds(seconds), kind, onScreen, details)

    @Test
    fun saysWhatPhoneAndWhen() {
        val text = CrashReport.text(device, listOf(crash(details = "java.lang.IllegalStateException: x"), crash(-3600, CrashKind.Freeze)), zone)
        assertEquals(
            """
            PogodaApp 0.9.3 (9003)
            Android 17 (CP1A)
            Google Pixel 6 Pro
            ru-RU

            2026-12-26 13:42 +01:00 crash, on screen

            java.lang.IllegalStateException: x

            Earlier:
            2026-12-26 12:42 +01:00 not responding, on screen
            """.trimIndent(),
            text,
        )
    }

    @Test
    fun placeDoesNotReachTheReport() {
        val details = "java.io.IOException: https://api.open-meteo.com/v1/forecast?latitude=52.374&longitude=9.739&current=x failed\n" +
            "at 52.3745, 9.7386 or -33.868\n" +
            "libmaplibre.so 0x1f40, version 0.9.3, took 12.5 ms\n" +
            "/data/app/~~ab==/io.github.dumahuch.pogodaapp-cd==/base.apk"
        val text = CrashReport.text(device, listOf(crash(details = details)), zone)
        for (secret in listOf("52.37", "9.73", "33.868", "latitude", "~~ab")) assertFalse(secret, text.contains(secret))
        for (needed in listOf("api.open-meteo.com", "0x1f40", "version 0.9.3", "12.5 ms", "base.apk")) assertTrue(needed, text.contains(needed))
    }

    @Test
    fun endlessStackStillFitsALetter() {
        val text = CrashReport.text(device, List(30) { crash(-it.toLong(), details = "at a.b.C.d(C.kt:1)\n".repeat(5000)) }, zone)
        assertTrue(text.length <= CrashReport.MAX_CHARS)
        assertTrue(text.contains("Earlier:"))
    }

    @Test
    fun freezeKeepsOnlyTheMainThread() {
        val trace = """
            DALVIK THREADS (40):
            "Signal Catcher" daemon prio=10 tid=6 Runnable
              at x.y.Z(Native method)

            "main" prio=5 tid=1 Blocked
              | group="main" sCount=1 ucsCount=0
              at io.github.dumahuch.pogodaapp.A.b(A.kt:5)
              - waiting to lock <0x01> held by thread 9

            "pool-1" prio=5 tid=9 Native
              at secret.Thing
        """.trimIndent()
        assertEquals(
            "\"main\" prio=5 tid=1 Blocked\n  at io.github.dumahuch.pogodaapp.A.b(A.kt:5)\n  - waiting to lock <0x01> held by thread 9",
            CrashReport.mainThreadOf(trace),
        )
        assertEquals("", CrashReport.mainThreadOf("ничего похожего"))
    }

    @Test
    fun ownStackJoinsTheSystemRecordOfTheSameCrash() {
        val written = crash(0, details = "стек", onScreen = null)
        val joined = CrashKeeper.join(listOf(crash(2, details = "crash"), crash(-500, CrashKind.Native, "gpu")), written)
        assertEquals(listOf("стек", "gpu"), joined.map { it.details })
        assertEquals(true, joined.first().onScreen)
    }

    @Test
    fun ownStackStaysWhenTheSystemDidNotRecordTheCrash() {
        val joined = CrashKeeper.join(listOf(crash(-500, details = "давно")), crash(0, details = "стек"))
        assertEquals(listOf("стек", "давно"), joined.map { it.details })
        assertEquals(emptyList<Crash>(), CrashKeeper.join(emptyList(), null))
    }

    @Test
    fun brokenStackFileIsIgnored() {
        assertNull(CrashKeeper.parseStack(""))
        assertNull(CrashKeeper.parseStack("не число\nстек"))
        val read = checkNotNull(CrashKeeper.parseStack("${at.toEpochMilli()}\nthread main\nстек"))
        assertEquals(at, read.at)
        assertEquals("thread main\nстек", read.details)
        // Система о падении не рассказала: на виду ли было приложение, неизвестно, и отчёт об этом не говорит.
        assertTrue(CrashReport.text(device, listOf(read), zone).contains("+01:00 crash\n"))
    }
}
