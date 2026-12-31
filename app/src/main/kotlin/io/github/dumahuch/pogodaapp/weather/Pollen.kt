package io.github.dumahuch.pogodaapp.weather

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Виды пыльцы из обоих источников: индекс DWD по Германии ([dwdKey]) и модель CAMS по Европе ([camsKey]); null, если источник
 * вида не даёт. Порядок объявления совпадает с порядком названий в ресурсах (`pollen_kinds`) и менять его нельзя.
 */
enum class PollenKind(val dwdKey: String?, val camsKey: String?) {
    Hazel("Hasel", null),
    Alder("Erle", "alder_pollen"),
    Ash("Esche", null),
    Birch("Birke", "birch_pollen"),
    Grass("Graeser", "grass_pollen"),
    Rye("Roggen", null),
    Mugwort("Beifuss", "mugwort_pollen"),
    Ragweed("Ambrosia", "ragweed_pollen"),
    Olive(null, "olive_pollen"),
}

/**
 * Нагрузка пыльцой по шкале DWD: 0 нет, 1 слабая, 2 средняя, 3 высокая и промежуточные ступени «0-1», «1-2», «2-3».
 * Хранится в половинках ступени, от 0 до 6, чтобы всё считалось целыми числами.
 */
@JvmInline
value class PollenLevel(val halves: Int) : Comparable<PollenLevel> {
    init {
        require(halves in 0..MAX_HALVES) { "Ступень пыльцы вне шкалы: $halves" }
    }

    override fun compareTo(other: PollenLevel): Int = halves.compareTo(other.halves)

    /** Целая ступень, до которой нагрузка дошла полностью (0..3): для подписи и для заполненных точек. */
    val whole: Int get() = halves / 2

    /** Истина для промежуточной ступени («0-1», «1-2», «2-3»). */
    val isBetween: Boolean get() = halves % 2 == 1

    companion object {
        const val MAX_HALVES = 6

        /** Разбор записи DWD: «0», «0-1», «1», «1-2», «2», «2-3», «3». Остальное (в том числе «-1», «нет данных») даёт null. */
        fun parse(text: String?): PollenLevel? = when (text?.trim()) {
            "0" -> PollenLevel(0)
            "0-1" -> PollenLevel(1)
            "1" -> PollenLevel(2)
            "1-2" -> PollenLevel(3)
            "2" -> PollenLevel(4)
            "2-3" -> PollenLevel(5)
            "3" -> PollenLevel(6)
            else -> null
        }
    }
}

/**
 * Прогноз пыльцы: уровни на сегодня, завтра и послезавтра по каждому виду.
 * В Германии это файл DWD для одного из 27 районов: [regionKey] это `partregion_id`, а у районов без частей `region_id`.
 * «Сегодня» в файле это день выпуска [issued] (файл выходит раз в сутки около 11 часов по местному времени),
 * поэтому утром следующего дня до нового выпуска «завтра» из файла и есть сегодняшний день.
 * В остальной Европе это модель CAMS для самой точки ([regionKey] null).
 */
data class PollenForecast(
    val regionKey: Int?,
    val issued: LocalDate,
    private val levels: Map<PollenKind, List<PollenLevel?>>,
) {
    /** Виды, по которым источник вообще что-то дал: только о них можно сказать «нет». */
    val kinds: List<PollenKind> get() = DISPLAY_PRIORITY.filter { kind -> levels[kind]?.any { it != null } == true }

    /** Уровни на [date]; пусто, если файл не охватывает этот день (старше выпуска или дальше, чем на три дня). */
    fun on(date: LocalDate): Map<PollenKind, PollenLevel>? {
        val offset = ChronoUnit.DAYS.between(issued, date).toInt()
        if (offset !in 0 until DAYS_COVERED) return null
        val result = LinkedHashMap<PollenKind, PollenLevel>()
        for (kind in PollenKind.entries) {
            levels[kind]?.getOrNull(offset)?.let { result[kind] = it }
        }
        return result.takeIf { it.isNotEmpty() }
    }

    /**
     * Виды с нагрузкой на [date]: по убыванию нагрузки, при равенстве в порядке [DISPLAY_PRIORITY]. Пустой список, если
     * пыльцы нет ни у одного вида; null, если на этот день данных нет.
     */
    fun loaded(date: LocalDate): List<Pair<PollenKind, PollenLevel>>? {
        val day = on(date) ?: return null
        return DISPLAY_PRIORITY.mapNotNull { kind -> day[kind]?.takeIf { it.halves > 0 }?.let { kind to it } }
            .sortedByDescending { it.second }
    }

    /**
     * Последний день подряд начиная с [today], когда пыльцы нет ни у одного вида; null, если сегодня нагрузка есть или
     * данных на сегодня нет.
     */
    fun clearUntil(today: LocalDate): LocalDate? =
        generateSequence(today) { it.plusDays(1) }.takeWhile { loaded(it)?.isEmpty() == true }.lastOrNull()

    companion object {
        /** За сколько дней вперёд показываются уровни (столько даёт файл DWD): сегодня, завтра, послезавтра. */
        const val DAYS_COVERED = 3

        /** Порядок при равной нагрузке: сначала самые частые аллергены. */
        val DISPLAY_PRIORITY: List<PollenKind> = listOf(
            PollenKind.Birch,
            PollenKind.Grass,
            PollenKind.Mugwort,
            PollenKind.Ragweed,
            PollenKind.Olive,
            PollenKind.Alder,
            PollenKind.Hazel,
            PollenKind.Ash,
            PollenKind.Rye,
        )
    }
}
