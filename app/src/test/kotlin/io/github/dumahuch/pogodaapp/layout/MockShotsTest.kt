package io.github.dumahuch.pogodaapp.layout

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.dumahuch.pogodaapp.ui.home.HomeActions
import io.github.dumahuch.pogodaapp.ui.home.HomeScreen
import io.github.dumahuch.pogodaapp.ui.home.mockStripExtra
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class MockShotsTest : LayoutTestBase() {
    @Test
    fun mockHome() {
        mockStripExtra = 170f
        try {
            runGrid("mock-home", "ru") { HomeScreen(LayoutFixtures.content(), false, false, HomeActions({}, {}, {}, {})) }
        } finally {
            mockStripExtra = 0f
        }
    }
}
