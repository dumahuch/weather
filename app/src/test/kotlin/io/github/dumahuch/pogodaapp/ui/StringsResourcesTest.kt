package io.github.dumahuch.pogodaapp.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Проверка строк интерфейса во всех трёх языках: единое правило регистра (каждая отдельная строка начинается с заглавной,
 * решение Димы 30.10.2026), одинаковый набор строк и одинаковые подстановки в русском, немецком и английском.
 */
class StringsResourcesTest {

    private class Entry(val name: String, val values: List<String>, val isPlural: Boolean)

    private fun resFile(dir: String): File {
        val local = File("src/main/res/$dir/strings.xml")
        return if (local.isFile) local else File("app/src/main/res/$dir/strings.xml")
    }

    private fun load(dir: String): Map<String, Entry> {
        val file = resFile(dir)
        assertTrue("нет файла ${file.path}", file.isFile)
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
        val result = LinkedHashMap<String, Entry>()
        val children = root.childNodes
        for (index in 0 until children.length) {
            val element = children.item(index) as? Element ?: continue
            if (element.getAttribute("translatable") == "false") continue
            val name = element.getAttribute("name")
            result[name] = when (element.tagName) {
                "string" -> Entry(name, listOf(element.textContent), isPlural = false)
                "string-array" -> Entry(name, items(element), isPlural = false)
                "plurals" -> Entry(name, items(element), isPlural = true)
                else -> continue
            }
        }
        return result
    }

    private fun items(element: Element): List<String> {
        val nodes = element.getElementsByTagName("item")
        return (0 until nodes.length).map { nodes.item(it).textContent }
    }

    private val languages = mapOf("en" to "values", "ru" to "values-ru", "de" to "values-de")

    /**
     * Строки, которые по правилу идут строчными: единицы измерения (и подписи легенды карты «мм/ч» и «км/ч») и продолжения после запятой (возраст данных на плашке
     * «Нет сети, данные 3 часа назад», время восхода и захода луны, первое из которых код поднимает до заглавной;
     * части суток подставляются в «Осадки %1$s»), время на плашке предупреждения справа («до 06:00», как в макете) и слова
     * «сегодня» и «завтра» в середине периода предупреждения («Сегодня 15:00 – завтра 06:00»), а также сила осадков в подписи «Дождь с 20:00, слабый» и в заголовке часа «20:00, слабый дождь».
     */
    private val continuations = setOf(
        "mm_unit", "cm_unit", "kmh_unit", "pressure_unit", "km_unit", "map_legend_unit", "map_legend_unit_wind", "data_age_under_hour", "data_age_hours", "moonrise_at", "moonset_at",
        // Части суток в подписи под значком погоды: соединяются в «Вечером и ночью», первую букву поднимает код.
        "sky_day_parts",
        // Сравнение на странице «Завтра»: вторая половина фразы «Теплее на 4°, тоже дождь днём».
        "sky_words", "compare_also", "compare_dry", "compare_night",
        "precip_day_parts", "alert_starts_in", "alert_from", "alert_from_tomorrow", "alert_until", "alert_until_tomorrow",
        "alert_until_day", "alert_day_today_mid", "alert_day_tomorrow_mid", "rain_strength", "rain_named", "metric_up_to",
        // Страницы подробностей (0.8.72): подписи легенд, шкал и частей суток, слова в середине фразы.
        "metric_at", "metric_legend_wind", "metric_legend_gusts", "metric_gusts_short",
        "metric_daytime_hours", "metric_night_hours",
        "metric_parts_when", "metric_and", "metric_beaufort", "metric_calm", "metric_hurricane", "metric_marker_now",
        "metric_marker_gusts", "metric_vis_fog", "metric_vis_far", "rain_intensity", "rain_chance",
        // «Луна»: вторая строка под освещённостью в английском и немецком начинается со слова («day 15 of the cycle»).
        "moon_day_of_cycle",
        // Страницы давления, УФ, воздуха и пыльцы (0.8.80): легенды, единицы, подписи в середине строки.
        "pg_legend_past", "pg_legend_forecast", "pg_legend_ahead", "pg_pressure_short", "pg_ugm3", "pg_legend_who",
        "pg_in_alerts",
        // Ветер, осадки, влажность (0.8.83): единица «мм/ч», «сухо» в центре круга осадков.
        "pg_mm_h", "pg_rain_dry", "pg_rain_drizzle",
        // Единый вид: подпись порога на графике УФ, «нет» в ячейках списков, время дождя под главным словом.
        "pg_uv_from", "pg_uv_none", "pg_pollen_cell_none", "pg_rain_spell",
        // Фраза недели на «Прогнозе»: дни и слова «сегодня», «завтра» стоят в середине фразы («Дождь в понедельник»).
        "week_today", "week_tomorrow", "week_days_on",
        "week_days_from", "week_days_to", "week_from_today", "week_from_tomorrow", "week_most_days", "week_every_day", "week_warmest",
    )

    @Test
    fun everyStandaloneStringStartsWithACapitalLetterOrANonLetter() {
        val wrong = ArrayList<String>()
        for ((language, dir) in languages) {
            for (entry in load(dir).values) {
                if (entry.name in continuations) continue
                for (value in entry.values) {
                    val first = value.trim().firstOrNull() ?: continue
                    if (first.isLetter() && !first.isUpperCase()) wrong += "$language/${entry.name}: «$value»"
                }
            }
        }
        assertTrue("строки с маленькой буквы в начале: $wrong", wrong.isEmpty())
    }

    @Test
    fun allLanguagesHaveTheSameStrings() {
        val english = load("values")
        for ((language, dir) in languages) {
            val other = load(dir)
            assertEquals("набор строк $language", english.keys, other.keys)
            for ((name, entry) in english) {
                // у числительных в русском больше форм, чем в английском: число пунктов сверяется у остальных
                if (!entry.isPlural) assertEquals("число пунктов $language/$name", entry.values.size, other.getValue(name).values.size)
            }
        }
    }

    @Test
    fun allLanguagesUseTheSamePlaceholders() {
        val placeholder = Regex("""%(?:\d\$)?[sd]""")
        val english = load("values")
        for ((language, dir) in languages) {
            val other = load(dir)
            for ((name, entry) in english) {
                // у числительных в русском больше форм, чем в английском: подстановки сверяются у обычных строк и массивов
                if (entry.isPlural) continue
                val expected = entry.values.map { placeholder.findAll(it).map { m -> m.value }.sorted().toList() }
                val actual = other.getValue(name).values.map { placeholder.findAll(it).map { m -> m.value }.sorted().toList() }
                assertEquals("подстановки $language/$name", expected, actual)
            }
        }
    }

    /** В немецком везде «du» (решение Димы, product.md): вежливая форма («Sie», «Ihr…», «Ihnen») в строках запрещена. */
    @Test
    fun germanAddressesTheUserAsDu() {
        val formal = Regex("""\b(Sie|Ihr|Ihre|Ihren|Ihrem|Ihrer|Ihres|Ihnen)\b""")
        val wrong = load("values-de").values.flatMap { entry ->
            entry.values.filter { formal.containsMatchIn(it) }.map { "${entry.name}: «$it»" }
        }
        assertTrue("в немецком вежливая форма вместо «du»: $wrong", wrong.isEmpty())
    }

    /**
     * Немецкий обращается к читателю на «du» везде (решение Claude по поручению Димы 01.12.2026, дизайн-система,
     * раздел 9): ни «Sie», ни «Ihr…» нет, чтобы тексты не выглядели написанными двумя авторами (audit/08, Я1).
     */
    @Test
    fun germanAddressesTheReaderWithDu() {
        val formal = Regex("""\b(Sie|Ihr|Ihre|Ihren|Ihrem|Ihrer|Ihres|Ihnen)\b""")
        val offenders = load("values-de").values
            .filter { entry -> entry.values.any { formal.containsMatchIn(it) } }
            .map { it.name }
        assertEquals("в немецком «Sie» вместо «du»: $offenders", emptyList<String>(), offenders)
    }

    /** Число и единица не расходятся по разным строкам: «50 км/ | ч», «2 | Std.» (Дима 31.12.2026). */
    @Test
    fun numbersStayWithTheirUnits() {
        val loose = Regex("""(\d|%(\d\$)?[sd]) (km|mm|cm|hPa|Std\.|Min\.|h\b|min\b|км|мм|см|ч\b|мин\b|гПа|%%)|%(\d\$)?d %(\d\$)?s""")
        val wrong = ArrayList<String>()
        for ((language, dir) in languages) {
            for (entry in load(dir).values) {
                for (value in entry.values) {
                    if (loose.containsMatchIn(value)) wrong += "$language/${entry.name}: обычный пробел перед единицей"
                    // в файле знак записан как \u2060: после «км/» без него строка тоже переносится
                    if (Regex("""(km|mm|км|мм)/(h|ч)""").containsMatchIn(value)) wrong += "$language/${entry.name}: нет \\u2060 после «/»"
                }
            }
        }
        assertTrue("$wrong", wrong.isEmpty())
    }

    /** То же для чисел, которые соединяет с единицей сам код: только неразрывный пробел. */
    @Test
    fun codeJoinsNumbersAndUnitsWithANoBreakSpace() {
        val loose = Regex("""[}\w] (\$(kmh|mm|mmH|km|unit|short)\b|\$\{(context\.getString|stringResource)\(R\.string\.\w+_(unit|short|mm_h)\b)|\$(\w+|\{[^}]*\}) %""")
        val root = File("src/main/kotlin").takeIf { it.isDirectory } ?: File("app/src/main/kotlin")
        val wrong = root.walk().filter { it.extension == "kt" }.flatMap { file ->
            file.readLines().filter { loose.containsMatchIn(it) }.map { "${file.name}: ${it.trim()}" }
        }.toList()
        assertTrue("$wrong", wrong.isEmpty())
    }
}
