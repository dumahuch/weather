package io.github.dumahuch.pogodaapp.ui.sky

import android.content.Context
import android.graphics.ImageDecoder
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import io.github.dumahuch.pogodaapp.sky.CloudLayout
import io.github.dumahuch.pogodaapp.sky.DECK_MIN_ALPHA
import io.github.dumahuch.pogodaapp.sky.DiArt
import io.github.dumahuch.pogodaapp.sky.PlacedCloud
import io.github.dumahuch.pogodaapp.sky.Placement
import io.github.dumahuch.pogodaapp.sky.SkyLook
import io.github.dumahuch.pogodaapp.sky.SkyScene
import io.github.dumahuch.pogodaapp.sky.SkyState
import io.github.dumahuch.pogodaapp.sky.SkyWeather
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.io.IOException
import kotlin.math.roundToInt

/** Шесть слоёв одного времени суток фона «Ди», в порядке [DiArt.Layer]. */
internal class DiSceneBitmaps(val layers: List<ImageBitmap>)

/** Два листа облаков фона «Ди»: светлые и грозовые. */
internal class DiClouds(val light: ImageBitmap, val storm: ImageBitmap)

/**
 * Картины фона «Ди» в памяти видеокарты: не больше [SkyState.MAX_SCENES] времён суток по шесть слоёв (около 36 МБ на время суток)
 * и два листа облаков. Слои одного времени суток декодируются параллельно.
 */
@Stable
internal class DiBitmapStore(private val context: Context) {

    /**
     * Сколько заняла последняя загрузка картин: сколько времён суток декодировано, через сколько миллисекунд готово
     * первое (с него небо уже можно показывать) и через сколько все. Нужно экрану проверки.
     */
    class LoadTiming(val scenes: Int, val firstMillis: Long, val totalMillis: Long)

    private val loaded = mutableStateMapOf<SkyScene, DiSceneBitmaps>()

    var clouds by mutableStateOf<DiClouds?>(null)
        private set

    var lastLoad by mutableStateOf<LoadTiming?>(null)
        private set

    fun get(scene: SkyScene): DiSceneBitmaps? = loaded[scene]

    fun has(scene: SkyScene): Boolean = loaded[scene] != null && clouds != null

    fun clear() {
        loaded.clear()
        clouds = null
    }

    suspend fun ensure(scenes: Set<SkyScene>) {
        if (scenes.isEmpty()) return
        require(scenes.size <= SkyState.MAX_SCENES) { "Нельзя держать больше ${SkyState.MAX_SCENES} времён суток" }
        for (scene in loaded.keys.toList()) {
            if (scene !in scenes) loaded.remove(scene)
        }
        val begin = SystemClock.elapsedRealtime()
        if (clouds == null) {
            clouds = try {
                coroutineScope {
                    val light = async(Dispatchers.IO) { read("clouds_light") }
                    val storm = async(Dispatchers.IO) { read("clouds_storm") }
                    DiClouds(light.await(), storm.await())
                }
            } catch (e: IOException) {
                Log.w(TAG, "Не удалось прочитать облака фона «Ди»", e)
                null
            }
        }
        var decoded = 0
        var firstMillis = 0L
        for (scene in scenes) {
            if (loaded.containsKey(scene)) continue
            val bitmaps = decode(scene) ?: continue
            loaded[scene] = bitmaps
            if (decoded == 0) firstMillis = SystemClock.elapsedRealtime() - begin
            decoded++
        }
        if (decoded > 0) {
            val timing = LoadTiming(decoded, firstMillis, SystemClock.elapsedRealtime() - begin)
            lastLoad = timing
            Log.i(TAG, "Слои «Ди» загружены: ${timing.scenes} шт., первое время суток за ${timing.firstMillis} мс, все за ${timing.totalMillis} мс")
        }
    }

    /** Читает слои времени суток, не откладывая в хранилище (сборка неба при первом запуске держит свои). */
    suspend fun decode(scene: SkyScene): DiSceneBitmaps? = try {
        coroutineScope {
            DiSceneBitmaps(DiArt.Layer.entries.map { layer -> async(Dispatchers.IO) { read(DiArt.file(scene, layer)) } }.awaitAll())
        }
    } catch (e: IOException) {
        Log.w(TAG, "Не удалось прочитать слои фона «Ди» ${DiArt.prefix(scene)}", e)
        null
    }

    private fun read(name: String): ImageBitmap {
        val source = ImageDecoder.createSource(context.assets, "sky/di/$name.webp")
        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_HARDWARE
        }
        return bitmap.asImageBitmap()
    }

    private companion object {
        const val TAG = "PogodaSky"
    }
}

/**
 * Рисует фон «Ди» тем же порядком, что и расчёт цветов ([io.github.dumahuch.pogodaapp.sky.DiRaster]):
 * небо → погодная вуаль на небе (под обесцвечиванием непогоды) → солнце и луна своим цветом → облака (отдельные, число и размер по
 * погоде: [CloudLayout]; подкрашенные; вуаль красит и их) → пять гряд сзади вперёд (под обесцвечиванием); затемнение и приглушение лежат на небе и на облаках с грядами, но не на солнце и луне. Каждый слой двух времён суток ложится каскадом (вес / сумма весов до него).
 */
internal class DiPainter(private val store: DiBitmapStore, private val celestial: CelestialBitmaps) {

    private val effects = SkyEffects()
    private val hillSnow = HillSnowLook()
    private var tintKey = -1
    private var tintFilter: ColorFilter? = null
    private var cloudWeather: SkyWeather? = null
    private var cloudList: List<PlacedCloud> = emptyList()
    private var deckKey: Triple<Double, Double, Float>? = null
    private var deckBrush: Brush? = null

    /**
     * [lightning]: кадр грозы (молния между облаками и грядами, свет разряда поверх всего), пусто вне разряда.
     * [still]: готовые картинки неподвижной части (небо с солнцем и луной, гряды); с ними на каждом кадре заново рисуются
     * только облака. Без [still] всё рисуется напрямую (снимки неба для диска и капель).
     * [clouds], [ridges]: выключатели замера на экране проверки ([SkyProbe]).
     */
    fun draw(
        scope: DrawScope,
        look: SkyLook,
        lightning: LightningShot? = null,
        still: SkyStill? = null,
        clouds: Boolean = true,
        ridges: Boolean = true,
    ) {
        val loaded = look.weights.visible().filter { store.has(it) }
        if (loaded.isEmpty()) return
        val sheets = store.clouds ?: return
        val pan = DiArt.pan(look.weights)
        val w = scope.size.width.toDouble()
        val h = scope.size.height.toDouble()
        // Небо с вуалью под обесцвечиванием, затемнением грозы и ночным приглушением; солнце и луна лежат на небе своим
        // цветом (step-29, step-30), поэтому они вне слоя и ничем из этого не затемняются.
        val drawBack: DrawScope.() -> Unit = {
            effects.layer(this, look, force = false, withTone = true, opaque = true) {
                drawArtLayer(DiArt.Layer.Sky, loaded, look, pan, w, h)
                effects.drawVeil(this, look)
            }
            drawCelestial(look, celestial)
        }
        val drawRidgesNow: DrawScope.() -> Unit = { drawRidges(loaded, look, pan, w, h) }
        val noRidges: DrawScope.() -> Unit = {}
        // Заднее небо и гряды готовыми картинками по отдельности: при прокрутке меняется только ключ гряд (подъём).
        val backKey = stillKey(look, loaded, w, h)
        val backStep = still?.backStep(backKey) ?: StillGate.Step.Direct
        val ridgesStep = if (ridges) still?.ridgesStep(backKey + look.lift) ?: StillGate.Step.Direct else StillGate.Step.Direct
        if (still != null && backStep == StillGate.Step.Record) still.record(still.back, scope, drawBack)
        if (still != null && ridges && ridgesStep == StillGate.Step.Record) still.record(still.ridges, scope, drawRidgesNow)
        // В кадре записи поверх готовой картинки ложится живое небо: стекло карточек видит картинку на кадр позже, чем она
        // записана ([SkyStill]), и без живого неба под тучами на миг проступал дневной фон (найдено 27.12.2026).
        if (still != null && backStep != StillGate.Step.Direct) scope.drawLayer(still.back)
        if (backStep != StillGate.Step.Reuse) scope.drawBack()
        val drawFront: DrawScope.() -> Unit = when {
            !ridges -> noRidges
            still == null || ridgesStep == StillGate.Step.Direct -> drawRidgesNow
            else -> {
                val ridgesLayer = still.ridges
                val fresh = ridgesStep == StillGate.Step.Record
                ({
                    drawLayer(ridgesLayer)
                    if (fresh) drawRidgesNow()
                })
            }
        }
        // Облака и гряды в своём слое. Вуаль поверх облаков красит только их (SrcAtop на прозрачном слое), солнце под ними не задевает.
        // Во время молнии облака делятся на дальние и ближние (по порядку сверху вниз): молния лежит между ними своим светом, без
        // затемнения грозы, нижние прозрачные облака проходят перед ней, а гряды ещё ближе.
        val bolt = lightning?.takeIf { it.image != null && it.frame.bolt > 0.0 }
        val list = if (clouds) cloudsFor(look) else emptyList()
        val split = if (bolt == null) list.size else (list.size * bolt.frame.strike.boltDepth).toInt().coerceIn(0, list.size)
        effects.layer(scope, look, force = effects.hasVeil(look), withTone = true) {
            drawClouds(list, look, sheets, w, h, 0, split)
            effects.drawVeil(this, look, BlendMode.SrcAtop)
            if (bolt == null) drawFront()
        }
        if (bolt != null) {
            scope.drawBolt(bolt)
            effects.layer(scope, look, force = effects.hasVeil(look), withTone = true) {
                drawClouds(list, look, sheets, w, h, split, list.size)
                effects.drawVeil(this, look, BlendMode.SrcAtop)
                drawFront()
            }
        }
        lightning?.let { scope.drawFlash(it) }
    }

    /**
     * Всё, от чего зависит заднее небо: время суток, погода и вуаль, солнце и луна, размер и сами загруженные картины (пока
     * солнце или слой не догрузились, ключ другой, и картинка потом перезапишется). Подъёма прокруткой здесь нет: у слоя неба
     * глубина 0 ([DiArt.Layer.Sky]); у гряд к этому ключу добавляется подъём.
     */
    private fun stillKey(look: SkyLook, loaded: List<SkyScene>, w: Double, h: Double): List<Any?> =
        listOf<Any?>(look.weights, look.weather, look.veil, look.bodies, look.snowCover, w, h) +
            loaded.map { store.get(it) } + look.bodies.map { celestial.get(it.file) }

    private fun DrawScope.drawRidges(loaded: List<SkyScene>, look: SkyLook, pan: Double, w: Double, h: Double) {
        for (layer in DiArt.Layer.entries) {
            if (layer != DiArt.Layer.Sky) drawArtLayer(layer, loaded, look, pan, w, h)
        }
    }

    /** Один слой картины, смешанный между временами суток каскадом (вес / сумма весов до него); гряды со снегом шейдером. */
    private fun DrawScope.drawArtLayer(layer: DiArt.Layer, loaded: List<SkyScene>, look: SkyLook, pan: Double, w: Double, h: Double) {
        val place = DiArt.place(layer, w, h, pan, look.lift)
        val snowy = layer != DiArt.Layer.Sky && look.snowCover > 0.0
        val light = if (snowy) DiArt.tint(look.weights) else null
        var sum = 0.0
        for (scene in loaded) {
            val image = store.get(scene)?.layers?.get(layer.ordinal) ?: continue
            val weight = look.weights[scene]
            sum += weight
            val alpha = (weight / sum).toFloat()
            if (light != null) {
                hillSnow.draw(this, image, place.left.toFloat(), place.top.toFloat(), place.scale.toFloat(), alpha, look.snowCover, light)
            } else {
                drawPlaced(image, place, alpha)
            }
        }
    }

    /** Раскладка облаков погоды: пересчитывается только при смене погоды. */
    private fun cloudsFor(look: SkyLook): List<PlacedCloud> {
        if (look.weather != cloudWeather) {
            cloudList = CloudLayout.of(look.weather)
            cloudWeather = look.weather
        }
        return cloudList
    }

    /**
     * Облака [list] с номера [from] до [to] (порядок сверху вниз, нижние поверх): каждое рисуется своим куском листа (отражённое
     * по горизонтали при [PlacedCloud.mirrored]); те, что целиком за краем экрана, пропускаются.
     */
    private fun DrawScope.drawClouds(list: List<PlacedCloud>, look: SkyLook, clouds: DiClouds, w: Double, h: Double, from: Int, to: Int) {
        val place = DiArt.placeClouds(w, h, look.cloudPosition)
        val filter = tint(look)
        if (from == 0 && look.weather.deck > DECK_MIN_ALPHA) {
            drawRect(deckBrush(look.weather.deck, look.weather.darkShare, h.toFloat()), Offset.Zero, Size(w.toFloat(), (DiArt.DECK_END * h).toFloat()), colorFilter = filter)
        }
        for (index in from until to) {
            val cloud = list[index]
            val left = place.left + cloud.left * place.scale
            val top = place.top + cloud.top * place.scale
            val width = cloud.width * place.scale
            val height = cloud.height * place.scale
            if (left + width < 0 || left > w || top + height < 0 || top > h) continue
            val scale = (cloud.scale * place.scale).toFloat()
            withTransform({
                if (cloud.mirrored) {
                    translate((left + width).toFloat(), top.toFloat())
                    scale(-scale, scale, pivot = Offset.Zero)
                } else {
                    translate(left.toFloat(), top.toFloat())
                    scale(scale, scale, pivot = Offset.Zero)
                }
            }) {
                drawImage(
                    if (cloud.storm) clouds.storm else clouds.light,
                    srcOffset = IntOffset(cloud.rect.x, cloud.rect.y),
                    srcSize = IntSize(cloud.rect.w, cloud.rect.h),
                    alpha = cloud.alpha.toFloat(),
                    colorFilter = filter,
                )
            }
        }
    }

    /**
     * Градиент пелены (как [io.github.dumahuch.pogodaapp.sky.DiRaster]): цвет [DiArt.deckColor], вверху темнее
     * ([DiArt.deckShade]), прозрачность [DiArt.deckAlpha] по высоте; пересоздаётся при смене плотности, цвета или высоты экрана.
     */
    private fun deckBrush(deck: Double, darkShare: Double, height: Float): Brush {
        val key = Triple(deck, darkShare, height)
        deckBrush?.let { if (key == deckKey) return it }
        val base = DiArt.deckColor(darkShare)
        val end = DiArt.DECK_END
        val stops = Array(DECK_STOPS + 1) { i ->
            val y = end * i / DECK_STOPS
            val k = DiArt.deckShade(y) / 255.0
            val color = Color(
                red = (base.r * k).toFloat().coerceIn(0f, 1f),
                green = (base.g * k).toFloat().coerceIn(0f, 1f),
                blue = (base.b * k).toFloat().coerceIn(0f, 1f),
                alpha = DiArt.deckAlpha(deck, y).toFloat(),
            )
            (i.toFloat() / DECK_STOPS) to color
        }
        val created = Brush.verticalGradient(*stops, startY = 0f, endY = (end * height).toFloat())
        deckKey = key
        deckBrush = created
        return created
    }

    private fun DrawScope.drawPlaced(image: ImageBitmap, place: Placement, alpha: Float, filter: ColorFilter? = null) {
        drawScaled(image, place.left.toFloat(), place.top.toFloat(), place.scale.toFloat(), alpha, filter)
    }

    /**
     * Подкраска облаков умножением на цвет времени суток, серость плотной облачности ([SkyWeather.cloudShade]) и подъём яркости
     * при малой облачности ([SkyWeather.cloudLift], результат обрезается белым); фильтр пересоздаётся только при заметной смене цвета.
     */
    private fun tint(look: SkyLook): ColorFilter {
        val t = DiArt.tint(look.weights)
        val k = look.weather.cloudShade * look.weather.cloudLift
        val r = (t.r * k).roundToInt().coerceIn(0, MAX_TINT)
        val g = (t.g * k).roundToInt().coerceIn(0, MAX_TINT)
        val b = (t.b * k).roundToInt().coerceIn(0, MAX_TINT)
        val key = (r shl 20) or (g shl 10) or b
        tintFilter?.let { if (key == tintKey) return it }
        val scale = 1f / 255f
        val created = ColorFilter.colorMatrix(
            ColorMatrix(
                floatArrayOf(
                    r * scale, 0f, 0f, 0f, 0f,
                    0f, g * scale, 0f, 0f, 0f,
                    0f, 0f, b * scale, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f,
                ),
            ),
        )
        tintKey = key
        tintFilter = created
        return created
    }

    private companion object {
        /** Множитель цвета в единицах 0…255 с запасом на подъём яркости (до 1,14 · 255 ≈ 291). */
        const val MAX_TINT = 400

        /** Точек градиента пелены по высоте: плавный край без ступенек. */
        const val DECK_STOPS = 16
    }
}
