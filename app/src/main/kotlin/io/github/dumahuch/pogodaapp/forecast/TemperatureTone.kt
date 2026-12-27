package io.github.dumahuch.pogodaapp.forecast

import io.github.dumahuch.pogodaapp.map.TemperatureField
import io.github.dumahuch.pogodaapp.map.colorOnScale

/**
 * Цвет градусов на полосках недели: та же шкала, что на «Карте» ([TemperatureField]), чтобы один цвет значил одну
 * температуру во всём приложении (макет, доска 3). На светлом стекле яркие цвета карты теряются, поэтому днём те же
 * оттенки темнее.
 */
object TemperatureTone {
    private val DayStops: List<Pair<Double, Int>> = listOf(
        -30.0 to 0x4B3493,
        -20.0 to 0x3F50BE,
        -10.0 to 0x3A79CD,
        -2.0 to 0x3A97D2,
        0.0 to 0x359DBE,
        4.0 to 0x30A393,
        9.0 to 0x4CA750,
        14.0 to 0x93AC30,
        19.0 to 0xD9AE1E,
        24.0 to 0xE69129,
        28.0 to 0xE36F2C,
        30.0 to 0xDB582E,
        32.0 to 0xCF422E,
        36.0 to 0xAA232D,
        42.0 to 0x741030,
    )

    /** Цвет RGB для [celsius] на светлом небе ([onLight]) или на тёмном. */
    fun of(celsius: Double, onLight: Boolean): Int =
        if (onLight) colorOnScale(DayStops, celsius) else TemperatureField.colorOf(celsius)
}
