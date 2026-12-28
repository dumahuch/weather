package io.github.dumahuch.pogodaapp.widget

import android.app.Application
import android.graphics.Bitmap
import android.graphics.RectF
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.dumahuch.pogodaapp.forecast.DayPart
import io.github.dumahuch.pogodaapp.forecast.PrecipitationCaption
import io.github.dumahuch.pogodaapp.forecast.TemperatureRange
import io.github.dumahuch.pogodaapp.settings.WeatherIconStyle
import io.github.dumahuch.pogodaapp.weather.Condition
import io.github.dumahuch.pogodaapp.weather.DayForecast
import java.io.File
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Вёрстка виджета (шаг 278): каждый размер, «Сведения», фон и язык, обычные и неудобные числа. Ничего нарисованного не
 * выходит за край и не наезжает друг на друга (так были градусы на значках в колонке дней). Снимки в app/build/widget.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class WidgetRenderTest {

    /** Размеры в dp: клетки Pixel, крупнее, уже и ниже, почти квадратное окно внешнего экрана. */
    private val sizes = mapOf(
        WidgetLayout.Tiny to listOf(62 to 94, 57 to 86, 80 to 110),
        WidgetLayout.Narrow to listOf(140 to 94, 130 to 86, 180 to 110),
        WidgetLayout.Tall to listOf(62 to 196, 57 to 180, 90 to 230),
        WidgetLayout.Strip to listOf(296 to 94, 270 to 90, 367 to 117),
        WidgetLayout.Square to listOf(140 to 196, 130 to 180, 180 to 240),
        WidgetLayout.Wide to listOf(296 to 196, 270 to 184, 367 to 243, 367 to 298),
        WidgetLayout.Large to listOf(296 to 401, 270 to 376, 367 to 497, 352 to 339),
    )

    private fun days(min: Double) = List(WidgetModels.DAYS) { i ->
        val date = LocalDate.of(2026, 12, 24).plusDays(i.toLong())
        val condition = listOf(Condition.Rain, Condition.Snow, Condition.Cloudy, Condition.Storm, Condition.Partly)[i]
        DayForecast(date, condition, min + i + 3, min + i, 1.0, 80, 20.0, 30.0, 1.0, null, null)
    }

    private fun model(
        place: String,
        temperature: Double,
        condition: Condition,
        caption: PrecipitationCaption,
        ageHours: Long = 0,
        alert: Int? = null,
    ): WidgetModel {
        val now = Instant.parse("2026-12-23T09:00:00Z")
        val days = days(temperature - 2)
        return WidgetModel(
            placeName = place, zone = ZoneId.of("Europe/Berlin"), temperature = temperature, feelsLike = temperature - 2,
            condition = condition, drizzle = condition == Condition.Rain, isDay = true, windy = false,
            high = temperature + 2, low = temperature - 3, caption = caption, days = days, ranges = TemperatureRange.layout(days),
            windKmh = 39.0, humidity = 98, precipitationMm = 11.7, latitude = 52.4, longitude = 9.7, now = now,
            hourPrecipitationMm = 0.2, cloudCoverPercent = 90.0, dataAge = Duration.ofHours(ageHours),
            precipitationChance = 100, sunEvent = SunEvent(false, now.plusSeconds(6 * 3600)), alertLevel = alert,
        )
    }

    private val models = mapOf(
        "usual" to model("Ганновер", 6.0, Condition.Rain, PrecipitationCaption.Today(listOf(DayPart.Morning, DayPart.Evening))),
        "cold" to model("Франкфурт-на-Майне", -12.0, Condition.Partly, PrecipitationCaption.TomorrowMorning, alert = 2),
        "old" to model("Mönchengladbach", 24.0, Condition.Cloudy, PrecipitationCaption.None, ageHours = 18),
    )

    private val languages = listOf("ru", "de", "en")

    @Test
    fun nothingOverlapsOrLeavesTheWidget() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val out = File("build/widget").apply { mkdirs() }
        val problems = LinkedHashSet<String>()
        for (language in languages) {
            RuntimeEnvironment.setQualifiers("$language-xhdpi")
            for ((layout, list) in sizes) {
                for ((w, h) in list) {
                    for (detail in WidgetDetail.entries) {
                        for ((name, model) in models) {
                            for (background in listOf(WidgetBackground.Sky, WidgetBackground.Glass)) {
                                val trace = mutableListOf<DrawnBox>()
                                val style = WidgetStyle(background = background, detail = detail)
                                val bitmap = WidgetRenderer(context, trace)
                                    .render(model, layout, w * 2, h * 2, 2f, style, WeatherIconStyle.Glass)
                                val label = "${layout}_${w}x${h}_${detail}_${name}_${background}_$language"
                                problems += check(trace, w.toFloat(), h.toFloat()).map { "$label: $it" }
                                if (name != "old" || language == "ru") {
                                    File(out, "$label.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                                }
                                bitmap.recycle()
                            }
                        }
                    }
                }
            }
        }
        File(out, "problems.txt").writeText(problems.joinToString("\n"))
        assertTrue("Наезды и выход за край (${problems.size}):\n" + problems.take(SHOWN).joinToString("\n"), problems.isEmpty())
    }

    private fun check(boxes: List<DrawnBox>, w: Float, h: Float): List<String> {
        val found = mutableListOf<String>()
        for (item in boxes) {
            val box = item.box
            if (box.left < -SLACK || box.top < -SLACK || box.right > w + SLACK || box.bottom > h + SLACK) {
                found += "за краем «${item.what}» ${box.toShortString()}"
            }
        }
        for (i in boxes.indices) {
            for (j in i + 1 until boxes.size) {
                val common = RectF(boxes[i].box)
                if (common.intersect(boxes[j].box) && common.width() > SLACK && common.height() > SLACK) {
                    found += "наезд «${boxes[i].what}» и «${boxes[j].what}»"
                }
            }
        }
        return found
    }

    private companion object {
        const val SLACK = 0.6f
        const val SHOWN = 80
    }
}
