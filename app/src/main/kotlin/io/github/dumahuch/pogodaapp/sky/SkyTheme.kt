package io.github.dumahuch.pogodaapp.sky

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin

/** Цвет с прозрачностью (доля от 0 до 1). */
internal class Rgba(val rgb: Rgb, val alpha: Double)

/**
 * Контраст текста в худших местах фона. Для мелкого текста нужно не меньше [SkyTheme.TARGET],
 * для больших цифр достаточно 3. [info] это контраст основного цвета текста строк под температурой
 * (состояние, максимум и минимум, «Ощущается как», подписи) на небе под ними (подложек нет с 26.11.2026).
 */
internal class ContrastReport(
    val hero: Double,
    val cards: Double,
    val alerts: Double,
    val buttons: Double,
    val info: Double = 0.0,
    /** Вторичный текст на вложенной поверхности S2 (плитка, строка, панель) поверх стекла карточки. */
    val nested: Double = 0.0,
    /** То же на выбранной поверхности S3. */
    val selected: Double = 0.0,
)

/** Цвета интерфейса, посчитанные под текущее небо. */
internal class SkyPalette(
    val ink: Rgb,
    val ink2: Rgba,
    val glass: Rgba,
    val glassAlert: Rgba,
    val buttonBackground: Rgba,
    val buttonOn: Rgba,
    val sheen: Rgba,
    val glassLine: Rgba,
    /** Светлая линия по верхней кромке карточки (в макете `--glass-hi`). */
    val glassHighlight: Rgba,
    /** То же для кнопок и нижней панели (`--btn-hi`). */
    val buttonHighlight: Rgba,
    /** Тень под кнопками и нижней панелью (`--shadow`). */
    val shadow: Rgba,
    val button2: Rgba,
    val accent: Rgb,
    val accentSoft: Rgba,
    val bar: Rgb,
    val warning: Rgb,
    /** Худший цвет неба под строками под температурой (подложек нет): по нему подбираются оттенки значков, максимума и минимума. */
    val infoBackdrop: Rgb,
    /** Истина, пока текст тёмный (на светлом небе). */
    val darkInk: Boolean,
    /**
     * Насколько стекло «дымчатое»: 0 при тёмном тексте, 1 при светлом, между ними при плавной смене.
     * В виде «Авто» от этого зависят яркость и насыщенность фона под стеклом и зерно.
     */
    val smoke: Double,
    val contrast: ContrastReport,
)

/** Как справляется один из двух вариантов текста (тёмный на светлом стекле или светлый на тёмном). */
internal class InkSide(
    /** Контраст цифр на небе. */
    val hero: Double,
    /** Плотность стекла карточек и оповещений: не ниже минимума и достаточная для контраста. */
    val glassOpacity: Double,
    val buttonOpacity: Double,
    /** Сколько нужно для читаемости вообще, без нижней границы (на случай ручной прозрачности). */
    val needCards: Double,
    val needAlerts: Double,
    val needButtons: Double,
    /** Общая оценка варианта: чем выше, тем лучше. */
    val score: Double,
    /** Худший цвет неба под строками под температурой. */
    val infoBackdrop: Rgb,
)

/** Оценка двух вариантов текста на текущем небе. */
internal class InkScores(
    val backdrops: Backdrops,
    /** Заливка стекла под тёмный текст (светлая) и под светлый (тёмная), с оттенком неба. */
    val lightTint: Rgb,
    val darkTint: Rgb,
    val darkInk: InkSide,
    val lightInk: InkSide,
) {
    /** Цвет неба в среднем: по нему видно, насколько текст читаем прямо на небе. */
    val mid: Rgb get() = mix(mix(backdrops.top, backdrops.hor, 0.5), backdrops.mid, 0.5)
}

/**
 * Динамическая тема: по цветам фона выбирает цвет текста (тёмный или светлый) и плотность стекла.
 * Формулы взяты из макета (inkScores и themeVars), где они проверены в браузере.
 * Вид стекла «Авто» (решение Димы): цвета и плотность считаются как для лёгкого стекла, а насколько оно дымчатое,
 * задаёт положение переключателя текста ([SkyPalette.smoke]); как это рисуется, см. `ui/components/Glass.kt`.
 */
internal object SkyTheme {
    val INK_DARK = Rgb(16.0, 23.0, 34.0)
    val INK_LIGHT = Rgb(244.0, 247.0, 251.0)
    val GLASS_DARK = Rgb(12.0, 19.0, 31.0)

    /** Контраст, который держит мелкий текст (WCAG AA). */
    const val TARGET = 4.5

    /** Доля основного цвета в цвете вторичного текста (Ink2). */
    const val INK2_ALPHA = 0.84

    /** Кнопки светлее карточек на эту долю белого. */
    const val BUTTON_LIGHTER = 0.45

    /** Минимальная непрозрачность стекла: светлого и тёмного; нижней панели светлой и тёмной. */
    const val GA_LIGHT = 0.26
    const val GA_DARK = 0.26
    const val GB_LIGHT = 0.52
    const val GB_DARK = 0.46

    /*
     * Подложек (вуали) за текстом нет: с 25.11.2026 под строками под температурой, с 26.11.2026 под большими цифрами
     * (решение Димы: на сером небе они ложились плоской полосой на всю ширину и закрывали облака). Цвет текста (светлый
     * или тёмный) выбирается по небу; читаемость на пределе проверяют DiReadabilityTest и CelestialReadabilityTest.
     */

    /**
     * Наименьшая плотность стекла карточек: 84 % прозрачности по шкале макета (0,94 − 0,009 × 84 ≈ 0,18). До 0.8.147 было 80 %
     * (0,22); Дима 02.12.2026 попросил «капельку» прозрачнее. Где небо требует, плотность выше: текст держит контраст.
     */
    const val CARDS_MIN_OPACITY = 0.18

    /**
     * Белый блик сверху слева у светлого и у дымчатого стекла. До 0.8.148 у светлого было 20 %: на прозрачном стекле он
     * ложился белой дымкой (разбор матовости 02.12.2026), теперь 10 %.
     */
    const val SHEEN_LIGHT = 0.10
    const val SHEEN_SMOKY = 0.07

    /** Вторичный текст на фоне [bg]: основной цвет с долей [INK2_ALPHA]. */
    fun effectiveInk(bg: Rgb, ink: Rgb): Rgb = mix(bg, ink, INK2_ALPHA)

    /** Наименьшая непрозрачность заливки [tint] от [from] до [to], при которой вторичный текст [ink] держит контраст. */
    fun needAlpha(bg: Rgb, tint: Rgb, ink: Rgb, from: Double, to: Double): Double {
        var a = from
        while (a < to) {
            val glass = mix(bg, tint, a)
            if (contrast(glass, effectiveInk(glass, ink)) >= TARGET) return a
            a += 0.02
        }
        return to
    }

    fun scores(b: Backdrops): InkScores {
        val tintBase = mix(b.mid, b.hor, 0.45)
        val lightTint = mix(Rgb.White, tintBase, 0.36)
        val darkTint = mix(GLASS_DARK, tintBase, 0.26)
        return InkScores(
            backdrops = b,
            lightTint = lightTint,
            darkTint = darkTint,
            darkInk = side(b, true, INK_DARK, lightTint, GA_LIGHT, mix(lightTint, Rgb.White, BUTTON_LIGHTER), GB_LIGHT),
            lightInk = side(b, false, INK_LIGHT, darkTint, GA_DARK, darkTint, GB_DARK),
        )
    }

    private fun side(b: Backdrops, underDark: Boolean, ink: Rgb, tint: Rgb, ga: Double, button: Rgb, gb: Double): InkSide {
        fun under(r: RegionColors) = if (underDark) r.underDarkInk else r.underLightInk
        val hero = under(b.hero)
        val alertBg = under(b.alert)
        val cardBg = under(b.card)
        val dockBg = under(b.dock)
        val heroContrast = contrast(hero, effectiveInk(hero, ink))
        val glass = max(needAlpha(alertBg, tint, ink, ga, 0.76), needAlpha(cardBg, tint, ink, ga, 0.76))
        val buttons = max(needAlpha(dockBg, button, ink, gb, 0.8), needAlpha(hero, button, ink, gb, 0.8))
        val infoBg = under(b.info)
        return InkSide(
            hero = heroContrast,
            glassOpacity = glass,
            buttonOpacity = buttons,
            needCards = needAlpha(cardBg, tint, ink, 0.0, 0.95),
            needAlerts = needAlpha(alertBg, tint, ink, 0.0, 0.95),
            needButtons = max(needAlpha(dockBg, button, ink, 0.0, 0.95), needAlpha(hero, button, ink, 0.0, 0.95)),
            score = min(heroContrast, 6.0) - 6 * (glass - ga),
            infoBackdrop = infoBg,
        )
    }

    /**
     * Палитра для положения переключателя [k]: 0 это тёмный текст на светлом стекле, 1 светлый на тёмном.
     * Промежуточные значения нужны для плавной смены; в середине стекло чуть плотнее, чтобы текст не терялся.
     */
    fun palette(q: InkScores, k: Double, floors: GlassFloors = GlassFloors.Mockup): SkyPalette {
        val d = q.darkInk
        val l = q.lightInk
        val ink = mix(INK_DARK, INK_LIGHT, k)
        val tint = mix(q.lightTint, q.darkTint, k)
        val buttonTint = mix(mix(q.lightTint, Rgb.White, BUTTON_LIGHTER), q.darkTint, k)
        val bump = sin(PI * k)
        val alertsAuto = lerp(d.glassOpacity, l.glassOpacity, k) + 0.06 * bump
        val buttonsFloor = floors.buttons
        val buttonsAuto = if (buttonsFloor == null) {
            lerp(d.buttonOpacity, l.buttonOpacity, k) + 0.05 * bump
        } else {
            max(buttonsFloor, lerp(d.needButtons, l.needButtons, k)) + 0.05 * bump
        }
        val cards = max(floors.cards, lerp(d.needCards, l.needCards, k))
        val under: (RegionColors) -> Rgb = { if (k < 0.5) it.underDarkInk else it.underLightInk }
        val b = q.backdrops
        fun readable(bg: Rgb, fill: Rgb, alpha: Double): Double {
            val glass = mix(bg, fill, alpha)
            return contrast(glass, effectiveInk(glass, ink))
        }
        fun onSurface(veil: Double): Double {
            val glass = mix(under(b.card), tint, cards)
            val shown = mix(glass, Rgb.White, veil)
            return contrast(shown, effectiveInk(shown, ink))
        }
        val accent = mix(Rgb(28.0, 86.0, 160.0), Rgb(170.0, 208.0, 250.0), k)
        val infoBackdrop = mix(d.infoBackdrop, l.infoBackdrop, k)
        return SkyPalette(
            ink = ink,
            ink2 = Rgba(ink, INK2_ALPHA),
            glass = Rgba(tint, cards),
            glassAlert = Rgba(tint, alertsAuto),
            buttonBackground = Rgba(buttonTint, buttonsAuto),
            buttonOn = Rgba(Rgb.White, lerp(0.8, 0.22, k)),
            sheen = Rgba(Rgb.White, lerp(SHEEN_LIGHT, SHEEN_SMOKY, k)),
            glassLine = Rgba(ink, 0.12),
            glassHighlight = Rgba(mix(Rgb.White, tint, 0.1), lerp(0.30, 0.10, k)),
            buttonHighlight = Rgba(Rgb.White, lerp(0.8, 0.2, k)),
            shadow = Rgba(mix(Rgb(20.0, 34.0, 56.0), Rgb(0.0, 0.0, 0.0), k), lerp(0.16, 0.34, k)),
            button2 = Rgba(ink, 0.2),
            accent = accent,
            accentSoft = Rgba(accent, 0.2),
            bar = mix(Rgb(46.0, 98.0, 142.0), Rgb(152.0, 202.0, 250.0), k),
            warning = mix(Rgb(192.0, 105.0, 45.0), Rgb(242.0, 186.0, 98.0), k),
            infoBackdrop = infoBackdrop,
            darkInk = k < 0.5,
            smoke = k,
            contrast = ContrastReport(
                hero = lerp(d.hero, l.hero, k),
                cards = readable(under(b.card), tint, cards),
                alerts = readable(under(b.alert), tint, alertsAuto),
                buttons = min(readable(under(b.dock), buttonTint, buttonsAuto), readable(b.hero.mean, buttonTint, buttonsAuto)),
                info = contrast(infoBackdrop, ink),
                nested = onSurface(SurfaceVeil.nested(k)),
                selected = onSurface(SurfaceVeil.selected(k)),
            ),
        )
    }
}

/**
 * Выбор цвета текста с задержкой: вариант меняется, только если другой лучше заметно (на 0,6 балла),
 * и переход идёт плавно (около трети секунды), чтобы текст не мигал при дрейфе облаков.
 */
internal class InkSwitch {
    /** Текущее положение переключателя: 0 тёмный текст, 1 светлый. */
    var position: Double = 0.0
        private set
    private var target: Double = 0.0
    private var started = false

    fun update(q: InkScores, seconds: Double): Double {
        val dark = q.darkInk.score
        val light = q.lightInk.score
        if (!started) {
            target = if (light > dark) 1.0 else 0.0
            position = target
            started = true
        } else if (target == 0.0 && light - dark > SWITCH_MARGIN) {
            target = 1.0
        } else if (target == 1.0 && dark - light > SWITCH_MARGIN) {
            target = 0.0
        }
        if (position != target) {
            val step = seconds * SWITCH_SPEED
            position = if (abs(target - position) <= step) target else position + sign(target - position) * step
        }
        return position
    }

    /** Выбранный вариант, к которому идёт переход. */
    val targetPosition: Double get() = target

    private companion object {
        const val SWITCH_MARGIN = 0.6
        const val SWITCH_SPEED = 3.2
    }
}

/**
 * Нижние пределы плотности стекла: карточек и кнопок с нижней панелью (пусто: как в макете). Выше предела стекло
 * уплотняется само там, где иначе текст не держит контраст 4,5 ([SkyTheme.needAlpha]).
 */
internal data class GlassFloors(val cards: Double, val buttons: Double?) {
    companion object {
        /** Как в макете: по ним сверены эталоны (golden.json). */
        val Mockup = GlassFloors(SkyTheme.CARDS_MIN_OPACITY, null)

        /** «Стекло: цвет сохранён»: плёнки нет там, где текст читается и так (Дима 02.12.2026). */
        val ColorKept = GlassFloors(0.0, 0.20)

        /** «Стекло: почти без плёнки»: лёгкая плёнка 8 % всегда. */
        val Thin = GlassFloors(0.08, 0.26)
    }
}
