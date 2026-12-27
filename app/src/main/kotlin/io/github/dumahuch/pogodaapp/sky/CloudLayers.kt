package io.github.dumahuch.pogodaapp.sky

/** Облачность по ярусам, доли неба 0…1: низкие (до 3 км), средние (3–8 км), высокие (выше 8 км, перистые). */
internal data class CloudLayers(val low: Double, val mid: Double, val high: Double) {
    /** Плотные облака (низкие и средние вместе): серое небо и тучи. */
    val thick: Double get() = 1 - (1 - low.coerceIn(0.0, 1.0)) * (1 - mid.coerceIn(0.0, 1.0))

    /** Общая облачность, если бы ярусы не перекрывались по-разному. */
    val total: Double get() = 1 - (1 - thick) * (1 - high.coerceIn(0.0, 1.0))

    companion object {
        /** Ярусы из процентов прогноза; без любого из них null. */
        fun ofPercent(low: Int?, mid: Int?, high: Int?): CloudLayers? =
            if (low == null || mid == null || high == null) null else CloudLayers(low / 100.0, mid / 100.0, high / 100.0)
    }
}
