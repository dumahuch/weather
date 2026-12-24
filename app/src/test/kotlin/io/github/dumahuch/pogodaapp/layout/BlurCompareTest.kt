package io.github.dumahuch.pogodaapp.layout

import android.app.Application
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazePerformanceMode
import dev.chrisbanes.haze.LocalHazePerformanceMode
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import io.github.dumahuch.pogodaapp.ui.components.BlurTint
import io.github.dumahuch.pogodaapp.ui.components.GlassBlur
import io.github.dumahuch.pogodaapp.ui.components.SkyBlur
import io.github.dumahuch.pogodaapp.ui.components.SkyBlurStyle
import io.github.dumahuch.pogodaapp.ui.components.skyBlurBehind
import io.github.dumahuch.pogodaapp.ui.components.skyBlurSource
import java.io.File
import kotlin.math.abs
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Только проба 271: старое размытие (Haze) и новое (SkyBlur) на одной картинке, разница в точках. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w400dp-h800dp-560dpi")
class BlurCompareTest {
    @get:Rule
    val rule = createEmptyComposeRule()

    @Before
    fun registerActivity() {
        System.setProperty("robolectric.pixelCopyRenderMode", "hardware")
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app.packageName, ComponentActivity::class.java.name))
    }

    @Test
    fun compare() {
        val out = File("build/layout").apply { mkdirs() }
        val old = shot(File(out, "blur-old.png"), old = true)
        val new = shot(File(out, "blur-new.png"), old = false)
        for ((name, box) in listOf("card" to intArrayOf(80, 150, 1300, 1100), "button" to intArrayOf(80, 1600, 1300, 1800))) {
            var sum = 0L
            var worst = 0
            var n = 0
            var signed = 0L
            for (y in box[1] + 30 until box[3] - 30 step 3) for (x in box[0] + 30 until box[2] - 30 step 3) {
                val a = old.getPixel(x, y)
                val b = new.getPixel(x, y)
                for (shift in intArrayOf(0, 8, 16)) {
                    val d = (b shr shift and 0xFF) - (a shr shift and 0xFF)
                    sum += abs(d); signed += d; n++
                    if (abs(d) > worst) worst = abs(d)
                }
            }
            println("BLURCMP $name mean=${sum.toDouble() / n} shift=${signed.toDouble() / n} worst=$worst of 255")
        }
    }

    private fun shot(file: File, old: Boolean): Bitmap {
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    val card = Modifier.offset(80.px, 150.px).size(1220.px, 950.px)
                    val button = Modifier.offset(80.px, 1600.px).size(1220.px, 200.px)
                    Box(Modifier.fillMaxSize()) {
                        if (old) {
                            val state = rememberHazeState()
                            CompositionLocalProvider(LocalHazePerformanceMode provides HazePerformanceMode.Balanced) {
                                Box(Modifier.fillMaxSize().hazeSource(state).drawBehind { sky() })
                                Box(card.hazeBlur(input = HazeInput.Sources(state), style = GlassBlur.card(0.5f, vivid = true)))
                                Box(button.hazeBlur(input = HazeInput.Sources(state), style = GlassBlur.Button))
                            }
                        } else {
                            val graphics = LocalGraphicsContext.current
                            val blur = remember { SkyBlur(graphics) }
                            val style = remember {
                                SkyBlurStyle(
                                    ColorFilter.colorMatrix(GlassBlur.colorMatrix(GlassBlur.saturation(0.5f) + GlassBlur.VIVID_EXTRA, GlassBlur.brightness(0.5f))),
                                    ColorFilter.colorMatrix(GlassBlur.colorMatrix(1.6f, 1f)),
                                    GlassBlur.NOISE,
                                )
                            }
                            Box(Modifier.fillMaxSize().skyBlurSource(blur, style).drawBehind { sky() })
                            Box(card.skyBlurBehind(blur, BlurTint.Card))
                            Box(button.skyBlurBehind(blur, BlurTint.Button))
                        }
                    }
                }
            }
            rule.waitForIdle()
            rule.onRoot().captureRoboImage(file.path)
        }
        return BitmapFactory.decodeFile(file.path)
    }

    private val Int.px get() = (this / 3.5f).dp

    private fun DrawScope.sky() {
        drawRect(Brush.verticalGradient(listOf(Color(0xFF3D84D7), Color(0xFF8EC2F8), Color(0xFFE6B98A), Color(0xFF6D4B44))))
        for (i in 0 until 40) {
            drawCircle(Color(0xCCF2F4F8), 40f + i * 7 % 90, Offset((i * 397 % 1400).toFloat(), (i * 211 % 2700).toFloat()))
            drawLine(Color(0xFF2B3440), Offset((i * 131 % 1400).toFloat(), 0f), Offset((i * 131 % 1400) + 60f, 2800f), 5f)
        }
    }
}
