package io.github.dumahuch.pogodaapp.layout

import android.app.Application
import android.content.ComponentName
import android.graphics.BitmapFactory
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.dumahuch.pogodaapp.ui.components.BlurTint
import io.github.dumahuch.pogodaapp.ui.components.GlassBlur
import io.github.dumahuch.pogodaapp.ui.components.SkyBlur
import io.github.dumahuch.pogodaapp.ui.components.skyBlurBehind
import io.github.dumahuch.pogodaapp.ui.components.skyBlurSource
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Общее размытое небо (шаг 271): под карточкой полосы неба смешаны и стоят на своём месте, рядом с ней небо чёткое.
 * Слева половина неба чёрно-белая в полоску, справа сплошной серый: по нему видно, что карточка взяла свой кусок.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w400dp-h400dp-mdpi")
class SkyBlurRenderTest {
    @get:Rule
    val rule = createEmptyComposeRule()

    @Before
    fun registerActivity() {
        System.setProperty("robolectric.pixelCopyRenderMode", "hardware")
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app.packageManager)
            .addActivityIfNotPresent(ComponentName(app.packageName, ComponentActivity::class.java.name))
    }

    @Test
    fun cardsTakeTheirPieceOfOneBlurredSky() {
        val file = File("build/layout").apply { mkdirs() }.resolve("sky-blur.png")
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    val graphics = LocalGraphicsContext.current
                    val density = LocalDensity.current
                    val blur = remember(graphics, density) { SkyBlur(graphics) }
                    val style = remember { GlassBlur.style(0f, color = false, grain = false) }
                    Box(Modifier.fillMaxSize()) {
                        Box(Modifier.fillMaxSize().skyBlurSource(blur, style).drawBehind { sky() })
                        Box(Modifier.offset(40.dp, 40.dp).size(100.dp, 100.dp).skyBlurBehind(blur, BlurTint.Card))
                        Box(Modifier.offset(260.dp, 200.dp).size(100.dp, 100.dp).skyBlurBehind(blur, BlurTint.Card))
                    }
                }
            }
            rule.waitForIdle()
            rule.onRoot().captureRoboImage(file.path)
        }
        val shot = checkNotNull(BitmapFactory.decodeFile(file.path))
        fun light(x: Int, y: Int) = shot.getPixel(x, y) and 0xFF
        val inside = (60..120).map { light(90, it) }
        val outside = (160..220).map { light(90, it) }
        assertTrue("небо рядом с карточкой осталось чётким: $outside", outside.max() - outside.min() > 200)
        assertTrue("под карточкой небо размыто: $inside", inside.max() - inside.min() < 40)
        assertEquals("чёрное и белое смешались поровну", 128, inside.average().toInt(), 15)
        assertEquals("под правой карточкой свой кусок неба", GREY, light(310, 250), 3)
    }

    private fun assertEquals(message: String, expected: Int, actual: Int, delta: Int) =
        assertEquals(message, expected.toFloat(), actual.toFloat(), delta.toFloat())

    private fun androidx.compose.ui.graphics.drawscope.DrawScope.sky() {
        drawRect(Color.White)
        var y = 0f
        while (y < size.height) {
            drawRect(Color.Black, Offset(0f, y), Size(size.width / 2, STRIPE))
            y += STRIPE * 2
        }
        drawRect(Color(GREY, GREY, GREY), Offset(size.width / 2, 0f), Size(size.width / 2, size.height))
    }

    private companion object {
        const val STRIPE = 4f
        const val GREY = 90
    }
}
