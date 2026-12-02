package io.github.dumahuch.pogodaapp.ui.components

import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import io.github.dumahuch.pogodaapp.settings.CardFill
import io.github.dumahuch.pogodaapp.sky.GlassFloors
import io.github.dumahuch.pogodaapp.sky.GlassPlate
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.PogodaPalette
import io.github.dumahuch.pogodaapp.ui.sky.toUi

/** Цвета непрозрачной плиты: светлой и тёмной (`GlassPlate`), считаются один раз. */
private val LightPlate: PogodaPalette by lazy { GlassPlate.palette(dark = false).toUi().copy(solid = true) }
private val DarkPlate: PogodaPalette by lazy { GlassPlate.palette(dark = true).toUi().copy(solid = true) }

/**
 * Цвета для карточек, кнопок и нижней панели при заливке [fill]: у стекла это цвета неба [this] как есть, у плиты свои,
 * не зависящие от неба. Текст на самом небе (температура, заголовки страниц) по-прежнему берёт цвета неба.
 */
internal fun PogodaPalette.forCards(fill: CardFill): PogodaPalette = when (fill) {
    CardFill.Glass, CardFill.GlassThin -> this
    CardFill.SolidLight -> LightPlate
    CardFill.SolidDark -> DarkPlate
}

/** Нижние пределы плотности стекла для заливки [CardFill]; у плит не нужны (их цвета свои), там как у стекла по умолчанию. */
internal val CardFill.floors: GlassFloors
    get() = if (this == CardFill.GlassThin) GlassFloors.Thin else GlassFloors.ColorKept

/** Непрозрачная плита вместо стекла: размытия нет, текст на ней берёт цвета плиты ([OnGlass]). */
val Glass.solid: Boolean get() = palette.solid

/** Цвета неба, пока внутри [OnGlass] действуют цвета плиты: их возвращает [OnSky]. Вне плиты пусто. */
private val LocalSkyColors = compositionLocalOf<PogodaPalette?> { null }

/**
 * Содержимое, которое лежит на стекле [glass] (карточка, кнопка, панель, столбец карточек страницы). На стекле ничего не
 * меняется: цвета те же, что у неба. На непрозрачной плите текст, значки и вложенные поверхности внутри берут цвета плиты,
 * иначе светлый текст ночного неба лёг бы на светлую плиту. Вложенные [OnGlass] ничего не добавляют.
 */
@Composable
fun OnGlass(glass: Glass, content: @Composable () -> Unit) {
    if (glass.solid && LocalSkyColors.current == null) {
        CompositionLocalProvider(
            LocalSkyColors provides LocalPogodaPalette.current,
            LocalPogodaPalette provides glass.palette,
            LocalContentColor provides glass.palette.ink,
            content = content,
        )
    } else {
        content()
    }
}

/** То, что внутри [OnGlass] лежит прямо на небе (пояснение под карточками): цвета неба. Вне плиты ничего не меняет. */
@Composable
fun OnSky(content: @Composable () -> Unit) {
    val sky = LocalSkyColors.current
    if (sky != null) {
        CompositionLocalProvider(
            LocalSkyColors provides null,
            LocalPogodaPalette provides sky,
            LocalContentColor provides sky.ink,
            content = content,
        )
    } else {
        content()
    }
}
