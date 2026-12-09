package io.github.dumahuch.pogodaapp.sky

import io.github.dumahuch.pogodaapp.weather.Condition

/**
 * Как вид погоды меняет небо. Значения из таблицы макета.
 * [cloud] сколько неба закрыто облаками (0…1), [gray] насколько небо уходит в ровный серый,
 * [dark] насколько затемнено (гроза темнее всего), [fog] густота тумана (для цвета неба),
 * [wind] условная скорость ветра в км/ч: от неё зависит скорость дрейфа облаков,
 * [density] насколько густо лежат облака фона «Ди»: от почти чистого неба (0) до сплошной гряды (1), по ней [CloudLayout] выбирает число и размер облаков,
 * [darkShare] какая доля облаков «Ди» берётся с тёмного (грозового) листа: 0 все светлые, 1 все тёмные,
 * [deck] непрозрачность сплошной облачной пелены под отдельными облаками (0 нет, 1 небо затянуто целиком; решение Димы 02.12.2026:
 * при пасмурности без голубых просветов), [fogLow] насколько туман низкий (0 под облаками, 1 только у земли под ясным небом).
 * Облачность и ветер берутся настоящие, если известны (см. [of]); без них по таблице вида погоды.
 */
internal data class SkyWeather(
    val cloud: Double,
    val gray: Double,
    val dark: Double,
    val fog: Double,
    val wind: Double,
    val density: Double = 0.5,
    val darkShare: Double = if (dark >= 0.1) 1.0 else 0.0,
    val deck: Double = 0.0,
    val fogLow: Double = 0.0,
) {
    /**
     * Множитель цвета светлых облаков: при плотной облачности без осадков они темнеют до светло-серых (0,86 при сплошной;
     * Дима 07.11.2026: плотные серые облака, но не тёмные тучи; на 0,72 из step-29 ему всё ещё было темно). У грозовых облаков (доля [darkShare] 1) цвет не
     * меняется, у светлой погоды (серость меньше 0,12) тоже.
     */
    val cloudShade: Double get() = 1.0 - 0.14 * ((gray - 0.12) / 0.5).coerceIn(0.0, 1.0) * (1.0 - darkShare.coerceIn(0.0, 1.0))

    /**
     * Подъём яркости светлых облаков при малой и средней облачности (1,0…1,14; Дима 07.11.2026: «малооблачно» должно быть
     * белее). Лист светлых облаков в среднем серый (около 215 из 255), поэтому при ясном и переменном небе цвет умножается
     * на число больше единицы и обрезается белым; с серостью от 0,3 подъёма нет. У грозовых облаков (доля [darkShare] 1) его нет.
     */
    val cloudLift: Double get() = 1.0 + MAX_CLOUD_LIFT * (1.0 - (gray / LIFT_GRAY_END).coerceIn(0.0, 1.0)) * (1.0 - darkShare.coerceIn(0.0, 1.0))

    /**
     * Прозрачность диска солнца (0,2…1): на ясном небе 1, с серостью неба и туманом диск бледнеет, при сплошной облачности остаётся
     * бледное пятно (Дима 11.11.2026: в тумане и под облаками яркий диск не похож на настоящее небо). Свечение у картинки солнца
     * общее с диском и гаснет вместе с ним.
     */
    val sunAlpha: Double get() = ((1.0 - SUN_GRAY_FADE * ((gray - SUN_GRAY_START) / SUN_GRAY_SPAN).coerceIn(0.0, 1.0)) * (1.0 - SUN_FOG_FADE * fog.coerceIn(0.0, 1.0) * (1.0 - LOW_FOG_SUN * fogLow.coerceIn(0.0, 1.0)))).coerceAtLeast(MIN_SUN_ALPHA)

    companion object {
        private const val MAX_CLOUD_LIFT = 0.14
        private const val MIN_DRIFT_PERIOD = 25.0
        private const val SUN_GRAY_START = 0.1
        private const val SUN_GRAY_SPAN = 0.55
        private const val SUN_GRAY_FADE = 0.7
        private const val SUN_FOG_FADE = 0.6
        private const val LOW_FOG_SUN = 0.6
        private const val MIN_SUN_ALPHA = 0.2

        /** Туман лежит под сплошной облачностью: при любом проценте из прогноза облака считаются не реже, чем при этой доле неба. */
        private const val FOG_MIN_COVER = 0.9
        private const val LIFT_GRAY_END = 0.3

        /**
         * Небо для вида погоды [condition]. [precipitationMm] осадки текущего часа (мм): у дождя и снега от них зависит
         * густота облаков (морось против ливня); без них берётся средняя сила.
         * [cloudCoverPercent] облачность из прогноза: у ясного, переменного и пасмурного неба облака плавно следуют ей,
         * а не трём ступеням кода погоды (код 2 это 50–80 % неба, код 3 от 80 %). У тумана облака считаются так же, но не реже
         * [FOG_MIN_COVER], без процента как при сплошной облачности, облака только светлые (с 0.7.14); пелена под облаками есть (с 0.8.146), над низким
         * туманом небо по средним и высоким облакам и без пелены (см. [fogSky]). Остальные виды погоды определяет код, а облачность (если есть) решает только пелену: ливни с
         * просветами. [layers] ярусы облаков: перистые светлее и тоньше туч. [windKmh] ветер сейчас: от него скорость облаков.
         * [visibilityM] видимость: от неё густота тумана ([SkyFog.density]). [drizzle]: дождь это морось, небо [DRIZZLE].
         */
        fun of(
            condition: Condition,
            precipitationMm: Double? = null,
            cloudCoverPercent: Double? = null,
            layers: CloudLayers? = null,
            windKmh: Double? = null,
            visibilityM: Double? = null,
            drizzle: Boolean = false,
        ): SkyWeather {
            val cover = cloudCoverPercent?.div(100.0)
            val base = when {
                condition == Condition.Fog -> fogSky(cover, layers, visibilityM)
                cover != null && condition in COVER_CONDITIONS -> byCover(cover, layers)
                drizzle && condition == Condition.Rain -> DRIZZLE.copy(deck = deckOf(cover ?: 1.0, 0.0))
                else -> table(condition, precipitationMm, cover, layers)
            }
            return if (windKmh != null) base.copy(wind = windKmh.coerceIn(0.0, MAX_WIND_KMH)) else base
        }

        private fun table(condition: Condition, precipitationMm: Double?, cover: Double?, layers: CloudLayers?): SkyWeather {
            val strength = precipitationMm?.let { smooth(MIN_PRECIPITATION_MM, HEAVY_PRECIPITATION_MM, it) } ?: 0.5
            // Осадки идут из сплошных облаков; при ливнях с просветами (облачность из данных ниже) пелена тоньше.
            val wetDeck = deckOf(cover ?: 1.0, 0.0)
            return when (condition) {
                Condition.Clear -> SkyWeather(cloud = 0.14, gray = 0.0, dark = 0.0, fog = 0.0, wind = 8.0, density = 0.0)
                Condition.Partly -> SkyWeather(cloud = 0.45, gray = 0.18, dark = 0.04, fog = 0.0, wind = 14.0, density = 0.22)
                Condition.Cloudy -> SkyWeather(cloud = 0.95, gray = 0.62, dark = 0.12, fog = 0.0, wind = 16.0, density = 0.62, darkShare = 0.1, deck = 1.0)
                Condition.Rain -> SkyWeather(cloud = 1.0, gray = 0.72, dark = 0.22, fog = 0.08, wind = 22.0, density = 0.70 + 0.27 * strength, deck = wetDeck)
                Condition.Storm -> SkyWeather(cloud = 1.0, gray = 0.80, dark = 0.46, fog = 0.0, wind = 55.0, density = 1.0, deck = wetDeck)
                Condition.Snow -> SkyWeather(cloud = 0.95, gray = 0.70, dark = 0.06, fog = 0.15, wind = 14.0, density = 0.62 + 0.28 * strength, deck = wetDeck)
                Condition.Fog -> fogSky(cover, layers, null)
            }
        }

        /**
         * Туман: густота по видимости [visibilityM]. Под облаками (или без ярусов) облака не реже [FOG_MIN_COVER]; низкий туман
         * (над ним мало средних и высоких облаков, [SkyFog.ground]) лежит у земли, а небо над ним по средним и высоким облакам.
         */
        private fun fogSky(cover: Double?, layers: CloudLayers?, visibilityM: Double?): SkyWeather {
            val under = maxOf(cover ?: 1.0, FOG_MIN_COVER)
            val fog = SkyFog.density(visibilityM)
            val low = layers?.let { SkyFog.ground(it, fog) } ?: 0.0
            val above = layers?.let { 1 - (1 - it.mid.coerceIn(0.0, 1.0)) * (1 - it.high.coerceIn(0.0, 1.0)) } ?: under
            val skyLayers = layers?.let { if (low > 0) it.copy(low = it.low * (1 - low)) else it }
            val sky = byCover(under + (above - under) * low, skyLayers)
            // Под облаками туман лежит под сплошной пеленой (без ярусов она полная); над низким туманом небо без пелены.
            val deck = (if (layers == null) 1.0 else sky.deck) * (1 - low)
            return sky.copy(fog = fog, wind = FOG_WIND, darkShare = 0.0, deck = deck, fogLow = low)
        }

        /**
         * Морось идёт из низких слоистых облаков, часто при плохой видимости и тумане (AMS Glossary, «Drizzle»): небо ровно-серое,
         * облака сплошные, но светло-серые, как при пасмурности, а не грозовые тучи дождя; дымки больше, чем у дождя.
         */
        private val DRIZZLE = SkyWeather(cloud = 1.0, gray = 0.72, dark = 0.12, fog = 0.2, wind = 14.0, density = 0.70, darkShare = 0.1)

        /** Сильнее этого ветра облака быстрее не плывут, км/ч. */
        private const val MAX_WIND_KMH = 100.0

        /** Пелена появляется с этой облачности и затягивает небо целиком к [DECK_FULL]. */
        const val DECK_FROM = 0.85
        const val DECK_FULL = 0.95

        /** Высокие (перистые) облака в густоту отдельных облаков идут с этим весом: они тонкие и светлые. */
        private const val HIGH_WEIGHT = 0.4

        /** Пелена из одних высоких облаков: светлая дымка не плотнее этого. */
        private const val HAZE_MAX = 0.45
        private const val FOG_WIND = 4.0

        /** Виды погоды без осадков, у которых облака считаются по проценту облачности. */
        private val COVER_CONDITIONS = setOf(Condition.Clear, Condition.Partly, Condition.Cloudy)

        /**
         * Небо при облачности [cover] (доля неба 0…1) без осадков. Точки подобраны так, чтобы около 65 % давали
         * густоту выше прежнего «малооблачно» (0,22), а от 80 % небо было не реже прежнего «облачно» (0,62);
         * с step-29 облака плотные светло-серые (см. [cloudShade]): грозовой лист идёт только в одном из десяти облаков при
         * сплошной облачности, затемнение неба почти нет (решение Димы 07.11.2026).
         */
        private fun byCover(cover: Double, layers: CloudLayers? = null): SkyWeather {
            val c = cover.coerceIn(0.0, 1.0)
            // С ярусами: серость и тучи от плотных облаков (низкие и средние), перистые добавляют только светлые облака и дымку.
            val thick = layers?.thick?.coerceAtMost(c) ?: c
            val g = thick + (c - thick) * HIGH_WEIGHT
            return SkyWeather(
                cloud = curve(g, 0.0 to 0.10, 0.2 to 0.20, 0.5 to 0.42, 0.8 to 0.88, 1.0 to 0.97),
                gray = curve(thick, 0.0 to 0.0, 0.5 to 0.12, 0.8 to 0.55, 1.0 to 0.66),
                dark = curve(thick, 0.0 to 0.0, 0.5 to 0.02, 0.8 to 0.04, 1.0 to 0.05),
                fog = 0.0,
                wind = 8.0 + 8.0 * c,
                density = curve(g, 0.0 to 0.0, 0.2 to 0.08, 0.5 to 0.30, 0.8 to 0.58, 1.0 to 0.72),
                darkShare = curve(thick, 0.0 to 0.0, 0.9 to 0.0, 1.0 to 0.1),
                deck = deckOf(g, c - thick),
            )
        }

        /**
         * Пелена при облачности [cover] (с учётом веса перистых): от [DECK_FROM] до [DECK_FULL] просветы закрываются; [high] доля
         * одних высоких облаков: они дают светлую дымку до [HAZE_MAX], даже когда отдельных облаков мало.
         */
        private fun deckOf(cover: Double, high: Double): Double {
            val solid = smooth(DECK_FROM, DECK_FULL, cover)
            val haze = HAZE_MAX * smooth(0.4, 1.0, high)
            return maxOf(solid, haze)
        }

        /** Значение ломаной по точкам [points] (x по возрастанию) в [x]. */
        private fun curve(x: Double, vararg points: Pair<Double, Double>): Double {
            if (x <= points.first().first) return points.first().second
            for (i in 1 until points.size) {
                val (x1, y1) = points[i]
                if (x <= x1) {
                    val (x0, y0) = points[i - 1]
                    return y0 + (y1 - y0) * (x - x0) / (x1 - x0)
                }
            }
            return points.last().second
        }

        /** Осадки часа (мм), с которых считается морось, и при которых дождь или снег уже сильные (плотность облаков больше не растёт). */
        const val MIN_PRECIPITATION_MM = 0.1
        const val HEAVY_PRECIPITATION_MM = 4.0
    }

    /**
     * Сколько секунд длится один период покачивания облаков: ветер ускоряет дрейф (в штиль 150 с, 20 км/ч вдвое быстрее,
     * 80 км/ч впятеро), но не быстрее [MIN_DRIFT_PERIOD] (при урагане облака не мельтешат).
     */
    val driftPeriodSeconds: Double get() = maxOf(MIN_DRIFT_PERIOD, 150.0 / (1.0 + wind.coerceAtLeast(0.0) / 20.0))
}
