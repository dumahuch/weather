package io.github.dumahuch.pogodaapp.ui.sky

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.dumahuch.pogodaapp.sky.SkyOverride
import io.github.dumahuch.pogodaapp.weather.Condition
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.delay

/** Только ветка probe-271, в main не идёт: ускоренная проверка сбоя видеочасти. Вид запускается с ПК: `am start --es stress all`. */
internal object GpuStress {
    /**
     * all: частые снимки неба и смена погоды; shots: частые снимки, стекло мокрое; soft: то же, но снимок переложен в обычную
     * память; hidden: частые снимки, погоды на стекле нет; rebuild: снимки обычные, погода меняется; plain: погода меняется, но
     * на стекле её нет.
     */
    var mode by mutableStateOf<String?>(null)
    val shots = AtomicInteger()
    val builds = AtomicInteger()

    val fastShots get() = mode in setOf("all", "shots", "soft", "hidden")
    val software get() = mode == "soft"
    private val switching get() = mode == "all" || mode == "rebuild" || mode == "plain"

    private val rain = SkyOverride(solarHour = 12.0, condition = Condition.Rain)
    private val cycle = listOf(
        rain,
        rain.copy(drizzle = true),
        SkyOverride(solarHour = 12.0, condition = Condition.Fog),
        SkyOverride(solarHour = 12.0, condition = Condition.Snow),
        SkyOverride(solarHour = 0.0, condition = Condition.Rain, drizzle = true),
    )

    suspend fun run(set: (SkyOverride) -> Unit) {
        val name = mode ?: return
        SkyProbe.glassWeather = name != "hidden" && name != "plain"
        var step = 0
        while (true) {
            set(if (switching) cycle[step % cycle.size] else rain)
            Log.i("GpuStress", "mode=$name step=$step shots=${shots.get()} builds=${builds.get()}")
            step++
            delay(STEP_MILLIS)
        }
    }

    const val SHOT_MILLIS = 100L
    private const val STEP_MILLIS = 3_000L
}
