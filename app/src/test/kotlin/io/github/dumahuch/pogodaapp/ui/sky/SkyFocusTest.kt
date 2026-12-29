package io.github.dumahuch.pogodaapp.ui.sky

import android.app.Application
import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// Стороны окна не делятся на четыре: так слой уменьшенного неба округляется, и щель по краю видна.
@Config(sdk = [36], qualifiers = "w101dp-h203dp-mdpi")
class SkyFocusTest {
    private val compose = createAndroidComposeRule<ComponentActivity>()

    private val activity = object : ExternalResource() {
        override fun before() {
            val app = ApplicationProvider.getApplicationContext<Application>()
            shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app.packageName, ComponentActivity::class.java.name))
        }
    }

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(activity).around(compose)

    /** Под чёрным «небом» белый фон: если размытое небо не доходит до края, край светлеет. */
    @Test
    fun softSkyReachesEveryEdge() {
        compose.setContent {
            Box(Modifier.fillMaxSize().background(Color.White)) {
                Box(Modifier.fillMaxSize().softSky(amount = { 1f }, darkInk = { false }).background(Color.Black))
            }
        }
        val picture = compose.onRoot().captureToImage().asAndroidBitmap()
        fun red(x: Int, y: Int) = android.graphics.Color.red(picture.getPixel(x, y))
        val x = picture.width / 2
        val y = picture.height / 2
        assertEquals("правый край", red(x, y).toFloat(), red(picture.width - 1, y).toFloat(), EDGE_TOLERANCE)
        assertEquals("нижний край", red(x, y).toFloat(), red(x, picture.height - 1).toFloat(), EDGE_TOLERANCE)
    }

    private companion object {
        /** Из 255: вуаль по высоте чуть меняется. */
        const val EDGE_TOLERANCE = 8f
    }
}
