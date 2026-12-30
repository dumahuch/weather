package io.github.dumahuch.pogodaapp.tour

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.settings.SettingsStorage

/** Новость: заголовок, пара слов и картинка; без [picture] рисуется виджет с погодой этого телефона. */
data class NewsItem(@param:StringRes val title: Int, @param:StringRes val text: Int, @param:DrawableRes val picture: Int?)

/** Что показать о версии с кодом [code] (как в `app/build.gradle.kts`: 0.9.4 это 9004). Мелочи сюда не пишутся. */
class NewsRelease(val version: String, val code: Long, val items: List<NewsItem>)

/** Окно «Что нового»: заголовок по самой новой версии и новости всех пропущенных, новые сверху. */
data class News(val version: String, val items: List<NewsItem>)

object NewsBook {
    /** Больше не читают: лишнее отрезается с конца, со старых версий. */
    const val MAX_ITEMS = 4

    /** Новая версия, в которой есть что показать, добавляется сверху. */
    val releases = listOf(
        NewsRelease(
            "0.9.4",
            9_004,
            listOf(
                NewsItem(R.string.news_rain_title, R.string.news_rain_text, R.drawable.news_rain),
                NewsItem(R.string.news_pages_title, R.string.news_pages_text, R.drawable.news_pages),
                NewsItem(R.string.news_widgets_title, R.string.news_widgets_text, picture = null),
            ),
        ),
    )

    /** Новости версий новее [after] и не новее [upTo]; пусто, если рассказывать нечего. */
    fun between(after: Long, upTo: Long, book: List<NewsRelease> = releases): News? {
        val fresh = book.filter { it.code > after && it.code <= upTo }
        val newest = fresh.firstOrNull() ?: return null
        return News(newest.version, fresh.flatMap { it.items }.take(MAX_ITEMS))
    }

    /** Для строки в настройках: последнее, о чём есть рассказ, когда бы его ни показали. */
    fun latest(book: List<NewsRelease> = releases): News = checkNotNull(between(0, Long.MAX_VALUE, book))
}

/** Чем встретить человека при запуске. */
sealed interface Greeting {
    /** Первый запуск: предложить знакомство. */
    data object Tour : Greeting

    /** Запуск после обновления. */
    data class Updated(val news: News) : Greeting
}

/**
 * Решает, чем встретить, и помнит, что уже встречали: одна версия приветствует один раз. [updated]: приложение уже
 * обновлялось поверх прежней версии. Версии до 0.9.4 ничего не запоминали, и только по этому видно, что человек не новый.
 */
class Greeter(
    private val storage: SettingsStorage,
    private val version: Long,
    private val updated: Boolean,
    private val book: List<NewsRelease> = NewsBook.releases,
) {
    fun next(): Greeting? {
        val seen = storage.read(KEY)?.toLongOrNull()
        val news = NewsBook.between(seen ?: 0, version, book)
        return when {
            seen == null && !updated -> Greeting.Tour
            news != null -> Greeting.Updated(news)
            // Обновился, а рассказывать нечего и ни разу не встречали: знакомства он тоже не видел.
            seen == null -> Greeting.Tour
            else -> null
        }
    }

    fun greeted() = storage.write(KEY, version.toString())

    internal companion object {
        const val KEY = "greeted_version"
    }
}
