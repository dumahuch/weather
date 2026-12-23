package io.github.dumahuch.pogodaapp.ui.map

import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.dumahuch.pogodaapp.map.FrameDiskCache
import io.github.dumahuch.pogodaapp.map.HourlyField
import io.github.dumahuch.pogodaapp.map.MapArea
import io.github.dumahuch.pogodaapp.map.MapDataException
import io.github.dumahuch.pogodaapp.map.MapTimeline
import io.github.dumahuch.pogodaapp.map.PreloadKind
import io.github.dumahuch.pogodaapp.map.PreloadTask
import io.github.dumahuch.pogodaapp.map.RainResult
import io.github.dumahuch.pogodaapp.map.RainSource
import io.github.dumahuch.pogodaapp.map.WarmQueue
import io.github.dumahuch.pogodaapp.map.WindFlow
import io.github.dumahuch.pogodaapp.map.stored
import io.github.dumahuch.pogodaapp.map.storedRadar
import io.github.dumahuch.pogodaapp.weather.ForecastException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Слой карты: облака и дождь вместе, только дождь, температура или ветер. */
enum class MapLayer { CloudsAndRain, RainOnly, Temperature, Wind }

/** Состояние кадра: грузится, показан, на это время данных нет, не удалось (нет связи или ответ испорчен). */
enum class FrameStatus { Loading, Ready, Missing, Failed }

data class MapUiState(
    val now: Instant,
    val time: Instant,
    val layer: MapLayer,
    val playing: Boolean,
    val rain: FrameStatus,
    val clouds: FrameStatus,
    /** Кадр температуры или ветра (слои «Температура» и «Ветер»). */
    val field: FrameStatus = FrameStatus.Loading,
    /** Сколько кадров выбранного слоя уже обработано заранее и сколько их всего; поровну, когда всё готово. */
    val framesDone: Int = 0,
    val framesTotal: Int = 0,
    /** Начало прогона модели, из которого взяты кадры (строка «прогноз от ...»); null, пока кадров модели не было. */
    val modelRun: Instant? = null,
)

/**
 * Картинки текущего кадра для слоёв карты; пусто, пока не загружены. Температура это заливка и числа в точках (GeoJSON),
 * ветер это заливка по силе и поле скоростей для линий по ветру.
 */
data class MapImages(
    val rain: Bitmap? = null,
    val clouds: Bitmap? = null,
    val temperature: Bitmap? = null,
    val numbers: String? = null,
    val wind: Bitmap? = null,
    val windFlow: WindFlow? = null,
)

/**
 * Карта: выбранное время и слой, загрузка кадров дождя (радар DWD, после него осадки ICON-D2 по 15 минут, где их нет,
 * ICON-EU по часам), облаков, температуры и ветра (ICON-D2, по часам), «играть».
 *
 * Кадры держатся в оперативной памяти, пока живо приложение: дождь сжатым (PNG радара или уровни модели, сжатые
 * [io.github.dumahuch.pogodaapp.map.LevelPacking], до [RAIN_CACHE] штук), облака одной непрозрачностью (байт на пиксель, до
 * [CLOUD_CACHE] часов), температура и ветер готовым кадром часа ([HourlyField], до [FIELD_CACHE] штук). Уход с вкладки
 * запас не очищает (устаревшие кадры перекачиваются сами по срокам [RainLife] и [CloudLife]). Кадры, которые уже не
 * меняются (прошедший радар и облака прошедших часов), ещё и лежат на диске в кэше приложения до 23:55
 * ([FrameDiskCache]). Кадры модели (дождь ICON-D2, облака, температура, ветер) лежат на диске по прогонам, пока прогон
 * не сменился ([io.github.dumahuch.pogodaapp.map.ModelFrameDisk]), и карта открывается с них сразу; их же заранее кладёт
 * фоновая подгрузка после каждого прогона ([MapPreloadJobs]). Цвета дождя меняет [io.github.dumahuch.pogodaapp.map.RainPalette].
 *
 * Загрузки идут одновременно, каждый кадр один раз: если он уже качается (для показа или заранее), второй спрос
 * ждёт ту же загрузку. С 0.8.151 заранее качается вся шкала ([MapTimeline.range], около четырёх с половиной часов) по
 * всем слоям одной очередью [WarmQueue]: сначала выбранный слой (рядом со шкалой, потом будущее, потом прошлое), затем
 * остальные слои. Готовый кадр шкала показывает сразу, а ещё не загруженный заказывается, когда палец остановился. При
 * выборе «Только по Wi-Fi» ([setWifiOnly]) в сети с оплатой за трафик ([metered]) заранее не качается ничего, только
 * кадр, который показан; «играть» качает свой круг всегда (его включают нарочно).
 */
class MapViewModel(
    userAgent: String,
    private val cacheRoot: File,
    modelRoot: File,
    private val metered: () -> Boolean,
) : ViewModel() {

    private val zone: ZoneId = ZoneId.systemDefault()

    private val rainLoader = rainLoader(userAgent) { message -> Log.w(TAG, message) }

    /**
     * Кадры модели (дождь ICON-D2, облака, температура, ветер) по прогонам на диске: лежат, пока прогон не сменился, и
     * через полночь тоже; ту же работу утром делает фоновая подгрузка ([MapPreloadJobs]).
     */
    private val frames = modelFrames(userAgent, modelRoot) { message -> Log.w(TAG, message) }

    /** Подгружать кадры заранее только без оплаты за трафик (настройка «Подгрузка карты»). */
    @Volatile
    private var wifiOnly = false

    private class Cached<T>(val value: T, val fetched: Instant)

    private val rainCache = lru<String, Cached<RainResult>>(RAIN_CACHE)
    private val cloudCache = lru<Instant, Cached<ByteArray?>>(CLOUD_CACHE)
    private val fieldCache = lru<Pair<HourlyField, Instant>, Cached<ByteArray?>>(FIELD_CACHE)

    /** Кадры, которые качаются сейчас; запись живёт, пока идёт загрузка. */
    private val rainLoads = HashMap<String, Deferred<RainResult>>()
    private val cloudLoads = HashMap<Instant, Deferred<ByteArray?>>()
    private val fieldLoads = HashMap<Pair<HourlyField, Instant>, Deferred<ByteArray?>>()

    /** Заранее кадры качаются по несколько сразу, чтобы не завалить сервер DWD запросами. */
    private val prefetchSlots = Semaphore(PREFETCH_PARALLEL)

    /** Кадры, которые очередь подгрузки уже обработала; для счётчика выбранного слоя. Меняется под своим замком. */
    private val settled = HashSet<PreloadTask>()

    private val _state = MutableStateFlow(initialState(Instant.now()))
    val state: StateFlow<MapUiState> = _state.asStateFlow()

    private val _images = MutableStateFlow(MapImages())
    val images: StateFlow<MapImages> = _images.asStateFlow()

    private var showJob: Job? = null
    private var playJob: Job? = null
    private var warmJob: Job? = null

    /** Показанный кадр ещё грузится: подгрузка остальных ждёт его, чтобы не делить с ним сеть (с 0.9.2). */
    private val showing = MutableStateFlow(false)

    private fun initialState(now: Instant) = MapUiState(
        now = now,
        time = MapTimeline.anchor(now),
        layer = MapLayer.CloudsAndRain,
        playing = false,
        rain = FrameStatus.Loading,
        clouds = FrameStatus.Loading,
    )

    /** Карту открыли: если время стояло на «сейчас», оно сдвигается на новое «сейчас». */
    fun onShown() {
        viewModelScope.launch(Dispatchers.IO) {
            FrameDiskCache.purgeOtherDays(cacheRoot, LocalDate.now(zone))
            frames.tidy(Instant.now())
        }
        val now = Instant.now()
        val old = _state.value
        val time = if (old.time == MapTimeline.anchor(old.now)) MapTimeline.anchor(now) else old.time
        val snapped = MapTimeline.snap(time, now)
        _state.update { it.copy(now = now, time = snapped) }
        show()
        warmUp(reset = true)
    }

    /** Настройка «Подгрузка карты»: заранее только по Wi-Fi или всегда. Действует со следующей подгрузки. */
    fun setWifiOnly(value: Boolean) {
        wifiOnly = value
    }

    private fun mayPrefetch(): Boolean = !wifiOnly || !metered()

    /** Карту закрыли: анимация и подгрузка останавливаются, запас кадров в памяти остаётся. */
    fun onHidden() {
        stopPlaying()
        showJob?.cancel()
        showing.value = false
        stopWarming()
    }

    /**
     * Время со шкалы, пока палец ведёт её: ставится ближайшее допустимое. Готовый в памяти кадр показывается сразу
     * (с малой выдержкой [CACHED_SETTLE_MS], чтобы не разбирать картинку на каждый пиксель сдвига), ещё не
     * загруженный заказывается, когда палец постоял [SCRUB_SETTLE_MS] (или сразу после [scrubEnd]).
     */
    fun scrubTo(time: Instant) {
        stopPlaying()
        val s = _state.value
        val snapped = MapTimeline.snap(time, s.now)
        if (snapped == s.time) return
        _state.update { it.copy(time = snapped) }
        show(if (isCached(snapped, s)) CACHED_SETTLE_MS else SCRUB_SETTLE_MS)
    }

    /** Палец оторвали от шкалы (или нажали на неё): кадр на выбранное время заказывается сразу. */
    fun scrubEnd() = show()

    fun selectLayer(layer: MapLayer) {
        val wasPlaying = playJob?.isActive == true
        if (wasPlaying) stopPlaying()
        _state.update { it.copy(layer = layer) }
        show()
        warmUp()
        // Круг кадров зависит от слоя (температура и ветер по часам): игра начинается заново с новым кругом.
        if (wasPlaying) togglePlay()
    }

    fun togglePlay() {
        if (playJob?.isActive == true) {
            stopPlaying()
            return
        }
        val s = _state.value
        val frames = MapTimeline.playFrames(s.now, hourly = s.layer.field() != null)
        if (frames.isEmpty()) return
        _state.update { it.copy(playing = true) }
        showJob?.cancel()
        showing.value = false
        stopWarming()
        playJob = viewModelScope.launch {
            val first = frames.indexOfFirst { !it.isBefore(s.time) }.coerceAtLeast(0)
            // Остальные кадры круга качаются заранее, по несколько сразу и в порядке показа: на экран кадр идёт из памяти.
            for (step in 1 until frames.size) {
                val frame = frames[(first + step) % frames.size]
                launch { prefetchFrame(frame, s.now) }
            }
            var index = first
            while (isActive) {
                val time = frames[index]
                _state.update { it.copy(time = time) }
                withTimeoutOrNull(FRAME_WAIT_MS) { render(time) }
                delay(FRAME_MS)
                index = (index + 1) % frames.size
            }
        }
    }

    /** Останавливает «играть»; подгрузка, которую анимация остановила, продолжается. */
    private fun stopPlaying() {
        val wasPlaying = playJob != null
        playJob?.cancel()
        playJob = null
        if (_state.value.playing) _state.update { it.copy(playing = false) }
        if (wasPlaying) warmUp()
    }

    /**
     * Подгружает в память всю шкалу по всем слоям одной очередью ([WarmQueue]); порядок задаёт
     * [MapTimeline.nextToWarm] и пересчитывается при каждом выборе: выбранный слой раньше остальных, в нём кадры рядом
     * со шкалой, потом будущее, потом прошлое. Очередь идёт за пальцем и за сменой слоя (при смене слоя запускается
     * заново: уже загруженное проходит мгновенно). Кадр, который не загрузился (нет связи, DWD не ответил), пробуется
     * ещё раз после пауз [WarmRetries], остальные не ждут; после всех повторов счётчик на экране прячется, а кадр
     * закажет показ, когда до него дойдёт шкала. [reset] начинает счёт заново (карту открыли, время сдвинулось).
     */
    private fun warmUp(reset: Boolean = false) {
        warmJob?.cancel()
        if (!mayPrefetch()) {
            stopWarming()
            return
        }
        if (reset) synchronized(settled) { settled.clear() }
        val now = _state.value.now
        val all = MapTimeline.pieces(PreloadKind.entries.toSet(), now)
        publishProgress()
        warmJob = viewModelScope.launch {
            withTimeoutOrNull(SHOWN_FIRST_MS) { showing.first { !it } }
            val failed = warmQueue(now).run(synchronized(settled) { all.filter { it !in settled } })
            if (failed.isNotEmpty()) {
                Log.w(TAG, "Подгрузка карты: не загрузились ${failed.size} кадров")
                _state.update { it.copy(framesTotal = it.framesDone) }
            }
        }
    }

    private fun warmQueue(now: Instant) = WarmQueue<PreloadTask>(
        parallel = PREFETCH_PARALLEL,
        pauses = WarmRetries,
        next = { pending -> MapTimeline.nextToWarm(pending, { kindRank(it) }, _state.value.time, now) },
        allowed = { mayPrefetch() },
        load = { task -> prefetch(task, now) },
        settled = { task ->
            synchronized(settled) { settled += task }
            publishProgress()
        },
        log = { Log.w(TAG, it) },
    )

    /** Очерёдность вида кадров: 0 у выбранного слоя, у остальных по порядку слоёв. */
    private fun kindRank(kind: PreloadKind): Int {
        if (kind in _state.value.layer.kinds()) return 0
        return 1 + MapLayer.entries.indexOfFirst { kind in it.kinds() }
    }

    /** Счётчик выбранного слоя и прогон модели на экране. */
    private fun publishProgress() {
        val s = _state.value
        val needed = MapTimeline.pieces(s.layer.kinds(), s.now)
        val done = synchronized(settled) { needed.count { it in settled } }
        _state.update { it.copy(framesDone = done, framesTotal = needed.size, modelRun = frames.usedRun) }
    }

    /** Подгрузка остановлена (карту закрыли, пошла анимация): счётчик кадров на экране не нужен. */
    private fun stopWarming() {
        warmJob?.cancel()
        warmJob = null
        _state.update { it.copy(framesDone = 0, framesTotal = 0) }
    }

    /** Кадр на [time] целиком в памяти (дождь и, если слой с облаками, облака; для температуры и ветра свой кадр) и ещё свежий. */
    private fun isCached(time: Instant, s: MapUiState): Boolean = when (val field = s.layer.field()) {
        null -> cachedRain(time, s.now) != null && (s.layer != MapLayer.CloudsAndRain || cachedClouds(time) != null)
        else -> cachedField(field, MapTimeline.cloudHour(time)) != null
    }

    /** Часовое поле слоя; null у слоёв дождя и облаков. */
    private fun MapLayer.field(): HourlyField? = when (this) {
        MapLayer.Temperature -> HourlyField.Temperature
        MapLayer.Wind -> HourlyField.Wind
        else -> null
    }

    /** Касание строки «не ответил»: тот же кадр запрашивается заново (неудачи в запас не кладутся). */
    fun retry() = show()

    /**
     * Показывает кадр на выбранное время. Не загрузился (нет связи, DWD не ответил): пробует снова через
     * [ShowRetries], дальше раз в минуту, пока карта открыта и время то же (с 0.8.150; раньше карта оставалась пустой,
     * пока человек не нажмёт на строку состояния).
     */
    private fun show(settleMs: Long = 0) {
        showJob?.cancel()
        showing.value = true
        showJob = viewModelScope.launch {
            if (settleMs > 0) delay(settleMs)
            val time = _state.value.time
            var attempt = 0
            while (true) {
                render(time)
                showing.value = false
                publishRun()
                if (!shownFailed() || _state.value.time != time) break
                delay(ShowRetries[minOf(attempt, ShowRetries.lastIndex)].toMillis())
                attempt++
                if (_state.value.time != time) break
            }
        }
    }

    /** Прогон модели на экране: после показа кадра он мог смениться. */
    private fun publishRun() {
        val run = frames.usedRun
        _state.update { if (it.modelRun == run) it else it.copy(modelRun = run) }
    }

    /** Хоть один слой показанного кадра не загрузился. */
    private fun shownFailed(): Boolean {
        val s = _state.value
        return when {
            s.layer.field() != null -> s.field == FrameStatus.Failed
            s.layer == MapLayer.CloudsAndRain -> s.rain == FrameStatus.Failed || s.clouds == FrameStatus.Failed
            else -> s.rain == FrameStatus.Failed
        }
    }

    /**
     * Загружает и показывает кадр на [time]. Дождь и облака показываются каждый, как только готов, прежние картинки
     * остаются на экране, пока новые не пришли; кадр, на который время уже ушло, не показывается.
     */
    private suspend fun render(time: Instant) {
        val s = _state.value
        val field = s.layer.field()
        if (field != null) {
            _state.update { it.copy(field = FrameStatus.Loading) }
            showField(field, time, s.now)
            return
        }
        val withClouds = s.layer == MapLayer.CloudsAndRain
        _state.update { it.copy(rain = FrameStatus.Loading, clouds = if (withClouds) FrameStatus.Loading else it.clouds) }
        if (!withClouds) _images.update { it.copy(clouds = null) }
        coroutineScope {
            launch { showRain(time, s.now) }
            if (withClouds) launch { showClouds(time, s.now) }
        }
    }

    /** Кадр прежнего прогона с диска ([ModelFrames.earlier]), пока новый спрашивают у сервера; null, если в памяти уже есть свежий. */
    private suspend fun earlier(kind: PreloadKind, time: Instant, now: Instant, cached: Boolean): ByteArray? =
        if (cached) null else withContext(Dispatchers.IO) { frames.earlier(kind, time, now) }

    private suspend fun showRain(time: Instant, now: Instant) {
        if (!MapTimeline.fromRadar(time, now)) {
            earlier(PreloadKind.Rain, time, now, cachedRain(time, now) != null)?.let { packed ->
                val bitmap = withContext(Dispatchers.Default) { MapBitmaps.levels(packed) }
                if (_state.value.time == time) _images.update { it.copy(rain = bitmap) }
            }
        }
        val frame = rainImage(time, now)
        if (_state.value.time != time) return
        _images.update { it.copy(rain = frame.bitmap) }
        _state.update { it.copy(rain = frame.status) }
    }

    private suspend fun showClouds(time: Instant, now: Instant) {
        earlier(PreloadKind.Clouds, MapTimeline.cloudHour(time), now, cachedClouds(time) != null)?.let { alpha ->
            val bitmap = withContext(Dispatchers.Default) { MapBitmaps.clouds(alpha) }
            if (_state.value.time == time) _images.update { it.copy(clouds = bitmap) }
        }
        val (status, bitmap) = cloudImage(time, now)
        if (_state.value.time != time) return
        _images.update { it.copy(clouds = bitmap) }
        _state.update { it.copy(clouds = status) }
    }

    /**
     * Загружает и показывает кадр температуры или ветра на [time]. Прежний кадр остаётся на экране, пока новый не
     * пришёл; нет кадра на это время или он не загрузился: слой очищается и строка состояния говорит почему.
     */
    private suspend fun showField(field: HourlyField, time: Instant, now: Instant) {
        val hour = MapTimeline.cloudHour(time)
        val kind = if (field == HourlyField.Temperature) PreloadKind.Temperature else PreloadKind.Wind
        earlier(kind, hour, now, cachedField(field, hour) != null)?.let { showFieldImages(field, time, it) }
        val (status, frame) = try {
            val loaded = fieldFrame(field, time, now)
            (if (loaded == null) FrameStatus.Missing else FrameStatus.Ready) to loaded
        } catch (e: Exception) {
            if (!e.isLoadFailure()) throw e
            Log.w(TAG, "${field.diskPrefix} на карте: ${e.message}")
            FrameStatus.Failed to null
        }
        if (showFieldImages(field, time, frame)) _state.update { it.copy(field = status) }
    }

    /** Ставит на карту картинки кадра [frame] (null: слой пуст); ложь, если время или слой уже другие. */
    private suspend fun showFieldImages(field: HourlyField, time: Instant, frame: ByteArray?): Boolean {
        val shown = if (frame == null) MapImages() else withContext(Dispatchers.Default) { MapBitmaps.fieldImages(field, frame) }
        if (_state.value.time != time || _state.value.layer.field() != field) return false
        _images.update {
            when (field) {
                HourlyField.Temperature -> it.copy(temperature = shown.temperature, numbers = shown.numbers)
                HourlyField.Wind -> it.copy(wind = shown.wind, windFlow = shown.windFlow)
            }
        }
        return true
    }

    /**
     * Заранее кладёт кадр в запас; истина, если он загрузился (данных на это время нет тоже успех). Ошибка загрузки
     * здесь не роняет ничего: кадр повторит очередь или спросят ещё раз при показе. Что не похоже на сбой загрузки,
     * уходит исключением в очередь, она ловит его на этом кадре.
     */
    private suspend fun prefetch(task: PreloadTask, now: Instant): Boolean = prefetchSlots.withPermit {
        quietly {
            when (task.kind) {
                PreloadKind.Rain -> rainResult(task.time, now)
                PreloadKind.Clouds -> cloudPixels(task.time, now)
                PreloadKind.Temperature -> fieldFrame(HourlyField.Temperature, task.time, now)
                PreloadKind.Wind -> fieldFrame(HourlyField.Wind, task.time, now)
            }
        }
    }

    /** Все кадры, из которых выбранный слой собирает время [time] («играть»). */
    private suspend fun prefetchFrame(time: Instant, now: Instant): Boolean =
        MapTimeline.piecesAt(_state.value.layer.kinds(), time, now).map { prefetch(it, now) }.all { it }

    private suspend fun quietly(block: suspend () -> Unit): Boolean = try {
        block()
        true
    } catch (e: Exception) {
        if (!e.isLoadFailure()) throw e
        false
    }

    private class RainFrame(val status: FrameStatus, val bitmap: Bitmap?)

    private suspend fun rainImage(time: Instant, now: Instant): RainFrame = try {
        when (val result = rainResult(time, now)) {
            RainResult.Missing -> RainFrame(FrameStatus.Missing, null)
            is RainResult.Image -> {
                val source = if (MapTimeline.fromRadar(time, now)) RainSource.Radar else RainSource.Model
                withContext(Dispatchers.Default) { MapBitmaps.decodeRain(result.png, source) }
                    ?.let { RainFrame(FrameStatus.Ready, it) }
                    ?: RainFrame(FrameStatus.Failed, null)
            }
            is RainResult.Radar -> withContext(Dispatchers.Default) { MapBitmaps.radar(result.file) }
                ?.let { RainFrame(FrameStatus.Ready, it) }
                ?: RainFrame(FrameStatus.Failed, null)
            is RainResult.Levels -> withContext(Dispatchers.Default) { MapBitmaps.levels(result.packed) }
                ?.let { RainFrame(FrameStatus.Ready, it) }
                ?: RainFrame(FrameStatus.Failed, null)
        }
    } catch (e: Exception) {
        if (!e.isLoadFailure()) throw e
        Log.w(TAG, "Дождь на карте: ${e.message}")
        RainFrame(FrameStatus.Failed, null)
    }

    private suspend fun cloudImage(time: Instant, now: Instant): Pair<FrameStatus, Bitmap?> = try {
        val alpha = cloudPixels(time, now)
        if (alpha == null) {
            FrameStatus.Missing to null
        } else {
            FrameStatus.Ready to withContext(Dispatchers.Default) { MapBitmaps.clouds(alpha) }
        }
    } catch (e: Exception) {
        if (!e.isLoadFailure()) throw e
        Log.w(TAG, "Облака на карте: ${e.message}")
        FrameStatus.Failed to null
    }

    private fun cachedRain(time: Instant, now: Instant): Cached<RainResult>? {
        val (key, frame) = rainKey(time, now)
        val cached = synchronized(rainCache) { rainCache[key] } ?: return null
        val life = if (MapTimeline.fromRadar(time, now)) RainLife else ModelLife
        return cached.takeIf { fresh(it.fetched, Instant.now(), frame, now, life) }
    }

    private fun cachedClouds(time: Instant): Cached<ByteArray?>? {
        val cached = synchronized(cloudCache) { cloudCache[MapTimeline.cloudHour(time)] } ?: return null
        return cached.takeIf { Duration.between(it.fetched, Instant.now()) < lifeOf(it.value) }
    }

    /**
     * Ключ кадра дождя и его время; радар и модель могут дать кадр на одно и то же время, ключ различает источник.
     * Кадр модели свой на каждые 15 минут (ICON-D2); если на это время есть только ICON-EU, у четырёх четвертей часа
     * одна картинка, но её запрашивает один раз сам [RainLoader].
     */
    private fun rainKey(time: Instant, now: Instant): Pair<String, Instant> {
        val radar = MapTimeline.fromRadar(time, now)
        val frame = if (radar) MapTimeline.radarFrame(time) else time
        return (if (radar) "radar " else "model ") + frame to frame
    }

    private suspend fun rainResult(time: Instant, now: Instant): RainResult {
        cachedRain(time, now)?.let { return it.value }
        val key = rainKey(time, now).first
        return sharedLoad(rainLoads, key) {
            val name = rainDiskName(time, now)
            val disk = todayDisk(now)
            val result = name?.let { disk.readRain(it) }?.let { storedRadar(it) }
                ?: modelRain(time, now)?.let { RainResult.Levels(it) }
                ?: rainLoader.load(time, now, whole = mayPrefetch() || playJob != null).also { loaded ->
                    if (name != null) loaded.stored()?.let { disk.writeRain(name, it) }
                }
            synchronized(rainCache) { rainCache[key] = Cached(result, Instant.now()) }
            result
        }.await()
    }

    /** Дождь ICON-D2 на 15-минутный кадр после радара (сжатые уровни); null на радаре, без ICON-D2 и при испорченном файле. */
    private fun modelRain(time: Instant, now: Instant): ByteArray? =
        if (MapTimeline.fromRadar(time, now)) null else frames.rain(time, now)

    /** Папка кадров на диске для суток, в которые попадает [now]. */
    private fun todayDisk(now: Instant): FrameDiskCache =
        FrameDiskCache(FrameDiskCache.dayDir(cacheRoot, LocalDate.ofInstant(now, zone)))

    /**
     * Имя файла на диске для кадра дождя на [time], если он уже не меняется и относится к сегодняшним суткам
     * (прошедший кадр радара, старше [SettledAfter]); иначе null.
     */
    private fun rainDiskName(time: Instant, now: Instant): String? {
        if (!MapTimeline.fromRadar(time, now)) return null
        val frame = MapTimeline.radarFrame(time)
        val today = startOfDay(now)
        return if (frame.isBefore(now.minus(SettledAfter)) && !frame.isBefore(today)) FrameDiskCache.rainName(frame) else null
    }

    /** Облачность часа как непрозрачность пикселей ([CloudRaster.alphaOnly]); null, если на этот час данных нет. */
    private suspend fun cloudPixels(time: Instant, now: Instant): ByteArray? {
        cachedClouds(time)?.let { return it.value }
        val hour = MapTimeline.cloudHour(time)
        return sharedLoad(cloudLoads, hour) {
            val disk = if (cloudSettled(hour, now)) todayDisk(now) else null
            val alpha = disk?.readClouds(hour, cloudPixelCount)
                ?: frames.clouds(hour, now, keep = disk == null)?.also { disk?.writeClouds(hour, it) }
            synchronized(cloudCache) { cloudCache[hour] = Cached(alpha, Instant.now()) }
            alpha
        }.await()
    }

    private fun cachedField(field: HourlyField, hour: Instant): Cached<ByteArray?>? {
        val cached = synchronized(fieldCache) { fieldCache[field to hour] } ?: return null
        return cached.takeIf { Duration.between(it.fetched, Instant.now()) < lifeOf(it.value) }
    }

    /** Сколько держать кадр часа: «данных нет» недолго ([MissingLife]), час мог как раз выложиться. */
    private fun lifeOf(frame: ByteArray?): Duration = if (frame == null) MissingLife else CloudLife

    /**
     * Готовый кадр часа [hour] температуры или ветра ([TemperatureField.encode], [WindField.encode]); null, если на этот
     * час данных нет. Прошедшие часы сегодняшних суток лежат ещё и на диске.
     */
    private suspend fun fieldFrame(field: HourlyField, time: Instant, now: Instant): ByteArray? {
        val hour = MapTimeline.cloudHour(time)
        cachedField(field, hour)?.let { return it.value }
        val key = field to hour
        return sharedLoad(fieldLoads, key) {
            val disk = if (cloudSettled(hour, now)) todayDisk(now) else null
            val frame = disk?.readField(field, hour)
                ?: frames.field(field, hour, now, keep = disk == null)?.also { disk?.writeField(field, hour, it) }
            synchronized(fieldCache) { fieldCache[key] = Cached(frame, Instant.now()) }
            frame
        }.await()
    }

    /** Час облаков уже прошёл (с запасом) и относится к сегодняшним суткам: его данные больше не меняются. */
    private fun cloudSettled(hour: Instant, now: Instant): Boolean =
        hour.isBefore(MapTimeline.anchor(now).minus(CloudSettledAfter)) &&
            !hour.isBefore(startOfDay(now))

    /**
     * Загрузка кадра [key] идёт на своём потоке и не зависит от того, кто её ждёт: если ждущего отменили (палец ушёл
     * дальше, «играть» остановили), загрузка дойдёт до конца и кадр попадёт в запас. Второй спрос того же кадра
     * ждёт ту же загрузку.
     */
    private fun <K, V> sharedLoad(loads: MutableMap<K, Deferred<V>>, key: K, block: () -> V): Deferred<V> =
        synchronized(loads) {
            loads[key] ?: viewModelScope.async(Dispatchers.IO) {
                try {
                    block()
                } finally {
                    synchronized(loads) { loads.remove(key) }
                }
            }.also { loads[key] = it }
        }

    /** Прошедшие кадры радара не меняются; недавние и будущие (прогноз) обновляются, когда им исполнится [life]. */
    private fun fresh(fetched: Instant, at: Instant, frame: Instant, now: Instant, life: Duration): Boolean =
        frame.isBefore(now.minus(SettledAfter)) || Duration.between(fetched, at) < life

    private val cloudPixelCount = frames.cloudLength

    /** Начало местных суток, в которые попадает [now]. */
    private fun startOfDay(now: Instant): Instant = LocalDate.ofInstant(now, zone).atStartOfDay(zone).toInstant()

    /** Какие виды кадров нужны слою. */
    private fun MapLayer.kinds(): Set<PreloadKind> = when (this) {
        MapLayer.CloudsAndRain -> setOf(PreloadKind.Rain, PreloadKind.Clouds)
        MapLayer.RainOnly -> setOf(PreloadKind.Rain)
        MapLayer.Temperature -> setOf(PreloadKind.Temperature)
        MapLayer.Wind -> setOf(PreloadKind.Wind)
    }

    private fun Exception.isLoadFailure(): Boolean =
        this is ForecastException || this is MapDataException || this is IOException || this is IllegalArgumentException

    companion object {
        private const val TAG = "PogodaMap"
        private const val RAIN_CACHE = 120
        private const val CLOUD_CACHE = 12

        /** Часов температуры и ветра в памяти вместе: до 12 часов каждого поля. */
        private const val FIELD_CACHE = 24
        private const val PREFETCH_PARALLEL = 6

        /** Сколько подгрузка остальных кадров ждёт показанный; медленный ответ не должен остановить её совсем. */
        private const val SHOWN_FIRST_MS = 10_000L
        private const val SCRUB_SETTLE_MS = 250L
        private const val CACHED_SETTLE_MS = 40L
        private const val FRAME_MS = 650L
        private const val FRAME_WAIT_MS = 6_000L
        private val RainLife: Duration = Duration.ofMinutes(5)

        /** Прогон модели меняется раз в три часа, список папки держится 10 минут. */
        private val ModelLife: Duration = Duration.ofMinutes(10)
        private val CloudLife: Duration = Duration.ofMinutes(30)

        /** «Данных на этот час нет» держится столько же, сколько список папки DWD (до 0.8.150 было 30 минут). */
        private val MissingLife: Duration = Duration.ofMinutes(10)

        /** Паузы перед повторами подгрузки не загрузившихся кадров. */
        private val WarmRetries: List<Duration> = listOf(Duration.ofSeconds(10), Duration.ofSeconds(45), Duration.ofMinutes(2))

        /** Паузы перед повторами показанного кадра; после последней повтор раз в минуту. */
        private val ShowRetries: List<Duration> =
            listOf(Duration.ofSeconds(5), Duration.ofSeconds(15), Duration.ofSeconds(30), Duration.ofMinutes(1))
        private val SettledAfter: Duration = Duration.ofMinutes(15)
        private val CloudSettledAfter: Duration = Duration.ofHours(1)

        private fun <K, V> lru(size: Int): LinkedHashMap<K, V> = object : LinkedHashMap<K, V>(size, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean = this.size > size
        }
    }
}
