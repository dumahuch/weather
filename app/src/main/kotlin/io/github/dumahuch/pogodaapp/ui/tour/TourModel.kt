package io.github.dumahuch.pogodaapp.ui.tour

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.ViewModel
import io.github.dumahuch.pogodaapp.tour.Greeter
import io.github.dumahuch.pogodaapp.tour.Greeting
import io.github.dumahuch.pogodaapp.tour.News
import io.github.dumahuch.pogodaapp.tour.NewsBook
import io.github.dumahuch.pogodaapp.tour.TourFacts
import io.github.dumahuch.pogodaapp.tour.TourScene
import io.github.dumahuch.pogodaapp.tour.TourStep
import io.github.dumahuch.pogodaapp.tour.tourSteps

/** Что лежит поверх приложения: предложение знакомства, «Что нового» или подсказка. */
internal sealed interface TourShow {
    data object Offer : TourShow

    data class Novelty(val news: News) : TourShow

    /** Подсказка [index] из [steps]. */
    data class Tip(val steps: List<TourStep>, val index: Int) : TourShow {
        val step: TourStep get() = steps[index]
        val last: Boolean get() = index == steps.lastIndex
    }
}

/**
 * Знакомство с приложением и «Что нового». Живёт в модели окна: раскладушка, которую раскрыли посреди показа, продолжает с
 * той же подсказки. Экраны открывает [io.github.dumahuch.pogodaapp.ui.PogodaApp] по [scene], рисует [TourLayer].
 */
@Stable
internal class TourModel(private val greeter: Greeter) : ViewModel() {
    var show by mutableStateOf<TourShow?>(null)
        private set

    /** Показ кончился: приложение ещё должно вернуться на «Главную». */
    var returning by mutableStateOf(false)
        private set

    /** Какой экран должен быть открыт; пусто, когда приложением управляет человек. */
    val scene: TourScene? get() = (show as? TourShow.Tip)?.step?.scene ?: TourScene.Home.takeIf { returning }

    /** «Главная» с погодой на виду и ничем не занята: можно встречать. */
    var calm by mutableStateOf(false)

    var facts = TourFacts()

    /** Встречает человека, если есть чем; о том, что встретили, помнит сразу. */
    fun greet() {
        if (show != null) return
        val greeting = greeter.next()
        greeter.greeted()
        show = when (greeting) {
            null -> return
            Greeting.Tour -> TourShow.Offer
            is Greeting.Updated -> TourShow.Novelty(greeting.news)
        }
    }

    fun start() = open(tourSteps(facts), 0)

    fun open(steps: List<TourStep>, index: Int) {
        returning = false
        show = TourShow.Tip(steps, index)
    }

    fun openNews() {
        show = TourShow.Novelty(NewsBook.latest())
    }

    fun next() = move(1)

    /** На шаг назад; с первой подсказки показ закрывается. */
    fun back() = move(-1)

    private fun move(by: Int) {
        val tip = show as? TourShow.Tip ?: return
        val index = tip.index + by
        if (index in tip.steps.indices) show = tip.copy(index = index) else close()
    }

    fun close() {
        returning = show is TourShow.Tip
        show = null
    }

    /** Приложение вернулось на «Главную». */
    fun returned() {
        returning = false
    }

    /** Человек пришёл по уведомлению: показ уходит и никуда не возвращает. */
    fun drop() {
        show = null
        returning = false
    }
}

internal val LocalTour = staticCompositionLocalOf<TourModel?> { null }
