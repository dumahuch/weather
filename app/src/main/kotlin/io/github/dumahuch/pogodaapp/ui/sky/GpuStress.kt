package io.github.dumahuch.pogodaapp.ui.sky

import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.dumahuch.pogodaapp.sky.SkyOverride
import io.github.dumahuch.pogodaapp.ui.components.AppTab
import io.github.dumahuch.pogodaapp.weather.Condition
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random
import kotlinx.coroutines.delay

/** Только ветка probe-271, в main не идёт: ускоренная проверка сбоя видеочасти. Вид запускается с ПК: `am start --es stress all`. */
internal object GpuStress {
    /**
     * real: как настоящее пользование (вкладки, страницы, прокрутка, панель проверки, смена погоды), только очень часто. Остальные
     * виды это real без одной части: nofade (полоса у края прокрутки), noweather (погода на стекле), noblur (размытие), noshots
     * (снимок неба один, дальше не обновляется), nostill (готовые картинки неба). idle: ничего не нажимается.
     */
    var mode by mutableStateOf<String?>(null)
    val shots = AtomicInteger()
    val builds = AtomicInteger()
    val pages = AtomicInteger()
    val drags = AtomicInteger()
    @Volatile var last = ""
    var panel: (Boolean) -> Unit = {}

    val on get() = mode != null
    val fade get() = mode != "nofade"
    val snapshots get() = mode != "noshots"
    val blur get() = mode != "noblur"

    /** Вид look: стоящий экран «Подробно» в четырёх погодах, для снимков «было и стало». */
    private val LOOKS = listOf(
        SkyOverride(solarHour = 12.0, condition = Condition.Clear),
        SkyOverride(solarHour = 12.0, condition = Condition.Cloudy),
        SkyOverride(solarHour = 0.0, condition = Condition.Clear),
        SkyOverride(solarHour = 12.0, condition = Condition.Fog),
    )
    private const val LOOK_SETTLE_MILLIS = 9_000L
    private const val LOOK_MILLIS = 9_000L

    private val fogDay = SkyOverride(solarHour = 12.0, condition = Condition.Fog)
    private val cycle = listOf(
        fogDay,
        SkyOverride(solarHour = 12.0, condition = Condition.Snow),
        SkyOverride(solarHour = 0.0, condition = Condition.Fog),
        SkyOverride(solarHour = 0.0, condition = Condition.Rain, drizzle = true),
        fogDay,
        SkyOverride(solarHour = 12.0, condition = Condition.Rain),
    )

    /** Погода меняется раз в 3–5 с, не в такт страницам. */
    suspend fun weather(set: (SkyOverride) -> Unit) {
        val name = mode ?: return
        if (name == "look") {
            for (index in LOOKS.indices) {
                set(LOOKS[index])
                delay(LOOK_SETTLE_MILLIS)
                Log.i("GpuStress", "look=$index shots=1 builds=1 pages=1 drags=1")
                delay(LOOK_MILLIS)
            }
            Log.i("GpuStress", "look=end")
            return
        }
        SkyProbe.glassWeather = name != "noweather"
        SkyProbe.still = name != "nostill"
        var step = 0
        while (true) {
            set(cycle[step % cycle.size])
            repeat(Random.nextInt(3, 6)) {
                Log.i(
                    "GpuStress",
                    "mode=$name weather=${step % cycle.size} at=$last shots=${shots.get()} builds=${builds.get()} pages=${pages.get()} drags=${drags.get()}",
                )
                delay(BEAT_MILLIS)
            }
            step++
        }
    }

    /** Одно и то же по кругу: вкладка, прокрутка, страница, прокрутка, закрыть. */
    suspend fun use(view: View, tab: (AppTab) -> Unit, open: (Int) -> Unit, close: () -> Unit) {
        if (!on || mode == "idle") return
        if (mode == "look") {
            tab(AppTab.Details)
            return
        }
        delay(START_MILLIS)
        var round = 0
        while (true) {
            for (page in PAGES) {
                val home = when { page < METRICS -> AppTab.Home; page < LAST -> AppTab.Details; else -> AppTab.Forecast }
                step("tab-$home") { tab(home) }
                delay(PAGE_FAST_MILLIS)
                step("open-$page") { open(page) }
                pages.incrementAndGet()
                delay(if (round % 2 == 0) PAGE_FAST_MILLIS else PAGE_SLOW_MILLIS)
                repeat(if (page == POLLEN) 1 else 2) { drag(view, up = true) }
                step("close-$page") { close() }
                delay(PAGE_FAST_MILLIS)
            }
            step("tab-Home") { tab(AppTab.Home) }
            delay(TAB_MILLIS)
            step("panel-open") { panel(true) }
            delay(PAGE_SLOW_MILLIS)
            repeat(2) { drag(view, up = true, x = 0.5f) }
            repeat(2) { drag(view, up = false, x = 0.5f) }
            step("panel-close") { panel(false) }
            delay(PAGE_SLOW_MILLIS)
            round++
        }
    }

    private fun step(name: String, act: () -> Unit) {
        last = name
        act()
    }

    /** Палец по левому полю страницы (графики в карточках берут своё движение), как это делал стенд. */
    private suspend fun drag(view: View, up: Boolean, x: Float = 0.045f) {
        val from = if (up) 0.76f else 0.31f
        val to = if (up) 0.31f else 0.76f
        val down = SystemClock.uptimeMillis()
        fun send(action: Int, y: Float) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, view.width * x, view.height * y, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            view.dispatchTouchEvent(event)
            event.recycle()
        }
        send(MotionEvent.ACTION_DOWN, from)
        for (i in 1..DRAG_STEPS) {
            delay(DRAG_STEP_MILLIS)
            send(MotionEvent.ACTION_MOVE, from + (to - from) * i / DRAG_STEPS)
        }
        send(MotionEvent.ACTION_UP, to)
        drags.incrementAndGet()
        delay(DRAG_REST_MILLIS)
    }

    /** Номера страниц: 0–2 показатели «Главной», 3–7 плитки «Подробно» (7 пыльца), 8 день. Пыльца через раз: на ней сбой случался. */
    private const val POLLEN = 7
    private const val LAST = 8
    private const val METRICS = 3
    private val PAGES = listOf(POLLEN, 5, POLLEN, 3, POLLEN, 4, POLLEN, 6, POLLEN, 1)
    private const val START_MILLIS = 4_000L
    private const val BEAT_MILLIS = 1_000L
    private const val TAB_MILLIS = 700L
    private const val PAGE_FAST_MILLIS = 350L
    private const val PAGE_SLOW_MILLIS = 900L
    private const val DRAG_STEPS = 20
    private const val DRAG_STEP_MILLIS = 12L
    private const val DRAG_REST_MILLIS = 250L
}
