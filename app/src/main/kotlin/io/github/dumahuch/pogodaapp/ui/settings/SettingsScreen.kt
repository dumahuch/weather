package io.github.dumahuch.pogodaapp.ui.settings

import androidx.compose.ui.platform.LocalLocale
import io.github.dumahuch.pogodaapp.forecast.continuationCase
import io.github.dumahuch.pogodaapp.tour.TourTarget
import io.github.dumahuch.pogodaapp.ui.components.scrollEdgeFade
import io.github.dumahuch.pogodaapp.ui.forecast.PageTitle
import io.github.dumahuch.pogodaapp.ui.largeFont
import io.github.dumahuch.pogodaapp.ui.components.FIT_MIN_SCALE_SETTINGS
import io.github.dumahuch.pogodaapp.ui.components.FitText
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.settings.CardFill
import io.github.dumahuch.pogodaapp.settings.CardShadow
import io.github.dumahuch.pogodaapp.settings.LockScreenForm
import io.github.dumahuch.pogodaapp.settings.MapPreload
import io.github.dumahuch.pogodaapp.settings.NotificationPrefs
import io.github.dumahuch.pogodaapp.settings.NotificationToggle
import io.github.dumahuch.pogodaapp.settings.WeatherIconStyle
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.Radius
import io.github.dumahuch.pogodaapp.ui.TextRole
import io.github.dumahuch.pogodaapp.ui.components.GlassCardBox
import io.github.dumahuch.pogodaapp.ui.components.LineIconView
import io.github.dumahuch.pogodaapp.ui.components.LineIcons
import io.github.dumahuch.pogodaapp.ui.components.LocalGlass
import io.github.dumahuch.pogodaapp.ui.components.OnGlass
import io.github.dumahuch.pogodaapp.ui.focusRing
import io.github.dumahuch.pogodaapp.ui.sky.ReportSkyScroll
import io.github.dumahuch.pogodaapp.ui.tour.tourAnchor
import io.github.dumahuch.pogodaapp.update.UpdateStatus
import io.github.dumahuch.pogodaapp.update.UpdateUi
import io.github.dumahuch.pogodaapp.weather.Area
import io.github.dumahuch.pogodaapp.weather.AlertFilter
import io.github.dumahuch.pogodaapp.weather.AlertKind
import io.github.dumahuch.pogodaapp.weather.PollenKind
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val CardShape = RoundedCornerShape(24.dp)

/** Нет открытого раздела. */
internal const val SETTINGS_NONE = -1
internal const val SECTION_VIEW = 0
internal const val SECTION_NOTIFICATIONS = 1
internal const val SECTION_ABOUT = 2
internal const val SECTION_UPDATES = 3

/** Действия обновления: выключатель автопроверки, «Проверить сейчас», «Установить». */
data class UpdateActions(
    val onAuto: (Boolean) -> Unit,
    val onCheck: () -> Unit,
    val onInstall: () -> Unit,
)

/**
 * Экран настроек. Разделы «Вид» (значки погоды, тень карточек), «Уведомления» (выключатели, виды пыльцы) и «О приложении»
 * (источники данных и лицензии, с 0.7.13) свёрнуты в
 * карточки с названием, строкой о состоянии и стрелкой; нажатие раскрывает раздел на месте, открыт один (08.11.2026).
 * Карточки стеклянные и лежат на небе, поэтому смена вида видна сразу. Открывается шестерёнкой на «Главной», закрывается
 * системным жестом «назад» (кнопки «назад» в приложении нет, решение Димы 08.11.2026).
 */
@Composable
fun SettingsScreen(
    cardShadow: CardShadow,
    onCardShadow: (CardShadow) -> Unit,
    cardFill: CardFill,
    onCardFill: (CardFill) -> Unit,
    iconStyle: WeatherIconStyle,
    onIconStyle: (WeatherIconStyle) -> Unit,
    mapPreload: MapPreload,
    onMapPreload: (MapPreload) -> Unit,
    mapMorning: Boolean,
    onMapMorning: (Boolean) -> Unit,
    notifications: NotificationPrefs,
    onNotification: (NotificationToggle, Boolean) -> Unit,
    onLockScreen: (LockScreenForm) -> Unit,
    notificationsBlocked: Boolean,
    onOpenNotificationSettings: () -> Unit,
    onSummaryTime: (Int) -> Unit,
    pollenKinds: Set<PollenKind>,
    onPollenKind: (PollenKind, Boolean) -> Unit,
    alertFilter: AlertFilter,
    onAlertMinLevel: (Int) -> Unit,
    onAlertKind: (AlertKind, Boolean) -> Unit,
    noticeError: String?,
    update: UpdateUi,
    updateActions: UpdateActions,
    openUpdates: Boolean,
    onOpenedUpdates: () -> Unit,
    version: VersionEntry,
    modifier: Modifier = Modifier,
    /** Область места телефона: уведомления, которых для него нет, не показываются. */
    homeArea: Area = Area.Germany,
    /** Раздел, раскрытый с самого начала: нужен проверке вёрстки. */
    initialSection: Int = SETTINGS_NONE,
) {
    var open by rememberSaveable { mutableIntStateOf(initialSection) }
    fun toggleSection(section: Int) {
        open = if (open == section) SETTINGS_NONE else section
    }
    // Нажали уведомление «Доступна версия»: раздел «Обновления» сразу раскрыт.
    LaunchedEffect(openUpdates) {
        if (openUpdates) {
            open = SECTION_UPDATES
            onOpenedUpdates()
        }
    }
    // Небо едет вместе с прокруткой, как на остальных экранах (0.8.71): на неподвижном небе размытый фон под карточками
    // рвался при прокрутке (12.11, 36–58 px), из-за этого стекло в настройках было заменено плитой (0.7.17, 0.8.68).
    val scroll = rememberScrollState()
    ReportSkyScroll(scroll)
    Column(
        modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .scrollEdgeFade(scroll, bottom = true)
            .verticalScroll(scroll)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PageTitle(stringResource(R.string.settings_title), date = null)
        UpdateCard(update, updateActions.onInstall)
        val iconName = stringResource(
            if (iconStyle == WeatherIconStyle.Glass) R.string.settings_icons_glass else R.string.settings_icons_outline,
        )
        val shadowName = stringResource(
            if (cardShadow == CardShadow.Soft) R.string.settings_shadow_soft else R.string.settings_shadow_strong,
        )
        // Заливка в строке раздела только когда она не стекло по умолчанию: строка и так длинная.
        val fillName = when (cardFill) {
            CardFill.Glass -> null
            CardFill.GlassThin -> stringResource(R.string.settings_fill_thin)
            CardFill.SolidLight -> stringResource(R.string.settings_fill_light)
            CardFill.SolidDark -> stringResource(R.string.settings_fill_dark)
        }
        SectionCard(
            title = stringResource(R.string.settings_section_view),
            summary = listOfNotNull(iconName, continuationCase(shadowName, LocalLocale.current.platformLocale), fillName).joinToString(", "),
            expanded = open == SECTION_VIEW,
            onToggle = { toggleSection(SECTION_VIEW) },
        ) {
            SectionHeading(stringResource(R.string.settings_icons_home))
            Segmented(
                listOf(stringResource(R.string.settings_icons_glass), stringResource(R.string.settings_icons_outline)),
                selected = if (iconStyle == WeatherIconStyle.Glass) 0 else 1,
                onSelect = { onIconStyle(if (it == 0) WeatherIconStyle.Glass else WeatherIconStyle.Outline) },
            )
            SectionHeading(stringResource(R.string.settings_card_shadow))
            Segmented(
                listOf(stringResource(R.string.settings_shadow_soft), stringResource(R.string.settings_shadow_strong)),
                selected = if (cardShadow == CardShadow.Soft) 0 else 1,
                onSelect = { onCardShadow(if (it == 0) CardShadow.Soft else CardShadow.Strong) },
            )
            SectionHeading(stringResource(R.string.settings_map_preload))
            Segmented(
                listOf(stringResource(R.string.settings_map_preload_always), stringResource(R.string.settings_map_preload_wifi)),
                selected = if (mapPreload == MapPreload.Always) 0 else 1,
                onSelect = { onMapPreload(if (it == 0) MapPreload.Always else MapPreload.WifiOnly) },
            )
            ToggleOption(
                title = stringResource(R.string.settings_map_morning),
                hint = stringResource(R.string.settings_map_morning_hint),
                checked = mapMorning,
                onChange = onMapMorning,
            )
            GroupRule()
            val fills = listOf(
                CardFill.Glass to R.string.settings_fill_glass,
                CardFill.GlassThin to R.string.settings_fill_thin,
                CardFill.SolidLight to R.string.settings_fill_light,
                CardFill.SolidDark to R.string.settings_fill_dark,
            )
            FoldedOption(
                title = stringResource(R.string.settings_card_fill),
                value = stringResource(fills.first { it.first == cardFill }.second),
            ) {
                fills.forEach { (fill, name) ->
                    ChoiceOption(stringResource(name), selected = cardFill == fill) { onCardFill(fill) }
                }
            }
        }
        val shown = notifications.shownIn(homeArea)
        val enabled = shown.count { it }
        SectionCard(
            title = stringResource(R.string.settings_notifications),
            summary = if (enabled == 0) {
                stringResource(R.string.settings_summary_off)
            } else {
                stringResource(R.string.settings_summary_on, enabled, shown.size)
            },
            expanded = open == SECTION_NOTIFICATIONS,
            onToggle = { toggleSection(SECTION_NOTIFICATIONS) },
            modifier = Modifier.tourAnchor(TourTarget.Notices),
        ) {
            // Уведомления запрещены в системе: выключатели ничего не дадут, нажатие ведёт в системные настройки (аудит У1).
            if (notificationsBlocked) {
                Text(
                    stringResource(R.string.settings_notify_blocked),
                    style = TextRole.body(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRing(RoundedCornerShape(Radius.Medium))
                        .clickable(role = Role.Button, onClick = onOpenNotificationSettings)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
            GroupHeading(stringResource(R.string.settings_group_weather), first = true)
            ToggleOption(
                title = stringResource(R.string.settings_notify_shade),
                hint = stringResource(R.string.settings_notify_shade_hint),
                checked = notifications.inShade,
                onChange = { onNotification(NotificationToggle.Shade, it) },
            )
            ToggleOption(
                title = stringResource(R.string.settings_notify_status),
                hint = stringResource(R.string.settings_notify_status_hint),
                checked = notifications.inStatusBar,
                onChange = { onNotification(NotificationToggle.StatusBar, it) },
            )
            // Вид записи на заблокированном экране нужен, только пока запись о погоде вообще включена (решение Димы 19.11.2026).
            if (notifications.wanted) {
                SectionHeading(stringResource(R.string.settings_group_lock))
                Segmented(
                    LockScreenForm.entries.map { stringResource(lockTitle(it)) },
                    selected = notifications.lockScreen.ordinal,
                    onSelect = { onLockScreen(LockScreenForm.entries[it]) },
                )
            }
            if (homeArea == Area.Germany) {
                GroupHeading(stringResource(R.string.settings_group_alerts))
                ToggleOption(
                    title = stringResource(R.string.settings_notify_alerts),
                    hint = stringResource(R.string.settings_notify_alerts_hint),
                    checked = notifications.alerts,
                    onChange = { onNotification(NotificationToggle.Alerts, it) },
                )
                // Уровень и явления нужны только при включённых предупреждениях (решение Димы 25.11.2026).
                if (notifications.alerts) {
                    SectionHeading(stringResource(R.string.settings_alert_level))
                    Segmented(
                        listOf(stringResource(R.string.settings_alert_level_1), stringResource(R.string.settings_alert_level_2)),
                        selected = if (alertFilter.minLevel == 1) 0 else 1,
                        onSelect = { onAlertMinLevel(it + 1) },
                    )
                    SectionHeading(stringResource(R.string.settings_alert_kinds))
                    val kindNames = stringArrayResource(R.array.alert_kinds)
                    val other = stringResource(R.string.settings_alert_other)
                    Chips(
                        // У явления «всё остальное» в плашке короткое слово: полное название здесь ничего не говорит.
                        AlertKind.entries.map { if (it == AlertKind.entries.last()) other else kindNames[it.ordinal] },
                        checked = { AlertKind.entries[it] in alertFilter.kinds },
                        onChange = { index, on -> onAlertKind(AlertKind.entries[index], on) },
                    )
                }
            } else {
                Text(
                    stringResource(R.string.settings_alerts_none),
                    style = TextRole.caption(LocalPogodaPalette.current.ink2),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
            if (homeArea != Area.Elsewhere) {
                val germany = homeArea == Area.Germany
                GroupHeading(stringResource(if (germany) R.string.settings_group_rain else R.string.settings_group_allergy))
                if (germany) {
                    ToggleOption(
                        title = stringResource(R.string.settings_notify_rain),
                        hint = stringResource(R.string.settings_notify_rain_hint),
                        checked = notifications.rainSoon,
                        onChange = { onNotification(NotificationToggle.RainSoon, it) },
                    )
                }
                ToggleOption(
                    title = stringResource(R.string.settings_notify_pollen),
                    hint = stringResource(if (germany) R.string.settings_notify_pollen_hint else R.string.settings_notify_pollen_hint_europe),
                    checked = notifications.pollen,
                    onChange = { onNotification(NotificationToggle.Pollen, it) },
                )
                // Виды пыльцы нужны только при включённом уведомлении о ней; названы те, что даёт источник этого места.
                if (notifications.pollen) {
                    SectionHeading(stringResource(R.string.settings_pollen_kinds))
                    val names = stringArrayResource(R.array.pollen_kinds)
                    val offered = PollenKind.entries.filter { (if (germany) it.dwdKey else it.camsKey) != null }
                    Chips(
                        offered.map { names[it.ordinal] },
                        checked = { offered[it] in pollenKinds },
                        onChange = { index, on -> onPollenKind(offered[index], on) },
                    )
                }
            }
            GroupHeading(stringResource(R.string.settings_group_summary))
            ToggleOption(
                title = stringResource(R.string.settings_notify_summary),
                hint = stringResource(R.string.settings_notify_summary_hint),
                checked = notifications.summary,
                onChange = { onNotification(NotificationToggle.Summary, it) },
            )
            // Время нужно только при включённой сводке.
            if (notifications.summary) {
                TimeOption(
                    title = stringResource(R.string.settings_notify_summary_time),
                    minutes = notifications.summaryMinutes,
                    onPick = onSummaryTime,
                )
            }
            GroupRule()
            Text(
                stringResource(R.string.settings_notify_place),
                style = TextRole.caption(LocalPogodaPalette.current.ink2),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            )
            // Ошибка уведомления (0.7.2): текст для снимка экрана, пока журнала падений у приложения нет.
            noticeError?.let {
                Text(
                    stringResource(R.string.settings_notify_error, it),
                    style = TextRole.caption(LocalPogodaPalette.current.ink2),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
        SectionCard(
            title = stringResource(R.string.settings_section_updates),
            summary = if (update.offer != null) {
                stringResource(R.string.settings_updates_summary_available, update.offer.version)
            } else {
                stringResource(R.string.settings_updates_summary_installed, update.installed)
            },
            expanded = open == SECTION_UPDATES,
            onToggle = { toggleSection(SECTION_UPDATES) },
        ) {
            UpdatesContent(update, updateActions)
        }
        SectionCard(
            title = stringResource(R.string.settings_section_about),
            summary = stringResource(R.string.settings_about_summary),
            expanded = open == SECTION_ABOUT,
            onToggle = { toggleSection(SECTION_ABOUT) },
            modifier = Modifier.tourAnchor(TourTarget.About),
        ) {
            TourLines()
            WriteLine()
            SourceLine(stringResource(R.string.about_forecast_title), stringResource(R.string.about_forecast_text))
            // Слово в слово по условию лицензии DWD (подпись нужна при любом использовании данных): не переводится.
            SourceLine(stringResource(R.string.about_dwd_title), stringResource(R.string.about_dwd_text))
            SourceLine(stringResource(R.string.about_airports_title), stringResource(R.string.about_airports_text))
            SourceLine(stringResource(R.string.about_places_title), stringResource(R.string.about_places_text))
            SourceLine(stringResource(R.string.about_updates_title), stringResource(R.string.about_updates_text))
            // Подложка BKG и пометка DWD о переработке (облака пересчитаны и перекрашены): по условиям, не переводится.
            SourceLine(
                stringResource(R.string.about_map_title),
                stringResource(R.string.about_map_text, LocalDate.now().year),
            )
            LicensesLine()
            VersionLine(version)
        }
    }
}

/**
 * Раздел «Обновления» (0.8.69): автопроверка раз в сутки и «Проверить сейчас» со строкой состояния. Сама новая версия и
 * кнопка установки на карточке наверху экрана ([UpdateCard]).
 */
@Composable
private fun UpdatesContent(update: UpdateUi, actions: UpdateActions) {
    ToggleOption(
        title = stringResource(R.string.settings_update_auto),
        hint = stringResource(R.string.settings_update_auto_hint),
        checked = update.auto,
        onChange = actions.onAuto,
    )
    val checked = update.checkedAt?.let { checkedText(it) }
    val status = when {
        update.status == UpdateStatus.Checking -> stringResource(R.string.settings_update_checking)
        update.status == UpdateStatus.Failed && update.offer == null && update.error != null ->
            stringResource(R.string.settings_update_failed, update.error)
        update.offer == null && checked != null -> stringResource(R.string.settings_update_latest, checked)
        update.offer == null -> stringResource(R.string.settings_update_never)
        else -> checked?.let { stringResource(R.string.settings_update_latest_checked, it) } ?: ""
    }
    ActionOption(
        title = stringResource(R.string.settings_update_check),
        hint = status,
        enabled = !update.busy,
        onClick = actions.onCheck,
    )
}

/** «18:20» для сегодняшней проверки, иначе дата и время коротко. */
private fun checkedText(at: Instant): String {
    val zone = ZoneId.systemDefault()
    val time = at.atZone(zone)
    val formatter = if (time.toLocalDate() == LocalDate.now(zone)) {
        DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
    } else {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT)
    }
    return formatter.format(time)
}

/**
 * Раздел настроек: свёрнутый это название, строка о состоянии и стрелка вниз, развёрнутый та же карточка, увеличенная
 * на месте (стрелка повёрнута вверх). Нажатие по всей шапке. Строки раскрываются и сворачиваются вместе с высотой карточки и
 * гаснут по пути (с 0.7.13: раньше при сворачивании они пропадали сразу, и пустая карточка секунду висела прежнего размера).
 * Стекло с размытием, как на остальных экранах (0.8.71): высокая раскрытая карточка делит размытие на куски ([GlassCardBox]).
 */
@Composable
private fun SectionCard(
    title: String,
    summary: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val glass = LocalGlass.current
    val palette = glass.palette
    val angle by animateFloatAsState(if (expanded) 180f else 0f, label = "settings-arrow")
    OnGlass(glass) {
        GlassCardBox(CardShape, glass, modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 68.dp)
                        .focusRing(RoundedCornerShape(Radius.Medium))
                        .clickable(role = Role.Button, onClick = onToggle)
                        // При крупном шрифте поля уже: «Benachrichtigungen» в узком окне не хватало одной буквы.
                        .padding(horizontal = if (largeFont()) 10.dp else 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (largeFont()) 6.dp else 12.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        FitText(title, TextRole.value(), minScale = FIT_MIN_SCALE_SETTINGS)
                        // Две строки и при обычном шрифте (при крупном три): в узком окне длинная строка иначе молча обрезалась.
                        FitText(summary, TextRole.caption(palette.ink2), maxLines = if (largeFont()) 3 else 2, minScale = FIT_MIN_SCALE_SETTINGS)
                    }
                    LineIconView(LineIcons.ChevronDown, 22.dp, palette.ink2, Modifier.rotate(angle))
                }
                AnimatedVisibility(
                    visible = expanded,
                    enter = expandVertically(tween(SECTION_MILLIS, easing = FastOutSlowInEasing)) + fadeIn(tween(SECTION_MILLIS)),
                    exit = shrinkVertically(tween(SECTION_MILLIS, easing = FastOutSlowInEasing)) + fadeOut(tween(SECTION_MILLIS / 2)),
                ) {
                    // animateContentSize: строки, которые появляются внутри раздела (виды пыльцы), сдвигают низ плавно.
                    Column(Modifier.animateContentSize().padding(bottom = 8.dp), content = content)
                }
            }
        }
    }
}

/** Длительность раскрытия и сворачивания раздела настроек, мс. */
private const val SECTION_MILLIS = 260

private fun lockTitle(form: LockScreenForm): Int = when (form) {
    LockScreenForm.NoPlace -> R.string.settings_lock_no_place
    LockScreenForm.Compact -> R.string.settings_lock_compact
    LockScreenForm.Hidden -> R.string.settings_lock_hidden
}
