package io.github.dumahuch.pogodaapp.weather

/**
 * Где какие данные есть. Германия определяется по районам DWD ([io.github.dumahuch.pogodaapp.location.PollenRegionLocator]):
 * только там работают предупреждения, радар, карта и «скоро дождь». Вне Германии, но в области европейской модели CAMS
 * есть пыльца. Дальше пыльцы нет.
 */
enum class Area { Germany, Europe, Elsewhere }

object Coverage {
    /**
     * Область европейской модели CAMS: 25° з. д. – 45° в. д., 30–72° с. ш.
     * (https://ads.atmosphere.copernicus.eu/datasets/cams-europe-air-quality-forecasts).
     */
    fun inCamsEurope(latitude: Double, longitude: Double): Boolean =
        latitude in 30.0..72.0 && longitude in -25.0..45.0
}
