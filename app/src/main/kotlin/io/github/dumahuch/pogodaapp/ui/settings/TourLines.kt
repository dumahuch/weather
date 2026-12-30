package io.github.dumahuch.pogodaapp.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.tour.NewsBook
import io.github.dumahuch.pogodaapp.ui.tour.LocalTour

/** Первые строки «О приложении»: пройти знакомство ещё раз и посмотреть, что нового. */
@Composable
internal fun TourLines() {
    val tour = LocalTour.current
    ActionOption(
        title = stringResource(R.string.about_tour_title),
        hint = stringResource(R.string.about_tour_text),
        enabled = true,
        accent = true,
        onClick = { tour?.start() },
    )
    ActionOption(
        title = stringResource(R.string.news_title),
        hint = stringResource(R.string.about_news_text, NewsBook.latest().version),
        enabled = true,
        accent = true,
        onClick = { tour?.openNews() },
    )
}
