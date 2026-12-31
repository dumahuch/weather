package io.github.dumahuch.pogodaapp.settings

import android.content.Context
import io.github.dumahuch.pogodaapp.weather.Area
import io.github.dumahuch.pogodaapp.weather.AlertFilter
import io.github.dumahuch.pogodaapp.weather.AlertKind
import io.github.dumahuch.pogodaapp.weather.PollenKind
import io.github.dumahuch.pogodaapp.weather.PollenNotice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeParseException

/**
 * Тень карточек (решение Димы 31.10.2026): «Мягкая» это стекло как до версии 0.5.3, «Выраженная» добавляет вторую тень,
 * светлую кромку и лёгкую вуаль (карточки лучше видны на сером небе). Действует на все стеклянные карточки.
 */
enum class CardShadow(val key: String) {
    Soft("soft"),
    Strong("strong"),
    ;

    companion object {
        /** По умолчанию «Мягкая»; незнакомое или пустое сохранённое значение тоже даёт её. */
        fun fromKey(key: String?): CardShadow = entries.firstOrNull { it.key == key } ?: Soft
    }
}

/**
 * Заливка карточек, кнопок и нижней панели (решения Димы 02.12.2026). Два стекла, оба с размытием 6 dp: «Стекло: цвет
 * сохранён» (по умолчанию) без белой плёнки там, где текст читается и так, с насыщенным небом под ним; «Стекло: почти без
 * плёнки» с лёгкой плёнкой (не меньше 8 %). «Непрозрачное светлое» и «Непрозрачное тёмное» это сплошная плита без размытия,
 * светлая с тёмным текстом или тёмная со светлым, на любом небе. Ключ «glass» остался у стекла по умолчанию: кто выбрал
 * «Стекло» в 0.8.147, получает «цвет сохранён».
 */
enum class CardFill(val key: String) {
    Glass("glass"),
    GlassThin("glass_thin"),
    SolidLight("light"),
    SolidDark("dark"),
    ;

    companion object {
        /** По умолчанию «Стекло»; незнакомое или пустое сохранённое значение тоже даёт его. */
        fun fromKey(key: String?): CardFill = entries.firstOrNull { it.key == key } ?: Glass
    }

    /** Стекло с размытием (любое из двух), а не непрозрачная плита. */
    val isGlass: Boolean get() = this == Glass || this == GlassThin
}

/**
 * Значки погоды на «Главной» (решения Димы 31.10 и 06.11.2026): «Стеклянные» (по умолчанию) это матовое стекло с цветными
 * каплями, молнией и снежинками, «Контурные» это линия цветом текста с цветными каплями, молнией и снегом. Меняет только
 * значок рядом с температурой на «Главной».
 */
enum class WeatherIconStyle(val key: String) {
    Glass("glass"),
    Outline("outline"),
    ;

    companion object {
        /** По умолчанию «Стеклянные»; незнакомое или пустое сохранённое значение тоже даёт их. */
        fun fromKey(key: String?): WeatherIconStyle = entries.firstOrNull { it.key == key } ?: Glass
    }
}

/**
 * Подгрузка кадров карты заранее (0.8.5, решение Димы 12.11.2026): «Всегда» или «Только по Wi-Fi». С 0.8.151
 * по умолчанию «Только по Wi-Fi» (решение Димы 05.12.2026); кто выбрал сам, остаётся при своём выборе. В сети с оплатой
 * за трафик карта тогда качает только кадр на экране; кнопка «играть» качает свой круг.
 */
enum class MapPreload(val key: String) {
    Always("always"),
    WifiOnly("wifi"),
    ;

    companion object {
        fun fromKey(key: String?): MapPreload = entries.firstOrNull { it.key == key } ?: WifiOnly
    }
}

/**
 * Выключатели уведомлений (0.7.0, решения Димы 07.11.2026); с 0.8.35 по умолчанию включены (решение Димы 14.11.2026), с
 * 25.11.2026 кроме «Скоро дождь» и «Пыльцы»: [AppSettings] включает выключатель, если человек его ещё не трогал; значения
 * по умолчанию в самом классе служат только для сборки в тестах. Число в строке состояния
 * Android показывает только как значок уведомления, поэтому при нём запись в шторке тоже есть. [alerts] это
 * предупреждения DWD в фоне (шаг 2), [rainSoon] «скоро дождь» по радару DWD (шаг 3), [pollen] пыльца по индексу DWD (шаг 4), [summary] вечерняя сводка на завтра.
 */
data class NotificationPrefs(
    val inShade: Boolean = false,
    val inStatusBar: Boolean = false,
    val alerts: Boolean = false,
    val rainSoon: Boolean = false,
    val pollen: Boolean = false,
    val summary: Boolean = false,
    /** Время вечерней сводки на завтра, минут от полуночи (решение Димы 14.11.2026: по умолчанию 20:00). */
    val summaryMinutes: Int = SUMMARY_DEFAULT_MINUTES,
    /**
     * Кратко на заблокированном экране (желание жены Димы 19.11.2026): только температура и значок погоды, без места и текста.
     * По умолчанию выключено (решение Димы); это вид записи, а не отдельное уведомление, поэтому в [shownIn] не входит.
     */
    val lockScreenCompact: Boolean = false,
    /**
     * Запись о погоде скрыта на заблокированном экране совсем (0.8.67). Решение Димы 25.11.2026: по умолчанию скрыта;
     * в самом классе значение false служит только для сборки в тестах, а [AppSettings] ставит скрытие тому, кто вид ещё не выбирал.
     */
    val lockScreenHidden: Boolean = false,
) {
    /** Что видно на заблокированном экране у записи о погоде: скрыто важнее «Кратко». */
    val lockScreen: LockScreenForm
        get() = when {
            lockScreenHidden -> LockScreenForm.Hidden
            lockScreenCompact -> LockScreenForm.Compact
            else -> LockScreenForm.NoPlace
        }

    /** Уведомление о погоде нужно, если включена шторка или строка состояния. */
    val wanted: Boolean get() = inShade || inStatusBar

    /** Фоновое обновление нужно, если нужно уведомление о погоде, предупреждения или «скоро дождь». */
    val background: Boolean get() = wanted || alerts || rainSoon || pollen || summary

    /** Выключатели, которые есть в настройках для области [area]: того, чего для места нет, там не показывают и не считают. */
    fun shownIn(area: Area): List<Boolean> = listOfNotNull(
        inShade,
        inStatusBar,
        alerts.takeIf { area == Area.Germany },
        rainSoon.takeIf { area == Area.Germany },
        pollen.takeIf { area != Area.Elsewhere },
        summary,
    )

    companion object {
        const val SUMMARY_DEFAULT_MINUTES = 20 * 60
        const val MINUTES_IN_DAY = 24 * 60
    }
}

/** Вид записи о погоде на заблокированном экране: выбор из трёх пунктов в настройках (0.8.67; «С названием места» убран 25.11.2026). */
enum class LockScreenForm { NoPlace, Compact, Hidden }

/** Один выключатель уведомления и ключ, под которым он хранится. */
enum class NotificationToggle(val key: String) {
    Shade("notify_shade"),
    StatusBar("notify_status_bar"),
    LockScreenCompact("notify_lock_compact"),
    Alerts("notify_alerts"),
    RainSoon("notify_rain_soon"),
    Pollen("notify_pollen"),
    Summary("notify_summary"),
}

/** Где лежат настройки: ключи и значения строками, чтобы логику можно было проверить без Android. */
interface SettingsStorage {
    fun read(name: String): String?
    fun write(name: String, value: String)
}

/** Настройки приложения: «Тень карточек», «Значки погоды» и уведомления. Выбор запоминается и переживает перезапуск. */
class AppSettings(private val storage: SettingsStorage) {
    /** Где хранится, о каких предупреждениях уже было уведомление (см. AlertNotices). */
    fun notifiedAlerts(): String = storage.read(NOTIFIED_ALERTS).orEmpty()

    fun setNotifiedAlerts(value: String) {
        if (notifiedAlerts() != value) storage.write(NOTIFIED_ALERTS, value)
    }

    /** Сообщали ли уже о дожде, который идёт или скоро начнётся (см. RainSoon.decide); без места и времени. */
    fun rainSoonNotified(): Boolean = storage.read(RAIN_NOTIFIED) == ON

    fun setRainSoonNotified(value: Boolean) {
        if (rainSoonNotified() != value) storage.write(RAIN_NOTIFIED, if (value) ON else OFF)
    }

    private val mutablePollenKinds = MutableStateFlow(PollenNotice.decodeKinds(storage.read(POLLEN_KINDS)))

    /** Виды пыльцы для уведомления (решение Димы 08.11.2026: по умолчанию берёза, злаки, полынь, амброзия). */
    val pollenKinds: StateFlow<Set<PollenKind>> = mutablePollenKinds.asStateFlow()

    fun setPollenKind(kind: PollenKind, on: Boolean) {
        val current = mutablePollenKinds.value
        val next = if (on) current + kind else current - kind
        if (next == current) return
        mutablePollenKinds.value = next
        storage.write(POLLEN_KINDS, PollenNotice.encodeKinds(next))
    }

    /** День, за который уведомление о пыльце уже было; `null`, если не было. */
    fun pollenNotifiedOn(): LocalDate? = try {
        storage.read(POLLEN_NOTIFIED)?.let { LocalDate.parse(it) }
    } catch (e: DateTimeParseException) {
        null
    }

    fun setPollenNotifiedOn(day: LocalDate) {
        storage.write(POLLEN_NOTIFIED, day.toString())
    }

    /** Когда в последний раз успешно скачивали файл DWD с пыльцой; `null`, если ещё не качали. */
    fun pollenCheckedAt(): Instant? = storage.read(POLLEN_CHECKED)?.toLongOrNull()?.let { Instant.ofEpochMilli(it) }

    fun setPollenCheckedAt(at: Instant) {
        storage.write(POLLEN_CHECKED, at.toEpochMilli().toString())
    }

    private val mutableAlertFilter = MutableStateFlow(
        AlertFilter(AlertFilter.levelOf(storage.read(ALERT_MIN_LEVEL)), AlertFilter.decodeKinds(storage.read(ALERT_KINDS))),
    )

    /** Какие предупреждения DWD сообщать уведомлением (решения Димы 25.11.2026); уровни 3 и 4 сообщаются всегда. */
    val alertFilter: StateFlow<AlertFilter> = mutableAlertFilter.asStateFlow()

    /** Нижний уровень уведомлений: 1 или 2, другое значение отбрасывается. */
    fun setAlertMinLevel(level: Int) {
        val value = level.coerceIn(AlertFilter.LOWEST_LEVEL, AlertFilter.LOUD_LEVEL - 1)
        val current = mutableAlertFilter.value
        if (current.minLevel == value) return
        mutableAlertFilter.value = current.copy(minLevel = value)
        storage.write(ALERT_MIN_LEVEL, value.toString())
    }

    fun setAlertKind(kind: AlertKind, on: Boolean) {
        val current = mutableAlertFilter.value
        val next = if (on) current.kinds + kind else current.kinds - kind
        if (next == current.kinds) return
        mutableAlertFilter.value = current.copy(kinds = next)
        storage.write(ALERT_KINDS, AlertFilter.encodeKinds(next))
    }

    private val mutableCardShadow = MutableStateFlow(CardShadow.fromKey(storage.read(CARD_SHADOW)))

    val cardShadow: StateFlow<CardShadow> = mutableCardShadow.asStateFlow()

    fun setCardShadow(value: CardShadow) {
        if (mutableCardShadow.value == value) return
        mutableCardShadow.value = value
        storage.write(CARD_SHADOW, value.key)
    }

    private val mutableCardFill = MutableStateFlow(CardFill.fromKey(storage.read(CARD_FILL)))

    val cardFill: StateFlow<CardFill> = mutableCardFill.asStateFlow()

    fun setCardFill(value: CardFill) {
        if (mutableCardFill.value == value) return
        mutableCardFill.value = value
        storage.write(CARD_FILL, value.key)
    }

    private val mutableIconStyle = MutableStateFlow(WeatherIconStyle.fromKey(storage.read(ICON_STYLE)))

    val iconStyle: StateFlow<WeatherIconStyle> = mutableIconStyle.asStateFlow()

    fun setIconStyle(value: WeatherIconStyle) {
        if (mutableIconStyle.value == value) return
        mutableIconStyle.value = value
        storage.write(ICON_STYLE, value.key)
    }

    private val mutableNotifications = MutableStateFlow(
        NotificationPrefs(
            inShade = flag(NotificationToggle.Shade),
            inStatusBar = flag(NotificationToggle.StatusBar),
            alerts = flag(NotificationToggle.Alerts),
            rainSoon = flag(NotificationToggle.RainSoon, default = false),
            pollen = flag(NotificationToggle.Pollen, default = false),
            summary = flag(NotificationToggle.Summary),
            lockScreenCompact = storage.read(NotificationToggle.LockScreenCompact.key) == ON,
            lockScreenHidden = storage.read(LOCK_HIDDEN)?.let { it == ON } ?: !lockScreenChosen(),
            summaryMinutes = storage.read(SUMMARY_MINUTES)?.toIntOrNull()?.takeIf { it in 0 until NotificationPrefs.MINUTES_IN_DAY }
                ?: NotificationPrefs.SUMMARY_DEFAULT_MINUTES,
        ),
    )

    val notifications: StateFlow<NotificationPrefs> = mutableNotifications.asStateFlow()

    fun setNotification(toggle: NotificationToggle, on: Boolean) {
        val current = mutableNotifications.value
        val next = when (toggle) {
            NotificationToggle.Shade -> current.copy(inShade = on)
            NotificationToggle.StatusBar -> current.copy(inStatusBar = on)
            NotificationToggle.LockScreenCompact -> current.copy(lockScreenCompact = on)
            NotificationToggle.Alerts -> current.copy(alerts = on)
            NotificationToggle.RainSoon -> current.copy(rainSoon = on)
            NotificationToggle.Pollen -> current.copy(pollen = on)
            NotificationToggle.Summary -> current.copy(summary = on)
        }
        if (next == current) return
        mutableNotifications.value = next
        storage.write(toggle.key, if (on) ON else OFF)
        // Сводку включили заново: она может прийти и сегодня, если время ещё не вышло (иначе её не проверить).
        if (toggle == NotificationToggle.Summary && on) storage.write(SUMMARY_SENT, "")
    }

    /**
     * Вид записи на заблокированном экране одним выбором из трёх. Кто выбирал вид раньше (в том числе прежним выключателем
     * места, ключ [LEGACY_LOCK_PLACE]), остаётся при своём выборе, а «С названием места» стал «Без места»; кто не выбирал
     * никогда, получает скрытую запись (решение Димы 25.11.2026).
     */
    fun setLockScreen(form: LockScreenForm) {
        val current = mutableNotifications.value
        val next = when (form) {
            LockScreenForm.NoPlace -> current.copy(lockScreenCompact = false, lockScreenHidden = false)
            LockScreenForm.Compact -> current.copy(lockScreenCompact = true, lockScreenHidden = false)
            LockScreenForm.Hidden -> current.copy(lockScreenCompact = false, lockScreenHidden = true)
        }
        if (next == current) return
        mutableNotifications.value = next
        storage.write(NotificationToggle.LockScreenCompact.key, if (next.lockScreenCompact) ON else OFF)
        storage.write(LOCK_HIDDEN, if (next.lockScreenHidden) ON else OFF)
    }

    /** Время вечерней сводки: минуты от полуночи, значение вне суток отбрасывается. */
    fun setSummaryMinutes(minutes: Int) {
        val value = minutes.coerceIn(0, NotificationPrefs.MINUTES_IN_DAY - 1)
        val current = mutableNotifications.value
        if (current.summaryMinutes == value) return
        mutableNotifications.value = current.copy(summaryMinutes = value)
        storage.write(SUMMARY_MINUTES, value.toString())
        // Новое время: сегодняшняя сводка, если она уже была, больше не считается (иначе новое время не проверить).
        storage.write(SUMMARY_SENT, "")
    }

    /** День, за который вечерняя сводка уже была (по часам телефона); `null`, если не было. */
    fun summarySentOn(): LocalDate? = try {
        storage.read(SUMMARY_SENT)?.let { LocalDate.parse(it) }
    } catch (e: DateTimeParseException) {
        null
    }

    fun setSummarySentOn(day: LocalDate) {
        storage.write(SUMMARY_SENT, day.toString())
    }

    /** Системное окно «Разрешить уведомления» уже показывали: при следующем отказе ведём в системные настройки. */
    fun notificationPermissionAsked(): Boolean = storage.read(NOTIFY_ASKED) == ON

    fun markNotificationPermissionAsked() {
        if (!notificationPermissionAsked()) storage.write(NOTIFY_ASKED, ON)
    }

    private val mutableNoticeError = MutableStateFlow(storage.read(NOTIFY_ERROR)?.takeIf { it.isNotEmpty() })

    /** Текст последней ошибки уведомления о погоде (показывается в настройках, чтобы Дима мог прислать снимок); `null`: ошибок нет. */
    val noticeError: StateFlow<String?> = mutableNoticeError.asStateFlow()

    fun setNoticeError(text: String?) {
        val value = text?.take(NOTIFY_ERROR_MAX)?.takeIf { it.isNotEmpty() }
        if (mutableNoticeError.value == value) return
        mutableNoticeError.value = value
        storage.write(NOTIFY_ERROR, value.orEmpty())
    }

    private val mutableMapPreload = MutableStateFlow(MapPreload.fromKey(storage.read(MAP_PRELOAD)))

    val mapPreload: StateFlow<MapPreload> = mutableMapPreload.asStateFlow()

    fun setMapPreload(value: MapPreload) {
        if (mutableMapPreload.value == value) return
        mutableMapPreload.value = value
        storage.write(MAP_PRELOAD, value.key)
    }

    /** Когда в последний раз открывали карту; null, если ещё ни разу. По этому фон останавливается ([MapPreload.IDLE_STOP]). */
    fun mapShownAt(): Instant? = storage.read(MAP_SHOWN)?.toLongOrNull()?.let { Instant.ofEpochSecond(it) }

    fun markMapShown(now: Instant) = storage.write(MAP_SHOWN, now.epochSecond.toString())

    private val mutableMapMorning = MutableStateFlow(storage.read(MAP_MORNING)?.let { it == ON } ?: true)

    /** Фоновая подгрузка карты после каждого прогона (по Wi-Fi, около 15 МБ за раз); по умолчанию включена, выключается в настройках. */
    val mapMorning: StateFlow<Boolean> = mutableMapMorning.asStateFlow()

    fun setMapMorning(value: Boolean) {
        if (mutableMapMorning.value == value) return
        mutableMapMorning.value = value
        storage.write(MAP_MORNING, if (value) ON else OFF)
    }

    /**
     * Выключатели уведомлений по умолчанию включены (решение Димы 14.11.2026), кроме «Скоро дождь» и «Пыльцы»: их по
     * умолчанию нет (решение Димы 25.11.2026, слишком много уведомлений). Выбранное человеком значение сохраняется.
     */
    private fun flag(toggle: NotificationToggle, default: Boolean = true): Boolean =
        storage.read(toggle.key)?.let { it == ON } ?: default

    /** Вид записи на заблокированном экране уже выбирали: новым способом или прежними выключателями. */
    private fun lockScreenChosen(): Boolean =
        storage.read(LEGACY_LOCK_PLACE) != null || storage.read(NotificationToggle.LockScreenCompact.key) != null

    internal companion object {
        const val LEGACY_LOCK_PLACE = "notify_lock_place"
        const val CARD_SHADOW = "card_shadow"
        const val CARD_FILL = "card_fill"
        const val ICON_STYLE = "weather_icon_style"
        const val MAP_PRELOAD = "map_preload"
        const val MAP_MORNING = "map_morning_preload"
        const val MAP_SHOWN = "map_shown_at"
        const val LOCK_HIDDEN = "notify_lock_hidden"
        const val NOTIFY_ASKED = "notify_permission_asked"
        const val NOTIFY_ERROR = "notify_last_error"
        const val NOTIFY_ERROR_MAX = 400
        const val NOTIFIED_ALERTS = "notified_alerts"
        const val RAIN_NOTIFIED = "rain_soon_notified"
        const val ALERT_MIN_LEVEL = "alert_min_level"
        const val ALERT_KINDS = "alert_kinds"
        const val POLLEN_KINDS = "pollen_kinds"
        const val POLLEN_NOTIFIED = "pollen_notified_on"
        const val POLLEN_CHECKED = "pollen_checked_at"
        const val SUMMARY_MINUTES = "summary_minutes"
        const val SUMMARY_SENT = "summary_sent_on"
        private const val ON = "1"
        private const val OFF = "0"
    }
}

/** Настройки в файле SharedPreferences папки приложения. Резервное копирование у приложения выключено, в облако они не уходят. */
class PreferencesSettingsStorage(context: Context) : SettingsStorage {
    private val preferences = context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    override fun read(name: String): String? = preferences.getString(name, null)

    override fun write(name: String, value: String) {
        preferences.edit().putString(name, value).apply()
    }

    private companion object {
        const val FILE_NAME = "settings"
    }
}
