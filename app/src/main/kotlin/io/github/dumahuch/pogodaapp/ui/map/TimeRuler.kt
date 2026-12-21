package io.github.dumahuch.pogodaapp.ui.map

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalDensity
import io.github.dumahuch.pogodaapp.map.MapTimeline
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.pogodaText
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/** Ширина одного часа на шкале: вся шкала (около четырёх с половиной часов) занимает почти всю ширину панели. */
private val HourWidth = 64.dp

/**
 * Шкала-линейка от полутора часов назад до трёх часов вперёд ([MapTimeline.range]): большие деления каждый час с
 * подписью, малые через 15 минут ([MapTimeline.ticks]), метка выбранного времени посередине.
 * Шкалу листают пальцем (время меняется вместе с ней) или нажимают на деление. Прошедшее белым, прогноз голубым. [onTime] вызывается на каждый сдвиг, [onSettled] когда палец отпущен или нажатие закончено
 * (по нему заказывается кадр, не на каждое промежуточное время).
 */
@Composable
fun TimeRuler(
    time: Instant,
    now: Instant,
    zone: ZoneId,
    description: String,
    onTime: (Instant) -> Unit,
    onSettled: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPogodaPalette.current
    val measurer = rememberTextMeasurer()
    val labelStyle = pogodaText(11f, 500, tabular = true)
    val ticks = remember(now, zone) { MapTimeline.ticks(now, zone) }
    val anchor = remember(now) { MapTimeline.anchor(now) }
    val range = remember(now) { MapTimeline.range(now) }
    // Пока палец ведёт шкалу, она идёт за пальцем плавно; выбранное время (с шагом) приходит снаружи.
    var dragTime by remember { mutableStateOf<Instant?>(null) }
    val selected by rememberUpdatedState(time)
    val report by rememberUpdatedState(onTime)
    val settled by rememberUpdatedState(onSettled)

    // Для экранного диктора шкала это ползунок: время читается («16:40»), листается по четверти часа жестами диктора.
    val totalMinutes = Duration.between(range.first, range.second).toMinutes().toFloat()
    val clock = time.atZone(zone).toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm"))

    Canvas(
        modifier
            .semantics {
                contentDescription = description
                stateDescription = clock
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = Duration.between(range.first, time).toMinutes().toFloat().coerceIn(0f, totalMinutes),
                    range = 0f..totalMinutes,
                    steps = (totalMinutes / SPOKEN_STEP_MIN).toInt() - 1,
                )
                setProgress { target ->
                    val minutes = (target / SPOKEN_STEP_MIN).roundToInt() * SPOKEN_STEP_MIN
                    val moved = range.first.plus(Duration.ofMinutes(minutes.toLong()))
                        .let { if (it.isBefore(range.first)) range.first else if (it.isAfter(range.second)) range.second else it }
                    report(moved)
                    settled()
                    true
                }
            }
            .pointerInput(range) {
                val hourPx = HourWidth.toPx()
                detectHorizontalDragGestures(
                    onDragStart = { dragTime = selected },
                    onDragEnd = { dragTime = null; settled() },
                    onDragCancel = { dragTime = null; settled() },
                ) { change, dx ->
                    change.consume()
                    val moved = (dragTime ?: selected).minus(Duration.ofMillis((dx / hourPx * HOUR_MS).toLong()))
                        .let { if (it.isBefore(range.first)) range.first else if (it.isAfter(range.second)) range.second else it }
                    dragTime = moved
                    report(moved)
                }
            }
            .pointerInput(now) {
                val hourPx = HourWidth.toPx()
                detectTapGestures { offset ->
                    val shift = (offset.x - size.width / 2f) / hourPx * HOUR_MS
                    report(selected.plus(Duration.ofMillis(shift.toLong())))
                    settled()
                }
            },
    ) {
        val hourPx = HourWidth.toPx()
        val center = size.width / 2f
        val shown = dragTime ?: time
        val baseline = RulerBaseline.toPx()
        clipRect {
            for (tick in ticks) {
                val x = center + Duration.between(shown, tick.time).toMillis() / HOUR_MS.toFloat() * hourPx
                if (x < -hourPx || x > size.width + hourPx) continue
                val color = if (tick.time.isAfter(anchor)) palette.accent else palette.ink
                val height = if (tick.major) 14.dp.toPx() else 7.dp.toPx()
                drawLine(
                    color = color.copy(alpha = if (tick.major) 0.9f else 0.55f),
                    start = Offset(x, baseline - height),
                    end = Offset(x, baseline),
                    strokeWidth = 1.dp.toPx(),
                )
                if (tick.major) {
                    val layout = measurer.measure(tick.time.atZone(zone).hour.toString(), labelStyle.copy(color = color.copy(alpha = 0.8f)))
                    drawText(layout, topLeft = Offset(x - layout.size.width / 2f, baseline + 3.dp.toPx()))
                }
            }
        }
        drawLine(
            color = palette.ink,
            start = Offset(center, baseline - 20.dp.toPx()),
            end = Offset(center, baseline + 2.dp.toPx()),
            strokeWidth = 2.dp.toPx(),
        )
    }
}

private const val HOUR_MS = 3_600_000L

/** Шаг, которым диктор двигает ползунок шкалы, минут. */
private const val SPOKEN_STEP_MIN = 15

/** Где проходит низ делений от верха шкалы. */
private val RulerBaseline = 23.dp

/** Высота шкалы: обычная 44 dp, а при крупном шрифте столько, чтобы подписи часов под делениями не резались. */
@Composable
internal fun timeRulerHeight(): Dp = maxOf(44.dp, RulerBaseline + 3.dp + with(LocalDensity.current) { (11f * 1.25f).sp.toDp() })
