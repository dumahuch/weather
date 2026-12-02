package io.github.dumahuch.pogodaapp.sky

/**
 * Непрозрачная плита вместо стекла (настройка «Заливка карточек», решение Димы 02.12.2026): светлая с тёмным текстом или
 * тёмная со светлым, на любом небе, без размытия. Цвета текста, акцента, полос и тени те же, что у стекла при том же
 * положении переключателя текста ([SkyTheme.palette] при k = 0 или 1); меняются только заливка и то, что на светлой
 * плите иначе не видно: вложенные поверхности, выбранная вкладка и кромка темнее, а не светлее.
 * Цвета плит взяты из макета 02.12.2026 (claude/topics/no-blur.md).
 */
internal object GlassPlate {
    val LIGHT = Rgb(246.0, 248.0, 251.0)
    val DARK = Rgb(23.0, 30.0, 48.0)

    /** Вложенная поверхность, выбранное и его кромка на светлой плите: вуаль цвета текста (белая на белом не видна). */
    const val LIGHT_NESTED = 0.06
    const val LIGHT_SELECTED = 0.10
    const val LIGHT_SELECTED_LINE = 0.20

    /** Выбранная вкладка нижней панели на светлой плите: вуаль цвета текста. */
    const val LIGHT_BUTTON_ON = 0.09

    /** Плита [dark] (тёмная) или светлая. */
    fun palette(dark: Boolean): SkyPalette {
        val k = if (dark) 1.0 else 0.0
        val plate = if (dark) DARK else LIGHT
        val ink = if (dark) SkyTheme.INK_LIGHT else SkyTheme.INK_DARK
        val fill = Rgba(plate, 1.0)
        val accent = mix(Rgb(28.0, 86.0, 160.0), Rgb(170.0, 208.0, 250.0), k)
        val readable = contrast(plate, SkyTheme.effectiveInk(plate, ink))
        return SkyPalette(
            ink = ink,
            ink2 = Rgba(ink, SkyTheme.INK2_ALPHA),
            glass = fill,
            glassAlert = fill,
            buttonBackground = fill,
            buttonOn = if (dark) Rgba(Rgb.White, 0.22) else Rgba(ink, LIGHT_BUTTON_ON),
            sheen = Rgba(Rgb.White, lerp(0.2, 0.07, k)),
            glassLine = Rgba(ink, 0.12),
            glassHighlight = Rgba(mix(Rgb.White, plate, 0.1), lerp(0.30, 0.10, k)),
            buttonHighlight = Rgba(Rgb.White, lerp(0.8, 0.2, k)),
            shadow = Rgba(mix(Rgb(20.0, 34.0, 56.0), Rgb(0.0, 0.0, 0.0), k), lerp(0.16, 0.34, k)),
            button2 = Rgba(ink, 0.2),
            accent = accent,
            accentSoft = Rgba(accent, 0.2),
            bar = mix(Rgb(46.0, 98.0, 142.0), Rgb(152.0, 202.0, 250.0), k),
            warning = mix(Rgb(192.0, 105.0, 45.0), Rgb(242.0, 186.0, 98.0), k),
            infoBackdrop = plate,
            darkInk = !dark,
            smoke = k,
            contrast = ContrastReport(
                hero = readable,
                cards = readable,
                alerts = readable,
                buttons = readable,
                info = contrast(plate, ink),
                nested = onSurface(plate, ink, dark, nested(dark)),
                selected = onSurface(plate, ink, dark, selected(dark)),
            ),
        )
    }

    /** Вложенная поверхность на плите: на тёмной белая вуаль (как у стекла ночью), на светлой вуаль цвета текста. */
    fun nested(dark: Boolean): Double = if (dark) SurfaceVeil.nested(1.0) else LIGHT_NESTED

    fun selected(dark: Boolean): Double = if (dark) SurfaceVeil.selected(1.0) else LIGHT_SELECTED

    /** Контраст вторичного текста на поверхности с вуалью [veil] поверх плиты. */
    private fun onSurface(plate: Rgb, ink: Rgb, dark: Boolean, veil: Double): Double {
        val shown = mix(plate, if (dark) Rgb.White else ink, veil)
        return contrast(shown, SkyTheme.effectiveInk(shown, ink))
    }
}
