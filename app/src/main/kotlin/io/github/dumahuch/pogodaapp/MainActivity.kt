package io.github.dumahuch.pogodaapp

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.WindowInsetsController
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.dumahuch.pogodaapp.data.BrightSkyAlertsClient
import io.github.dumahuch.pogodaapp.data.DwdPollenClient
import io.github.dumahuch.pogodaapp.data.ForecastCache
import io.github.dumahuch.pogodaapp.data.OpenMeteoAirQualityClient
import io.github.dumahuch.pogodaapp.data.OpenMeteoClient
import io.github.dumahuch.pogodaapp.data.OpenMeteoGeocodingClient
import io.github.dumahuch.pogodaapp.data.OpenMeteoPollenClient
import io.github.dumahuch.pogodaapp.home.HomeUiState
import io.github.dumahuch.pogodaapp.home.HomeViewModel
import io.github.dumahuch.pogodaapp.home.PollenStatus
import io.github.dumahuch.pogodaapp.location.AndroidPlaceNamer
import io.github.dumahuch.pogodaapp.location.AssetPollenRegionLocator
import io.github.dumahuch.pogodaapp.location.LocalizedPlaceNamer
import io.github.dumahuch.pogodaapp.location.Locations
import io.github.dumahuch.pogodaapp.location.PreciseLocationPrompt
import io.github.dumahuch.pogodaapp.notify.AlertNotifier
import io.github.dumahuch.pogodaapp.notify.AlertRequest
import io.github.dumahuch.pogodaapp.notify.NotificationSwitches
import io.github.dumahuch.pogodaapp.places.FilePinnedPlacesStorage
import io.github.dumahuch.pogodaapp.places.PinResult
import io.github.dumahuch.pogodaapp.places.PinnedForecastCaches
import io.github.dumahuch.pogodaapp.settings.AppSettings
import io.github.dumahuch.pogodaapp.settings.PreferencesSettingsStorage
import io.github.dumahuch.pogodaapp.tour.Greeter
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.LocalScreenClock
import io.github.dumahuch.pogodaapp.ui.PogodaApp
import io.github.dumahuch.pogodaapp.ui.PogodaTheme
import io.github.dumahuch.pogodaapp.ui.SplashThemes
import io.github.dumahuch.pogodaapp.ui.crash.CrashPrompt
import io.github.dumahuch.pogodaapp.ui.home.HomeActions
import io.github.dumahuch.pogodaapp.ui.home.LocalHeroConditionOverride
import io.github.dumahuch.pogodaapp.ui.home.LocalHeroDrizzleOverride
import io.github.dumahuch.pogodaapp.ui.home.LocalHeroSolarHourOverride
import io.github.dumahuch.pogodaapp.ui.home.LocalHeroWetOverride
import io.github.dumahuch.pogodaapp.ui.home.LocalHeroWindOverride
import io.github.dumahuch.pogodaapp.ui.home.LocalWeatherIconStyle
import io.github.dumahuch.pogodaapp.ui.map.MapPreloadJobs
import io.github.dumahuch.pogodaapp.ui.places.PlacesActions
import io.github.dumahuch.pogodaapp.ui.places.PlacesUiState
import io.github.dumahuch.pogodaapp.ui.rememberScreenClock
import io.github.dumahuch.pogodaapp.ui.settings.UpdateActions
import io.github.dumahuch.pogodaapp.ui.settings.VersionEntry
import io.github.dumahuch.pogodaapp.ui.sky.NowStore
import io.github.dumahuch.pogodaapp.ui.sky.PollenCheck
import io.github.dumahuch.pogodaapp.ui.sky.SAMPLE_ALERTS
import io.github.dumahuch.pogodaapp.ui.sky.SkyCheckModel
import io.github.dumahuch.pogodaapp.ui.sky.SkyCheckPanel
import io.github.dumahuch.pogodaapp.ui.sky.SkyDiagnostics
import io.github.dumahuch.pogodaapp.ui.sky.SkyHost
import io.github.dumahuch.pogodaapp.ui.sky.TapSequence
import io.github.dumahuch.pogodaapp.ui.sky.sampleAlerts
import io.github.dumahuch.pogodaapp.ui.sky.samplePollen
import io.github.dumahuch.pogodaapp.ui.sky.skyInput
import io.github.dumahuch.pogodaapp.ui.tour.LocalTour
import io.github.dumahuch.pogodaapp.ui.tour.LocalTourAnchors
import io.github.dumahuch.pogodaapp.ui.tour.TourAnchors
import io.github.dumahuch.pogodaapp.ui.tour.TourLayer
import io.github.dumahuch.pogodaapp.ui.tour.TourModel
import io.github.dumahuch.pogodaapp.update.UpdateCenter
import io.github.dumahuch.pogodaapp.update.UpdateInstaller
import io.github.dumahuch.pogodaapp.update.UpdateJobs
import io.github.dumahuch.pogodaapp.widget.CoverWidgetProvider
import io.github.dumahuch.pogodaapp.widget.WidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException
import java.io.File
import java.time.Instant
import java.time.LocalDate

class MainActivity : ComponentActivity() {

    private val viewModel: HomeViewModel by viewModels {
        viewModelFactory {
            initializer {
                val context = applicationContext
                HomeViewModel(
                    locations = Locations.create(context),
                    namer = placeNamer(context),
                    source = OpenMeteoClient(userAgent = "PogodaApp/${AppVersion.read(context).name}"),
                    cache = ForecastCache(File(context.filesDir, ForecastCache.CURRENT_PLACE_FILE)),
                    air = OpenMeteoAirQualityClient(userAgent = "PogodaApp/${AppVersion.read(context).name}"),
                    pollenSource = DwdPollenClient(userAgent = "PogodaApp/${AppVersion.read(context).name}"),
                    pollenRegions = AssetPollenRegionLocator(context),
                    europePollen = OpenMeteoPollenClient(userAgent = "PogodaApp/${AppVersion.read(context).name}"),
                    observer = NowStore.client(context),
                    savedObservation = { NowStore(context).load() },
                    keepObservation = { NowStore(context).keep(it) },
                    alerts = BrightSkyAlertsClient(userAgent = "PogodaApp/${AppVersion.read(context).name}"),
                    pinnedStorage = FilePinnedPlacesStorage(File(context.filesDir, "pinned_places.json")),
                    pinnedCaches = PinnedForecastCaches(context.filesDir),
                    geocoding = OpenMeteoGeocodingClient(userAgent = "PogodaApp/${AppVersion.read(context).name}"),
                    language = { searchLanguage(context) },
                )
            }
        }
    }

    /** Экран проверки неба: открыт ли и что подставлено вместо настоящих времени и погоды. */
    private val skyCheck: SkyCheckModel by viewModels()

    /** Знакомство с приложением и «Что нового». */
    private val tour: TourModel by viewModels {
        viewModelFactory {
            initializer {
                val info = packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
                TourModel(Greeter(PreferencesSettingsStorage(applicationContext), info.longVersionCode, updated = info.lastUpdateTime > info.firstInstallTime))
            }
        }
    }

    /** Настройки приложения (тень карточек); выбор хранится в папке приложения. */
    private val settings: AppSettings by lazy { AppSettings(PreferencesSettingsStorage(applicationContext)) }

    /** Выключатели уведомления о погоде (0.7.0); создаются в onCreate: им нужен запрос разрешения от окна. */
    private lateinit var notificationSwitches: NotificationSwitches

    /** Предупреждение из нажатого уведомления: его откроет «Главная», когда предупреждения для места загрузятся. */
    private var alertRequest by mutableStateOf<AlertRequest?>(null)

    /** Нажали уведомление «Доступна версия»: открыть раздел «Обновления». */
    private var updateRequest by mutableStateOf(false)

    private val updates: UpdateCenter by lazy { UpdateCenter.get(applicationContext) }
    private val updateInstaller: UpdateInstaller by lazy { UpdateInstaller(this) }

    /** Истина, если система больше не покажет окно запроса (отказ с «не спрашивать»). */
    private var permanentlyDenied by mutableStateOf(false)
    private var notificationsBlocked by mutableStateOf(false)

    /** Что сделать, когда место закреплено после запроса доступа из экрана мест (кнопка «Определить место»). */
    private var afterLocatePermission: (() -> Unit)? = null

    private val locatePermissionRequest = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        // Отказ тоже идёт дальше: определение места тогда не удастся и экран покажет сообщение об этом.
        val done = afterLocatePermission
        afterLocatePermission = null
        if (done != null) pinCurrentLocation(done)
    }

    private val permissionRequest = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        // Точное разрешение выдаётся только вместе с приблизительным, поэтому «доступ есть» это приблизительное.
        val granted = result[LOCATION_PERMISSION] == true || hasLocationPermission()
        permanentlyDenied = !granted && !shouldShowRequestPermissionRationale(LOCATION_PERMISSION)
        viewModel.retry(permissionGranted = granted)
        // Дальше, когда окно места закрыто, один раз просим разрешение на уведомления (все выключатели включены по умолчанию).
        notificationSwitches.askPermissionOnFirstRun()
    }

    /** Окно «Точное / Приблизительное» один раз для тех, у кого уже выдано приблизительное (решение Димы 07.11.2026). */
    private val precisePrompt: PreciseLocationPrompt by lazy {
        PreciseLocationPrompt(PreferencesSettingsStorage(applicationContext))
    }

    private val upgradeRequest = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        // Что человек выбрал, то и принимается; место перечитывается в любом случае.
        viewModel.retry(permissionGranted = hasLocationPermission())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Начальный вид панелей: прозрачные, значки тёмные (фон светлый). Дальше цвет значков следует за небом.
        val transparentLight = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = transparentLight, navigationBarStyle = transparentLight)

        notificationSwitches = NotificationSwitches(this, settings)
        notificationSwitches.onAppStarted()
        // Фоновая подгрузка карты ставится при каждом запуске (если уже стоит, ничего не меняется); сбой тут не должен мешать запуску.
        try {
            MapPreloadJobs.sync(applicationContext)
        } catch (e: RuntimeException) {
            Log.w("PogodaApp", "Подгрузка карты не поставлена", e)
        }
        // Проверка обновления раз в сутки ставится при каждом запуске (если уже стоит, ничего не меняется).
        try {
            UpdateJobs.sync(applicationContext, updates.state.value.auto)
        } catch (e: RuntimeException) {
            Log.w("PogodaApp", "Проверка обновления не поставлена", e)
        }
        CoverWidgetProvider.enableOnSamsung(applicationContext)
        if (hasLocationPermission()) notificationSwitches.askPermissionOnFirstRun()
        // После пересоздания окна намерение то же самое: предупреждение уже было открыто.
        if (savedInstanceState == null) {
            takeAlertRequest(intent)
            takeUpdateRequest(intent)
        }
        val updateActions = UpdateActions(
            onAuto = updates::setAuto,
            onCheck = updates::checkNow,
            onInstall = { updates.install(updateInstaller) },
        )

        val version = AppVersion.read(this)
        val versionLabel = getString(R.string.version_footer, version.name, version.code)
        val actions = HomeActions(
            onAllow = {
                precisePrompt.markAsked()
                permissionRequest.launch(LOCATION_PERMISSIONS)
            },
            onOpenSettings = ::openAppSettings,
            onRetry = { viewModel.retry(permissionGranted = hasLocationPermission()) },
            onRefresh = {
                // Строка в журнале нужна проверке на эмуляторе: по ней видно, что протягивание сработало.
                Log.i(REFRESH_LOG_TAG, "обновление протягиванием")
                viewModel.refresh(permissionGranted = hasLocationPermission())
            },
        )
        val placesActions = PlacesActions(
            onSelect = { choice -> viewModel.select(choice, permissionGranted = hasLocationPermission()) },
            onUnpin = { id -> viewModel.unpin(id, permissionGranted = hasLocationPermission()) },
            onQuery = viewModel.search::onQuery,
            onPick = viewModel::preview,
            onPinPreview = viewModel::pinPreview,
            onLocate = { done ->
                if (hasLocationPermission()) {
                    pinCurrentLocation(done)
                } else {
                    afterLocatePermission = done
                    precisePrompt.markAsked()
                    locatePermissionRequest.launch(LOCATION_PERMISSIONS)
                }
            },
            onLeave = {
                viewModel.search.clear()
                viewModel.dismissMessage()
            },
        )
        // Прогноз и лента идут за часами, пока приложение на виду; возвращение на экран обрабатывает onResume.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    delay(MINUTE_MILLIS)
                    viewModel.onMinute(permissionGranted = hasLocationPermission())
                }
            }
        }
        setContent {
            PogodaTheme {
                val screenClock = rememberScreenClock()
                val realState by viewModel.state.collectAsStateWithLifecycle()
                val pollenSample by skyCheck.pollenSample.collectAsStateWithLifecycle()
                val alertSample by skyCheck.alertSample.collectAsStateWithLifecycle()
                // Экран проверки может подставить пример пыльцы и учебные предупреждения; всё остальное приложение видит
                // это как настоящие данные.
                val alertsSample = remember(alertSample) { if (alertSample > 0) sampleAlerts(alertSample, Instant.now()) else null }
                val content = realState as? HomeUiState.Content
                val state = if (content != null && (pollenSample || alertsSample != null)) {
                    content.copy(
                        pollen = if (pollenSample) samplePollen(LocalDate.now(content.forecast.zone)) else content.pollen,
                        pollenStatus = if (pollenSample) PollenStatus.Loaded else content.pollenStatus,
                        alerts = alertsSample ?: content.alerts,
                    )
                } else {
                    realState
                }
                val pollenCheck = (realState as? HomeUiState.Content)?.let {
                    PollenCheck(it.pollenStatus, it.pollen, LocalDate.now(it.forecast.zone))
                }
                val selection by viewModel.selection.collectAsStateWithLifecycle()
                val pinned by viewModel.pinned.collectAsStateWithLifecycle()
                val message by viewModel.message.collectAsStateWithLifecycle()
                val query by viewModel.search.query.collectAsStateWithLifecycle()
                val results by viewModel.search.results.collectAsStateWithLifecycle()
                val places = PlacesUiState(selection, pinned, message, results, query)
                val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
                val homeArea by viewModel.homeArea.collectAsStateWithLifecycle()
                val checkOpen by skyCheck.open.collectAsStateWithLifecycle()
                val override by skyCheck.override.collectAsStateWithLifecycle()
                val glassBlur by skyCheck.glassBlur.collectAsStateWithLifecycle()
                val cardShadow by settings.cardShadow.collectAsStateWithLifecycle()
                val cardFill by settings.cardFill.collectAsStateWithLifecycle()
                val iconStyle by settings.iconStyle.collectAsStateWithLifecycle()
                val mapPreload by settings.mapPreload.collectAsStateWithLifecycle()
                val mapMorning by settings.mapMorning.collectAsStateWithLifecycle()
                val notifications by settings.notifications.collectAsStateWithLifecycle()
                val noticeError by settings.noticeError.collectAsStateWithLifecycle()
                val pollenKinds by settings.pollenKinds.collectAsStateWithLifecycle()
                val alertFilter by settings.alertFilter.collectAsStateWithLifecycle()
                val update by updates.state.collectAsStateWithLifecycle()
                val diagnostics = remember { SkyDiagnostics() }
                // Меню проверки: язык и сырой ответ службы адресов (почему название города не по-русски).
                var placeInfo by remember { mutableStateOf<String?>(null) }
                LaunchedEffect(checkOpen) {
                    placeInfo = if (!checkOpen) null else try {
                        val here = withContext(Dispatchers.IO) { Locations.create(applicationContext).lastKnown() }
                        if (here == null) getString(R.string.check_place_unknown) else placeNamer(applicationContext).diagnose(here)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        getString(R.string.check_place_error, e.javaClass.simpleName)
                    }
                }
                val taps = remember { TapSequence() }
                val versionEntry = remember(taps) {
                    VersionEntry(versionLabel) { if (taps.tap(SystemClock.uptimeMillis())) skyCheck.show() }
                }
                val now = screenClock()
                val input = remember(state, now) { state.skyInput(now) }
                SkyHost(
                    input = input,
                    override = override,
                    glassBlur = glassBlur,
                    cardShadow = cardShadow,
                    cardFill = cardFill,
                    diagnostics = if (checkOpen) diagnostics else null,
                    onDarkIcons = ::setDarkBarIcons,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Box(Modifier.fillMaxSize()) {
                        val tourAnchors = remember { TourAnchors() }
                        CompositionLocalProvider(
                            LocalTour provides tour,
                            LocalTourAnchors provides tourAnchors,
                            LocalScreenClock provides screenClock,
                            LocalWeatherIconStyle provides iconStyle,
                            LocalHeroConditionOverride provides override.condition,
                            LocalHeroSolarHourOverride provides override.solarHour,
                            LocalHeroWindOverride provides override.windy,
                            LocalHeroWetOverride provides override.wet,
                            LocalHeroDrizzleOverride provides override.drizzle,
                        ) {
                            PogodaApp(
                                state = state,
                                refreshing = refreshing,
                                permanentlyDenied = permanentlyDenied,
                                actions = actions,
                                places = places,
                                placesActions = placesActions,
                                version = versionEntry,
                                cardShadow = cardShadow,
                                onCardShadow = settings::setCardShadow,
                                cardFill = cardFill,
                                onCardFill = settings::setCardFill,
                                iconStyle = iconStyle,
                                onIconStyle = settings::setIconStyle,
                                mapPreload = mapPreload,
                                onMapPreload = settings::setMapPreload,
                                mapMorning = mapMorning,
                                onMapMorning = { on ->
                                    settings.setMapMorning(on)
                                    // Задача ставится или снимается сразу, а не при следующем запуске.
                                    try {
                                        MapPreloadJobs.sync(applicationContext)
                                    } catch (e: RuntimeException) {
                                        Log.w("PogodaApp", "Подгрузка карты не переставлена", e)
                                    }
                                },
                                notifications = notifications,
                                onNotification = notificationSwitches::set,
                                onLockScreen = notificationSwitches::setLockScreen,
                                notificationsBlocked = notificationsBlocked,
                                homeArea = homeArea,
                                onOpenNotificationSettings = notificationSwitches::openSystemSettings,
                                onSummaryTime = notificationSwitches::setSummaryTime,
                                pollenKinds = pollenKinds,
                                onPollenKind = settings::setPollenKind,
                                alertFilter = alertFilter,
                                onAlertMinLevel = settings::setAlertMinLevel,
                                onAlertKind = settings::setAlertKind,
                                noticeError = noticeError,
                                alertRequest = alertRequest,
                                onAlertRequestDone = { alertRequest = null },
                                update = update,
                                updateActions = updateActions,
                                updateRequest = updateRequest,
                                onUpdateRequestDone = { updateRequest = false },
                            )
                        }
                        TourLayer(tour, tourAnchors, free = !checkOpen, darkInk = LocalPogodaPalette.current.darkInk, onDarkIcons = ::setDarkBarIcons)
                        CrashPrompt()
                        if (checkOpen) {
                            SkyCheckPanel(
                                placeInfo = placeInfo,
                                trace = (state as? HomeUiState.Content)?.trace,
                                input = input,
                                override = override,
                                diagnostics = diagnostics,
                                glassBlur = glassBlur,
                                pollen = pollenCheck,
                                pollenSample = pollenSample,
                                alertSample = alertSample,
                                onOverride = skyCheck::set,
                                onGlassBlur = skyCheck::setGlassBlur,
                                onPollenSample = skyCheck::setPollenSample,
                                onAlertSample = skyCheck::setAlertSample,
                                onSampleAlertNotice = notificationSwitches::showSampleAlert,
                                onSampleRainNotice = notificationSwitches::showSampleRain,
                                onSamplePollenNotice = notificationSwitches::showSamplePollen,
                                onClose = skyCheck::close,
                                modifier = Modifier.align(Alignment.BottomCenter),
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (precisePrompt.shouldAsk(hasCoarse = hasLocationPermission(), hasFine = hasPreciseLocationPermission())) {
            precisePrompt.markAsked()
            upgradeRequest.launch(LOCATION_PERMISSIONS)
        }
        notificationsBlocked = notificationSwitches.onAppResumed()
        updates.onResumed(updateInstaller)
        viewModel.onResumed(permissionGranted = hasLocationPermission())
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        takeAlertRequest(intent)
        takeUpdateRequest(intent)
    }

    private fun takeUpdateRequest(intent: Intent?) {
        if (intent?.getBooleanExtra(UpdateCenter.EXTRA_OPEN_UPDATES, false) != true) return
        intent.removeExtra(UpdateCenter.EXTRA_OPEN_UPDATES)
        updateRequest = true
    }

    /** Учебное предупреждение открывается вместе с экраном проверки и учебными плашками, иначе его нет на «Главной». */
    private fun takeAlertRequest(intent: Intent?) {
        val request = AlertNotifier.requestOf(intent) ?: return
        if (AlertNotifier.isSample(request)) {
            skyCheck.show()
            skyCheck.setAlertSample(SAMPLE_ALERTS)
        }
        alertRequest = request
    }

    override fun onStop() {
        super.onStop()
        notificationSwitches.onAppHidden()
        // Приложение только что получило прогноз: виджет на рабочем столе берёт его сразу, не дожидаясь фоновой задачи.
        WidgetUpdater.renderInBackground(this)
        // Цвет заставки следующего запуска по последнему небу (SplashThemes): ночью не мигает голубой.
        SplashThemes.applyForNextLaunch(this)
    }

    private fun pinCurrentLocation(done: () -> Unit) {
        viewModel.pinCurrentLocation { result -> if (result != PinResult.ListFull) done() }
    }

    /** Значки системных панелей: тёмные на светлом небе, светлые на тёмном. */
    private fun setDarkBarIcons(dark: Boolean) {
        val controller = window.insetsController ?: return
        val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
            WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        controller.setSystemBarsAppearance(if (dark) mask else 0, mask)
    }

    private fun hasLocationPermission(): Boolean =
        checkSelfPermission(LOCATION_PERMISSION) == PackageManager.PERMISSION_GRANTED

    private fun hasPreciseLocationPermission(): Boolean =
        checkSelfPermission(PRECISE_LOCATION_PERMISSION) == PackageManager.PERMISSION_GRANTED

    private fun openAppSettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
        startActivity(intent)
    }

    private companion object {
        const val LOCATION_PERMISSION = Manifest.permission.ACCESS_COARSE_LOCATION
        const val PRECISE_LOCATION_PERMISSION = Manifest.permission.ACCESS_FINE_LOCATION

        /** Просим оба сразу: система показывает окно «Точное / Приблизительное». */
        val LOCATION_PERMISSIONS = arrayOf(PRECISE_LOCATION_PERMISSION, LOCATION_PERMISSION)
        const val MINUTE_MILLIS = 60_000L
        const val REFRESH_LOG_TAG = "PogodaRefresh"
        val SEARCH_LANGUAGES = setOf("ru", "de", "en")

        /** Название места: ответ службы адресов телефона, уточнённый на языке приложения ([LocalizedPlaceNamer]). */
        fun placeNamer(context: Context) = LocalizedPlaceNamer(
            AndroidPlaceNamer(context),
            OpenMeteoGeocodingClient(userAgent = "PogodaApp/${AppVersion.read(context).name}"),
        ) { searchLanguage(context) }

        /** Язык подсказок поиска: язык интерфейса, если приложение на нём есть, иначе английский. */
        fun searchLanguage(context: Context): String {
            val language = context.resources.configuration.locales[0].language
            return if (language in SEARCH_LANGUAGES) language else "en"
        }
    }
}
