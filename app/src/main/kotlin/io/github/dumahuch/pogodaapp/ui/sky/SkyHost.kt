package io.github.dumahuch.pogodaapp.ui.sky

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.CancellationException
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleStartEffect
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeInputSharing
import dev.chrisbanes.haze.HazePerformanceMode
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.LocalHazePerformanceMode
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import io.github.dumahuch.pogodaapp.home.HomeUiState
import io.github.dumahuch.pogodaapp.settings.CardFill
import io.github.dumahuch.pogodaapp.settings.CardShadow
import io.github.dumahuch.pogodaapp.sky.Celestial
import io.github.dumahuch.pogodaapp.sky.CloudLayers
import io.github.dumahuch.pogodaapp.sky.DiArt
import io.github.dumahuch.pogodaapp.sky.DiMaps
import io.github.dumahuch.pogodaapp.sky.DiRaster
import io.github.dumahuch.pogodaapp.sky.HillSnow
import io.github.dumahuch.pogodaapp.sky.PrecipKind
import io.github.dumahuch.pogodaapp.sky.PrecipSpec
import io.github.dumahuch.pogodaapp.sky.SkyRaster
import io.github.dumahuch.pogodaapp.sky.SkyDrift
import io.github.dumahuch.pogodaapp.sky.SkyOverride
import io.github.dumahuch.pogodaapp.sky.SkyLook
import io.github.dumahuch.pogodaapp.sky.SkyPalette
import io.github.dumahuch.pogodaapp.sky.SkySampler
import io.github.dumahuch.pogodaapp.sky.SkyScene
import io.github.dumahuch.pogodaapp.sky.SkyState
import io.github.dumahuch.pogodaapp.sky.SkyThemeDriver
import io.github.dumahuch.pogodaapp.sky.SunPosition
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.PogodaColors
import io.github.dumahuch.pogodaapp.ui.PogodaPalette
import io.github.dumahuch.pogodaapp.ui.components.FogOnGlass
import io.github.dumahuch.pogodaapp.ui.components.LensSky
import io.github.dumahuch.pogodaapp.ui.components.RainLedges
import io.github.dumahuch.pogodaapp.ui.components.RainOnGlass
import io.github.dumahuch.pogodaapp.ui.components.LocalGlass
import io.github.dumahuch.pogodaapp.ui.components.floors
import io.github.dumahuch.pogodaapp.ui.components.forCards
import io.github.dumahuch.pogodaapp.ui.rememberMinute
import io.github.dumahuch.pogodaapp.ui.components.rememberGlass
import io.github.dumahuch.pogodaapp.ui.mixWith
import io.github.dumahuch.pogodaapp.weather.Condition
import io.github.dumahuch.pogodaapp.weather.HourSnow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.math.roundToInt
import java.time.Instant
import kotlin.math.PI

/** Что нужно небу от экрана: где мы (для положения солнца), какая сейчас погода и сколько осадков в этот час (мм, если известно). */
internal data class SkyInput(
    val latitude: Double,
    val longitude: Double,
    val condition: Condition,
    val precipitationMm: Double? = null,
    val cloudCoverPercent: Double? = null,
    /** Ветер в этот час: скорость (км/ч) и откуда дует (градусы); от них зависят наклон дождя и снос снега. */
    val windKmh: Double? = null,
    val windFromDegrees: Int? = null,
    /** Влажность (%) и видимость (м) в этот час: от них зависит, насколько запотевает стекло. */
    val humidity: Int? = null,
    val visibilityM: Double? = null,
    /** Температура воздуха сейчас (°C): от неё зависит иней на стекле. */
    val temperatureC: Double? = null,
    /** Облачность по ярусам (низкие, средние, высокие): перистые светлее и тоньше туч. */
    val layers: CloudLayers? = null,
    /** Сейчас морось. */
    val drizzle: Boolean = false,
    /** Снежный покров сейчас (см, пусто без данных) и снег, выпавший за последние часы (см): от них сугробы на карточках. */
    val snowDepthCm: Double? = null,
    val recentSnowCm: Double? = null,
)

/**
 * Небо показывается только когда есть прогноз. Погода «сейчас» та же, что у шапки: станцию и радар в неё уже внёс
 * [io.github.dumahuch.pogodaapp.weather.NowForecast].
 */
internal fun HomeUiState.skyInput(now: Instant): SkyInput? {
    val content = this as? HomeUiState.Content ?: return null
    val details = content.forecast.detailsAt(now)
    return SkyInput(
        latitude = content.place.latitude,
        longitude = content.place.longitude,
        condition = content.forecast.current.condition,
        drizzle = content.forecast.current.drizzle,
        precipitationMm = content.forecast.current.precipitationMm,
        cloudCoverPercent = (content.forecast.current.cloudCover ?: content.strip.firstOrNull()?.cloudCover)?.toDouble(),
        windKmh = details?.windKmh,
        windFromDegrees = details?.windDirection,
        humidity = details?.humidity,
        visibilityM = details?.visibilityM,
        temperatureC = content.forecast.current.temperature,
        layers = details?.let { CloudLayers.ofPercent(it.cloudLowPercent, it.cloudMidPercent, it.cloudHighPercent) },
        snowDepthCm = content.strip.firstOrNull()?.snowDepthM?.let { it * CM_PER_M },
        recentSnowCm = HourSnow.recentCm(content.forecast.hours, now),
    )
}

private const val CM_PER_M = 100.0

/** Что видно на экране проверки: положение солнца, доли картин, облака и читаемость текста. */
@Stable
internal class SkyDiagnostics {

    class Snapshot(
        val elevation: Double,
        val solarHour: Double,
        val weights: List<Pair<SkyScene, Double>>,
        val cloudPosition: Double,
        val darkInk: Boolean,
        val hero: Double,
        val cards: Double,
        val buttons: Double,
        val load: DiBitmapStore.LoadTiming?,
    )

    var snapshot by mutableStateOf<Snapshot?>(null)
        private set

    fun publish(sky: SkyState, palette: SkyPalette, cloudPosition: Double, load: DiBitmapStore.LoadTiming?) {
        snapshot = Snapshot(
            elevation = sky.sun.elevation,
            solarHour = sky.sun.solarHour,
            weights = sky.weights.visible().map { it to sky.weights[it] },
            cloudPosition = cloudPosition,
            darkInk = palette.darkInk,
            hero = palette.contrast.hero,
            cards = palette.contrast.cards,
            buttons = palette.contrast.buttons,
            load = load,
        )
    }
}

private const val DRIFT_STEP_MILLIS = 50L
private const val THEME_STEP_MILLIS = 250L
private const val THEME_FAST_STEP_MILLIS = 33L
private const val REVEAL_MILLIS = 600

/** Через сколько после ухода с экрана картины выгружаются из памяти (две минуты). */
private const val UNLOAD_DELAY_MILLIS = 120_000L
private const val TWO_PI = 2 * PI

/** Секунд «прошло» для смены цвета текста, когда анимации выключены: переключение происходит сразу. */
private const val INSTANT_SECONDS = 10.0

private const val TAG = "PogodaSky"

/**
 * Хозяин неба: считает небо по месту, времени и погоде, рисует его под экраном и раздаёт экрану цвета
 * ([LocalPogodaPalette], [LocalContentColor]). Пока прогноза нет или картины не загрузились, фон спокойный
 * дневной градиент шага 1; небо проявляется за 0,6 с, и цвета интерфейса переходят вместе с ним.
 *
 * Цвета интерфейса пересчитываются по карте яркости 4 раза в секунду (быстрее, пока меняется цвет текста) на фоновом потоке,
 * облака сдвигаются 20 раз в секунду. Если в системе выключены анимации или включена экономия энергии,
 * облака стоят на месте и цвета считаются один раз на каждое состояние неба.
 */
@Composable
internal fun SkyHost(
    input: SkyInput?,
    override: SkyOverride,
    diagnostics: SkyDiagnostics?,
    onDarkIcons: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    glassBlur: Boolean = true,
    cardShadow: CardShadow = CardShadow.Soft,
    cardFill: CardFill = CardFill.Glass,
    content: @Composable () -> Unit,
) {
    val appContext = LocalContext.current.applicationContext
    // Карты яркости и картины фона «Ди».
    val raster by produceState<SkyRaster?>(null, appContext) {
        value = withContext(Dispatchers.IO) { loadRaster(appContext) }
    }
    val store = remember(appContext) { DiBitmapStore(appContext) }
    DisposableEffect(store) { onDispose { store.clear() } }
    val celestial = remember(appContext) { CelestialBitmaps(appContext) }
    DisposableEffect(celestial) { onDispose { celestial.clear() } }
    // Неподвижная часть неба готовыми картинками (step-122): каждый кадр заново рисуются только облака.
    val graphicsContext = LocalGraphicsContext.current
    val still = remember(graphicsContext) { SkyStill(graphicsContext) }
    DisposableEffect(still) { onDispose { still.drop() } }
    val parallax = remember { SkyParallax() }
    val focus = remember { SkyFocus() }
    val focusAmount = focus.amount()
    val sharp = remember(focusAmount) { derivedStateOf { focusAmount.value <= 0f } }
    LaunchedEffect(parallax) { parallax.settle() }
    var hostSize by remember { mutableStateOf(IntSize.Zero) }
    // Положение верха хозяина в окне: от него считается небо в линзах капель.
    var hostTop by remember { mutableFloatStateOf(0f) }
    val animationsOn by rememberAnimationsEnabled()
    var started by remember { mutableStateOf(true) }
    LifecycleStartEffect(Unit) {
        started = true
        still.renew()
        onStopOrDispose { started = false }
    }
    // Небо живёт (движется, пересчитывает цвета, снимает кадры), пока приложение на виду и небо не закрыто картой.
    // Картины в памяти ведёт только `started`: по возвращению с карты небо не мигает пустым фоном.
    val running = started && !SkyCover.covered
    val now by rememberMinute(running)
    val sky = remember(input, override, now) { input?.let { buildSky(it, override, now) } }
    val precip = remember(sky, input, override) { precipSpec(sky, input, override) }

    // Картины в памяти: ровно те, что нужны сейчас; когда приложение ушло с экрана надолго, память освобождается.
    val scenes = remember(sky) { sky?.weights?.visible()?.toSet().orEmpty() }
    LaunchedEffect(store, scenes, started) {
        if (started) {
            store.ensure(scenes)
        } else {
            // Короткий уход (свайп между приложениями) картины не трогает: иначе при возвращении небо мигало бы нейтральным светлым фоном.
            delay(UNLOAD_DELAY_MILLIS)
            store.clear()
            // Готовые картинки держат ссылки на картины и сами занимают память видеокарты: тоже освобождаются.
            still.drop()
        }
    }

    // Солнце и луна: только нужные картинки (обычно одна или две).
    val bodyFiles = remember(sky) { sky?.bodies?.map { it.file }?.toSet().orEmpty() }
    LaunchedEffect(celestial, bodyFiles, started) { if (started) celestial.ensure(bodyFiles) }

    var phase by remember { mutableDoubleStateOf(SkyDrift.START_PHASE) }
    LaunchedEffect(animationsOn, running, sky?.weather) {
        if (!animationsOn || !running) return@LaunchedEffect
        val speed = sky?.weather?.let(SkyDrift::speed) ?: return@LaunchedEffect
        var last = SystemClock.elapsedRealtimeNanos()
        while (true) {
            delay(DRIFT_STEP_MILLIS)
            val at = SystemClock.elapsedRealtimeNanos()
            // Пока идёт переход между окнами, облака стоят: перерисовка неба отнимает кадры у перехода.
            if (!SkyPause.active) phase = (phase + speed * (at - last) / NANOS_PER_SECOND) % TWO_PI
            last = at
        }
    }

    val driver = remember(raster) { raster?.let { SkyThemeDriver(SkySampler(it)) } }
    // Водитель цветов не потокобезопасен: прерванный счёт прежнего цикла мог ещё идти, когда начинается новый.
    val driverLock = remember(driver) { Mutex() }
    var skyPalette by remember { mutableStateOf<PogodaPalette?>(null) }
    LaunchedEffect(driver, sky, animationsOn, running, diagnostics != null, cardFill) {
        val themeDriver = driver ?: return@LaunchedEffect
        val state = sky ?: return@LaunchedEffect
        if (!running) return@LaunchedEffect
        var last = SystemClock.elapsedRealtimeNanos()
        while (true) {
            if (animationsOn && SkyPause.active) {
                delay(THEME_FAST_STEP_MILLIS)
                continue
            }
            val at = SystemClock.elapsedRealtimeNanos()
            val seconds = if (animationsOn) (at - last) / NANOS_PER_SECOND else INSTANT_SECONDS
            last = at
            val cloudPosition = SkyDrift.position(state.pan, phase)
            val lift = DiArt.liftOf(parallax.scrollPx.toDouble(), hostSize.height.toDouble())
            // Кадр 41×89 и снятие цветов (стенд 22.11: около 50 мс каждые 300 мс в отладочной сборке) на фоновом потоке:
            // главный поток в это время рисует кадры. Палитра отдаётся экрану уже на главном.
            val (palette, ui, settled) = withContext(Dispatchers.Default) {
                driverLock.withLock {
                    themeDriver.floors = cardFill.floors
                    val scores = themeDriver.measure(state, cloudPosition, lift)
                    val computed = themeDriver.palette(scores, seconds)
                    Triple(computed, computed.toUi(), themeDriver.settled)
                }
            }
            skyPalette = ui
            diagnostics?.publish(state, palette, cloudPosition, store.lastLoad)
            if (!animationsOn) break
            delay(if (settled) THEME_STEP_MILLIS else THEME_FAST_STEP_MILLIS)
        }
    }

    val visibleLoaded = sky?.weights?.visible()?.count { store.has(it) } ?: 0
    val ready = visibleLoaded > 0 && skyPalette != null
    val reveal by animateFloatAsState(
        targetValue = if (ready) 1f else 0f,
        animationSpec = tween(REVEAL_MILLIS),
        label = "skyReveal",
    )

    // Снимок последнего неба: показывается с первого кадра, пока настоящие картины декодируются, и плавно уступает им место.
    val restored = remember(appContext) { SkySnapshotStorage.load(appContext) }
    var snapshotGivenUp by remember { mutableStateOf(false) }
    LaunchedEffect(ready) {
        if (ready) {
            snapshotGivenUp = false
        } else {
            // Если неба так и нет (нет разрешения, нет данных), старый снимок не должен висеть вечно.
            delay(SNAPSHOT_HOLD_MILLIS)
            snapshotGivenUp = true
        }
    }
    val snapshotAlpha by animateFloatAsState(
        targetValue = if (restored != null && !snapshotGivenUp) 1f else 0f,
        animationSpec = tween(REVEAL_MILLIS),
        label = "skySnapshot",
    )
    val base = PogodaPalette.Neutral.mixWith(restored?.palette ?: PogodaPalette.Neutral, snapshotAlpha)
    val palette = base.mixWith(skyPalette ?: base, reveal)
    // Погоды ещё не было ни разу (нет ни снимка, ни прогноза): небо собирается само, пока настоящее его не накроет.
    var assembling by remember { mutableStateOf(restored == null && input == null) }
    if (reveal >= 1f) assembling = false
    LaunchedEffect(palette.darkInk) { onDarkIcons(palette.darkInk) }

    // Раз в две минуты, пока приложение на виду и небо настоящее, снимок неба уходит на диск для следующего запуска.
    val snapshotLayer = rememberGraphicsLayer()
    val snapshotPainter by rememberUpdatedState(remember(store, celestial) { DiPainter(store, celestial) })
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val latestSky by rememberUpdatedState(sky)
    val latestPalette by rememberUpdatedState(skyPalette)
    LaunchedEffect(ready, running, override.active) {
        if (!ready || !running || override.active) return@LaunchedEffect
        delay(SNAPSHOT_FIRST_DELAY_MILLIS)
        while (true) {
            val state = latestSky
            val colors = latestPalette
            if (state != null && colors != null && hostSize.width > 0) {
                val lift = DiArt.liftOf(parallax.scrollPx.toDouble(), hostSize.height.toDouble())
                captureSnapshot(
                    appContext, snapshotLayer, snapshotPainter, state.look(SkyDrift.position(state.pan, phase), lift), colors,
                    density, layoutDirection, hostSize,
                )
            }
            delay(SNAPSHOT_REPEAT_MILLIS)
        }
    }

    // Часы дождя и снега общие для неба и капель на стекле карточек.
    val precipClock = rememberPrecipClock(precip != null && animationsOn && running && !SkyPause.active)
    val snowOnCards = rememberSnowOnCards(precip, input, override, animationsOn, running, precipClock)
    val fog = rememberGlassFog(input, override, animationsOn, running)
    val frost = rememberGlassFrost(input, override, animationsOn, running)

    // Небо для линз капель и свечения тумана: тот же маленький снимок, раз в 10 с, пока идёт дождь или стекло запотело
    // (и на экране проверки тоже).
    // Мокрое стекло: дождь, а снег теплее +0,5 °C тает на стекле каплями (слабее дождя той же силы).
    val rainStrength = precip?.takeIf { it.kind == PrecipKind.Rain }?.strength
        ?: precip?.takeIf { it.kind == PrecipKind.Snow && (snowTemperatureC(input, override) ?: 0.0) > SNOW_MELT_ON_GLASS_C }
            ?.strength?.times(MELT_ON_GLASS_SHARE)
    val raining = rainStrength != null
    val fogged = fog != null
    val lensLayer = rememberGraphicsLayer()
    val lensSky = remember { mutableStateOf<LensSky?>(null) }
    LaunchedEffect(raining, fogged, ready, running) {
        if (!(raining || fogged) || !ready || !running) return@LaunchedEffect
        while (true) {
            val state = latestSky
            val colors = latestPalette
            if (state != null && colors != null && hostSize.width > 0) {
                val lift = DiArt.liftOf(parallax.scrollPx.toDouble(), hostSize.height.toDouble())
                try {
                    val image = recordSky(
                        lensLayer, snapshotPainter, state.look(SkyDrift.position(state.pan, phase), lift),
                        density, layoutDirection, hostSize,
                    )
                    lensSky.value = LensSky(image, hostTop, hostSize.width)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Не удалось снять небо для капель", e)
                }
            }
            delay(LENS_REPEAT_MILLIS)
        }
    }
    // В мороз капли на стекле замерзают: вместо них иней.
    val frosty = frostTarget(input, override) > 0f
    // Стекло мокнет с начала дождя (по часам дождя), россыпь капель зависит от ветра (ступенью 5 км/ч, чтобы стекло не пересобиралось).
    val wetSince = remember(raining) { Snapshot.withoutReadObservation { precipClock.value } }
    val rainWind = precip?.windKmh?.let { (it / WIND_STEP_KMH).roundToInt() * WIND_STEP_KMH } ?: 0.0
    val drizzling = precip?.drizzle == true
    val rainOnGlass = remember(rainStrength, animationsOn, frosty, rainWind, wetSince, drizzling) {
        rainStrength?.takeUnless { frosty }?.let { RainOnGlass(precipClock, it, lensSky, animationsOn, rainWind, wetSince, drizzling) }
    }

    // Гроза: вспышки, молния и отблеск на стекле, только с анимацией и когда небо уже видно.
    val storming = (override.condition ?: input?.condition) == Condition.Storm
    val lightning = rememberLightning(storming && animationsOn && running && ready)
    val glassFlash = remember(lightning) { derivedStateOf { lightning.value?.frame?.flash?.toFloat() ?: 0f } }

    val fogOnGlass = remember(fog, animationsOn) { fog?.let { FogOnGlass(it, lensSky, animationsOn) } }

    // Стекло размывает то, что нарисовано на небе (вместе с начальным градиентом, пока неба ещё нет).
    val hazeState = rememberHazeState()
    // Без размытия (выключатель на экране проверки) нет ни источника размытия, ни самого размытия: кадры сравниваются честно.
    // Погоду на стекле можно выключить на экране проверки ([SkyProbe]), чтобы замерить, сколько она стоит.
    val glassWeather = SkyProbe.glassWeather
    // Непрозрачная плита (настройка «Заливка карточек»): свои цвета у карточек и кнопок, размытия нет.
    val glass = rememberGlass(
        palette.forCards(cardFill),
        if (glassBlur && cardFill.isGlass) hazeState else null,
        fill = cardFill,
        lifted = cardShadow == CardShadow.Strong,
        snow = snowOnCards.takeIf { glassWeather },
        rain = rainOnGlass.takeIf { glassWeather },
        fog = fogOnGlass?.takeIf { glassWeather },
        frost = frost?.takeIf { glassWeather },
        flash = glassFlash.takeIf { glassWeather },
    )

    CompositionLocalProvider(
        LocalPogodaPalette provides palette,
        LocalGlass provides glass,
        LocalContentColor provides palette.ink,
        LocalSkyParallax provides parallax,
        LocalSkyFocus provides focus,
        // Размытие стекла на 79 % разрешения (по умолчанию Haze): замер 18.11.2026 показал, что 50 % ничего не даёт
        // (кадр 31,2 и 32,7 мс), а зерно крупнее. На экране проверки можно сравнить ([SkyProbe.fullBlur]).
        LocalHazePerformanceMode provides if (SkyProbe.fullBlur) HazePerformanceMode.Balanced else HazePerformanceMode.Performance,
    ) {
        Box(
            modifier
                .onSizeChanged { hostSize = it }
                .onGloballyPositioned { hostTop = it.positionInRoot().y },
        ) {
            SkyBackground(
                sky = sky,
                store = store,
                celestial = celestial,
                still = still,
                sharp = { sharp.value },
                lift = { height -> DiArt.liftOf(parallax.scrollPx.toDouble(), height) },
                snapshot = restored?.image,
                snapshotAlpha = { snapshotAlpha },
                phase = { phase },
                lightning = { lightning.value },
                precip = precip,
                ledges = rainOnGlass?.takeIf { glassWeather }?.ledges,
                precipClock = precipClock,
                lightSky = palette.darkInk,
                fogMotion = animationsOn && running && !SkyPause.active,
                reveal = { reveal },
                assembling = assembling,
                modifier = Modifier.matchParentSize()
                    .then(if (glassBlur) Modifier.skySource(hazeState) else Modifier),
                // Размытие внутренних страниц внутри источника стекла: карточки берут то небо, что видно на экране.
                soft = Modifier.softSky(amount = { focusAmount.value }, darkInk = { palette.darkInk }),
            )
            content()
        }
    }
}

/** Фон: спокойный градиент, поверх него небо (когда готово). */
@Composable
private fun SkyBackground(
    sky: SkyState?,
    store: DiBitmapStore,
    celestial: CelestialBitmaps,
    still: SkyStill,
    sharp: () -> Boolean,
    lift: (heightPx: Double) -> Double,
    snapshot: ImageBitmap?,
    snapshotAlpha: () -> Float,
    phase: () -> Double,
    lightning: () -> LightningShot?,
    precip: PrecipSpec?,
    ledges: RainLedges?,
    precipClock: State<Double>,
    lightSky: Boolean,
    fogMotion: Boolean,
    reveal: () -> Float,
    assembling: Boolean,
    soft: Modifier,
    modifier: Modifier = Modifier,
) {
    val painter = remember(store, celestial) { DiPainter(store, celestial) }
    Box(modifier) {
        // Не в фокус уходит только само небо. Осадки лежат рядом и остаются резкими: размытые брызги, капли под
        // карточками и морось пропадали совсем (Дима 30.12.2026).
        Box(Modifier.matchParentSize().then(soft).background(PogodaColors.SkyBrush)) {
            if (assembling) AssemblingSky(Modifier.matchParentSize())
            if (snapshot != null) {
                Box(
                    Modifier
                        .matchParentSize()
                        .graphicsLayer { alpha = snapshotAlpha() }
                        .drawBehind {
                            drawImage(
                                snapshot,
                                dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                                filterQuality = FilterQuality.Medium,
                            )
                        },
                )
            }
            if (sky != null) {
                Box(
                    Modifier
                        .matchParentSize()
                        .graphicsLayer { alpha = reveal() }
                        .drawBehind {
                            painter.draw(
                                this,
                                sky.look(SkyDrift.position(sky.pan, phase()), lift(size.height.toDouble())),
                                lightning(),
                                still.takeIf { SkyProbe.still }?.whenSharp(sharp()),
                                clouds = SkyProbe.clouds,
                                ridges = SkyProbe.ridges,
                            )
                        },
                )
                // Туман, дождь и снег на небе можно выключить на экране проверки ([SkyProbe.skyWeather]).
                if (SkyProbe.skyWeather) FogLayer(sky, fogMotion, Modifier.matchParentSize().graphicsLayer { alpha = reveal() })
            }
        }
        if (sky != null) {
            // Дождь и снег лежат на небе и под подложкой не нужны: они вместе с небом проявляются и вместе с ним размываются стеклом.
            if (SkyProbe.skyWeather) PrecipLayer(
                spec = precip,
                clock = precipClock,
                lightSky = lightSky,
                modifier = Modifier.matchParentSize().graphicsLayer { alpha = reveal() },
                ledges = ledges,
            )
        }
    }
}

private const val NANOS_PER_SECOND = 1e9

/** Сколько ждать неба при запуске, прежде чем отпустить старый снимок (если неба так и нет). */
private const val SNAPSHOT_HOLD_MILLIS = 5_000L

/** Снимок делается спустя это время после того, как небо проявилось (цвета успевают устояться), затем регулярно. */
private const val SNAPSHOT_FIRST_DELAY_MILLIS = 3_000L
private const val SNAPSHOT_REPEAT_MILLIS = 120_000L

/** Ширина снимка в пикселях: маленькая картинка вместо неба, сглаживание при растяжении даёт нужную размытость. */
private const val SNAPSHOT_WIDTH = 96

/** Рисует небо в маленький слой и сохраняет его вместе с цветами интерфейса. Ошибки только в журнал. */
private suspend fun captureSnapshot(
    context: Context,
    layer: GraphicsLayer,
    painter: DiPainter,
    look: SkyLook,
    colors: PogodaPalette,
    density: Density,
    layoutDirection: LayoutDirection,
    host: IntSize,
) {
    try {
        val image = recordSky(layer, painter, look, density, layoutDirection, host).asAndroidBitmap()
        withContext(Dispatchers.IO) {
            val soft = image.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
            SkySnapshotStorage.save(context, soft, colors)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Не удалось снять снимок неба", e)
    }
}

/** Маленький снимок неба, как оно видно на экране шириной [host]: для диска и для линз капель. */
private suspend fun recordSky(
    layer: GraphicsLayer,
    painter: DiPainter,
    look: SkyLook,
    density: Density,
    layoutDirection: LayoutDirection,
    host: IntSize,
): ImageBitmap {
    val height = (SNAPSHOT_WIDTH * host.height.toFloat() / host.width).roundToInt().coerceAtLeast(1)
    layer.record(density, layoutDirection, IntSize(SNAPSHOT_WIDTH, height)) {
        painter.draw(this, look)
    }
    return layer.toImageBitmap()
}

/** Ветер для капель на стекле берётся ступенью столько км/ч. */
private const val WIND_STEP_KMH = 5.0

/** Как часто обновляется небо в линзах капель: облака плывут медленно, чаще не нужно. */
private const val LENS_REPEAT_MILLIS = 10_000L

/** Облачность, с которой экран проверки рисует «Пасмурно»: сплошная, как у плотных облаков в прогнозе. */
private const val OVERCAST_COVER_PERCENT = 100.0

private fun buildSky(input: SkyInput, override: SkyOverride, now: Instant): SkyState {
    val sun = override.solarHour?.let { SunPosition.atSolarHour(input.latitude, now, it) }
        ?: SunPosition.at(input.latitude, input.longitude, now)
    // Подставленная на экране проверки погода идёт без осадков: берётся средняя сила. Пасмурное небо при этом считается
    // как при сплошной облачности из прогноза, то есть так же, как на настоящих данных (те же цвет и густота облаков).
    val measured = override.condition == null
    return SkyState.of(
        sun,
        override.condition ?: input.condition,
        if (measured) input.precipitationMm else null,
        if (measured) input.cloudCoverPercent else if (override.condition == Condition.Cloudy) OVERCAST_COVER_PERCENT else null,
        override.moonCycle?.let { Celestial.testMoon(input.latitude, it, override.oldMoon) }
            ?: Celestial.moonSky(
                input.latitude,
                input.longitude,
                override.solarHour?.let { Celestial.instantAtSolarHour(input.longitude, now, it) } ?: now,
                override.oldMoon,
            ),
        SunPosition.atSolarHour(input.latitude, now, 12.0).elevation,
        layers = if (measured) input.layers else null,
        windKmh = if (override.windy == true) CHECK_WIND_KMH else if (measured) input.windKmh else null,
        visibilityM = if (measured) input.visibilityM else null,
        drizzle = override.drizzleOr(input.drizzle),
    ).withSnow(HillSnow.cover(lyingSnowCm(input, override)))
}

/** Ветер кнопки «Ветер» на экране проверки, км/ч. */
private const val CHECK_WIND_KMH = 40.0

/**
 * Дождь или снег для неба [sky]: вид погоды с экрана проверки или настоящий, осадки и ветер из прогноза (на экране проверки
 * осадков нет, берётся средняя сила, а ветер по таблице вида погоды или сильный по кнопке «Ветер»; температура с кнопок мороза).
 */
private fun precipSpec(sky: SkyState?, input: SkyInput?, override: SkyOverride): PrecipSpec? {
    if (sky == null || input == null) return null
    val measured = override.condition == null
    return PrecipSpec.of(
        condition = override.condition ?: input.condition,
        precipitationMm = if (measured) input.precipitationMm else null,
        // Кнопка «Ветер» на экране проверки даёт сильный ветер и осадкам: наклон снега, козырёк и пыль с сугробов.
        windKmh = if (override.windy == true) CHECK_WIND_KMH else (if (measured) input.windKmh else null) ?: sky.weather.wind,
        windFromDegrees = if (measured) input.windFromDegrees else null,
        drizzle = override.drizzleOr(input.drizzle),
        temperatureC = snowTemperatureC(input, override),
    )
}

/** Капли тающего снега на стекле: доля силы дождя при той же силе осадков. */
private const val MELT_ON_GLASS_SHARE = 0.6

private fun loadRaster(context: Context): SkyRaster? = try {
    context.assets.open(DiMaps.ASSET_PATH).use { DiRaster(DiMaps.read(it)) }
} catch (e: IOException) {
    Log.w(TAG, "Не удалось прочитать карты яркости неба", e)
    null
} catch (e: IllegalArgumentException) {
    Log.w(TAG, "Файл карт яркости неба испорчен", e)
    null
}

/**
 * Небо как источник размытия стекла. Общий источник (Haze 2.1, `HazeInputSharing.Auto`): небо рисуется в отдельный слой
 * один раз на кадр, и все карточки размывают его, а не рисуют небо каждая заново. Замер 22.11.2026 (сборка как выпуск):
 * без размытия кадры прокрутки и переходов в 2–3 раза дешевле, значит, вся цена в стекле. Цена общего источника: около
 * 25–33 МБ видеопамяти. Выключатель на экране проверки ([SkyProbe.blurShared]) для сравнения на стенде.
 */
@OptIn(ExperimentalHazeApi::class)
private fun Modifier.skySource(state: HazeState): Modifier =
    hazeSource(state, inputSharing = if (SkyProbe.blurShared) HazeInputSharing.Auto else HazeInputSharing.Never)
