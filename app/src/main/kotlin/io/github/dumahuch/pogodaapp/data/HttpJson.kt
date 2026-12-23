package io.github.dumahuch.pogodaapp.data

import io.github.dumahuch.pogodaapp.weather.ForecastException
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI

/** Скачивание ответа одним запросом: общее для прогноза и качества воздуха (Open-Meteo), пыльцы и карты (DWD). */
internal object HttpJson {

    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 15_000

    /** Предел размера ответа: настоящие ответы (прогноз на 15 суток с подробностями) занимают сотни килобайт. */
    internal const val MAX_BODY_BYTES = 4 * 1024 * 1024

    /** Предел времени на весь ответ целиком: таймаут чтения не спасает от сервера, который отдаёт по байту. */
    private const val TOTAL_TIMEOUT_MS = 30_000L

    private const val CHUNK_BYTES = 8 * 1024

    fun get(url: String, userAgent: String, source: String = "Open-Meteo"): String {
        val (status, body) = fetch(url, userAgent, source, "application/json", MAX_BODY_BYTES)
        val text = String(body, Charsets.UTF_8)
        if (status !in 200..299) {
            throw ForecastException("$source answered with code $status: ${reasonOf(text)}")
        }
        return text
    }

    /**
     * Ответ целиком байтами (картинки и файлы карты), не больше [maxBytes]. Код ответа не 2xx даёт [ForecastException]
     * (текст ответа сервера в сообщение не идёт: это могут быть мегабайты HTML). С [allowClientErrors] ответ с кодом 4xx
     * отдаётся как есть: сервер карт присылает так описание ошибки (WMS), его разбирает вызывающий. [totalTimeoutMs]
     * предел на весь ответ: большим файлам карты (осадки ICON-D2 около 2,4 МБ) на слабой сети 30 секунд мало.
     */
    fun bytes(
        url: String,
        userAgent: String,
        source: String,
        accept: String,
        maxBytes: Int = MAX_BODY_BYTES,
        allowClientErrors: Boolean = false,
        totalTimeoutMs: Long = TOTAL_TIMEOUT_MS,
    ): ByteArray {
        val (status, body) = fetch(url, userAgent, source, accept, maxBytes, totalTimeoutMs)
        val ok = status in 200..299 || (allowClientErrors && status in 400..499)
        if (!ok) throw ForecastException("$source answered with code $status")
        return body
    }

    private fun fetch(
        url: String,
        userAgent: String,
        source: String,
        accept: String,
        maxBytes: Int,
        totalTimeoutMs: Long = TOTAL_TIMEOUT_MS,
    ): Pair<Int, ByteArray> {
        return request(url, userAgent, source, accept) { connection, status ->
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            if (connection.contentLengthLong > maxBytes) throw ForecastException("$source: response too large")
            val deadline = System.nanoTime() + totalTimeoutMs * NANOS_PER_MILLI
            status to (stream?.use { readBounded(it, maxBytes, deadline) } ?: ByteArray(0))
        }
    }

    /**
     * Ответ потоком, без чтения целиком в память: [consume] может остановиться раньше конца (архив радара, из которого
     * нужен один файл), тогда соединение закрывается. Пределы те же: [maxBytes] и [totalTimeoutMs] на весь ответ.
     */
    fun stream(url: String, userAgent: String, source: String, maxBytes: Long, totalTimeoutMs: Long, consume: (InputStream) -> Unit) {
        request(url, userAgent, source, "application/octet-stream") { connection, status ->
            if (status !in 200..299) throw ForecastException("$source answered with code $status")
            consume(BoundedStream(connection.inputStream, maxBytes, System.nanoTime() + totalTimeoutMs * NANOS_PER_MILLI))
        }
    }

    private fun <T> request(url: String, userAgent: String, source: String, accept: String, block: (HttpURLConnection, Int) -> T): T {
        val address = URI(url)
        if (!isSecure(address.scheme, address.host)) {
            throw ForecastException("$source: address without a secure connection rejected")
        }
        val connection = address.toURL().openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.setRequestProperty("Accept", accept)
            connection.setRequestProperty("User-Agent", userAgent)
            val status = connection.responseCode
            // Перенаправление могло увести запрос на другой адрес: и он должен быть защищённым (как в загрузке обновления).
            val finalUrl = connection.url
            if (!isSecure(finalUrl.protocol, finalUrl.host)) {
                throw ForecastException("$source: redirect to an address without a secure connection rejected")
            }
            return block(connection, status)
        } catch (e: IOException) {
            throw ForecastException("No connection to $source: ${e.message}", e)
        } finally {
            connection.disconnect()
        }
    }

    /**
     * Читает поток целиком, но не больше [maxBytes] и не позже [deadlineNanos] (по `System.nanoTime()`).
     * Превышение даёт [ForecastException]: приложение не должно ни упасть от памяти, ни зависнуть на чужом сервере.
     */
    internal fun readBounded(stream: InputStream, maxBytes: Int, deadlineNanos: Long): ByteArray {
        val out = ByteArrayOutputStream()
        val chunk = ByteArray(CHUNK_BYTES)
        while (true) {
            if (System.nanoTime() - deadlineNanos > 0) throw ForecastException("Response is taking too long")
            val count = stream.read(chunk)
            if (count < 0) return out.toByteArray()
            if (out.size() + count > maxBytes) throw ForecastException("Response too large")
            out.write(chunk, 0, count)
        }
    }

    /** Поток с пределом на число байт и на время: дальше [ForecastException], как в [readBounded]. */
    private class BoundedStream(stream: InputStream, private var left: Long, private val deadlineNanos: Long) : FilterInputStream(stream) {
        override fun read(): Int = super.read().also { if (it >= 0) count(1) }

        override fun read(target: ByteArray, offset: Int, length: Int): Int =
            super.read(target, offset, length).also { if (it > 0) count(it) }

        private fun count(bytes: Int) {
            left -= bytes
            if (left < 0) throw ForecastException("Response too large")
            if (System.nanoTime() - deadlineNanos > 0) throw ForecastException("Response is taking too long")
        }
    }

    /** Только https. Исключение одно: адрес самого устройства (127.0.0.1), на нём в тестах работает пробный сервер. */
    internal fun isSecure(scheme: String?, host: String?): Boolean =
        scheme == "https" || (scheme == "http" && host == LOOPBACK)

    private const val NANOS_PER_MILLI = 1_000_000L
    private const val LOOPBACK = "127.0.0.1"

    private fun reasonOf(body: String): String = try {
        JSONObject(body).optString("reason", body.take(120))
    } catch (e: JSONException) {
        body.take(120)
    }
}
