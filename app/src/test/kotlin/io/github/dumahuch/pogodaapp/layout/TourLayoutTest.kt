package io.github.dumahuch.pogodaapp.layout

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.tour.NewsBook
import io.github.dumahuch.pogodaapp.tour.TourStep
import io.github.dumahuch.pogodaapp.tour.TourTarget
import io.github.dumahuch.pogodaapp.ui.components.Scene
import io.github.dumahuch.pogodaapp.ui.components.SceneAction
import io.github.dumahuch.pogodaapp.ui.components.SceneCard
import io.github.dumahuch.pogodaapp.ui.map.FrameStatus
import io.github.dumahuch.pogodaapp.ui.map.MapLayer
import io.github.dumahuch.pogodaapp.ui.tour.LocalTourAnchors
import io.github.dumahuch.pogodaapp.ui.tour.NewsCard
import io.github.dumahuch.pogodaapp.ui.tour.TipCard
import io.github.dumahuch.pogodaapp.ui.tour.TourAnchors
import io.github.dumahuch.pogodaapp.ui.tour.TourShow
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Карточки знакомства и «Что нового» по сетке окон, шрифтов и языков, и метки подсказок на «Карте»: сама она на компьютере не открывается. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class TourLayoutTest : LayoutTestBase() {
    @Test
    fun cardsRussian() = runCards("ru")

    @Test
    fun cardsGerman() = runCards("de")

    @Test
    fun cardsEnglish() = runCards("en")

    private fun runCards(language: String) {
        for (step in TourStep.entries) {
            runGrid("tour-${step.name}", language) {
                Card { TipCard(TourShow.Tip(TourStep.entries, step.ordinal), painterResource(R.drawable.widget_preview), {}, {}, {}) }
            }
        }
        runGrid("tour-news", language) { Card { NewsCard(NewsBook.latest(), {}, {}) } }
        runGrid("tour-offer", language) {
            Card {
                SceneCard(
                    Scene.Welcome,
                    stringResource(R.string.tour_offer_title),
                    stringResource(R.string.tour_offer_text),
                    primary = SceneAction(stringResource(R.string.tour_offer_yes)) {},
                    secondary = SceneAction(stringResource(R.string.tour_offer_no)) {},
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                )
            }
        }
    }

    @Composable
    private fun Card(content: @Composable () -> Unit) =
        Box(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp), contentAlignment = Alignment.BottomCenter) { content() }

    /** Во всех раскладках карты (кнопки столбцом, в ряд, с карточкой «Радар молчит») подсказкам есть что показать. */
    @Test
    fun theMapHasPlacesForBothTips() {
        for (rain in listOf(FrameStatus.Ready, FrameStatus.Failed)) {
            val anchors = TourAnchors()
            runGrid(
                "tour-map",
                "ru",
                extra = { _, _ -> listOf(TourTarget.MapLayers, TourTarget.MapTime).filter { anchors.spot(it) == null }.map { LayoutFinding("NO ANCHOR", it.name) } },
            ) {
                CompositionLocalProvider(LocalTourAnchors provides anchors) { LayoutScreens.Map(MapLayer.RainOnly, rain) }
            }
        }
    }
}
