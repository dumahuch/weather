package io.github.dumahuch.pogodaapp.launch

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.dumahuch.pogodaapp.MainActivity
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import java.io.File
import java.time.Duration
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * Запускает настоящее окно приложения и пользуется им: ждёт надписей, нажимает, уходит назад. Время окна идёт кадрами по
 * 16 мс: бесконечные движения неба и дождя не дают ждать «пока всё успокоится», как это делает обычная проверка Compose.
 * Любая ошибка на главном потоке роняет проверку сама, ошибки остальных потоков собираются в [failures].
 */
internal class AppRobot : AutoCloseable {
    val failures = ConcurrentLinkedQueue<Throwable>()
    private val before = Thread.getDefaultUncaughtExceptionHandler()
    private val controller: ActivityController<MainActivity>

    init {
        Thread.setDefaultUncaughtExceptionHandler { _, error -> failures += error }
        controller = Robolectric.buildActivity(MainActivity::class.java).setup()
    }

    /** Ждёт, пока на экране не появится [text] (надпись или описание целиком либо их часть). */
    fun waitFor(text: String) = waitUntil("«$text»") { find(text) != null }

    fun waitGone(text: String) = waitUntil("«$text» ушло") { find(text) == null }

    fun waitForHeading(title: String) = waitUntil("страница «$title»") {
        nodes().any { it.config.getOrNull(SemanticsProperties.Heading) != null && title in it.words() }
    }

    fun has(text: String): Boolean = find(text) != null

    fun click(text: String) {
        waitUntil("кнопка «$text»") { button(text) != null }
        val action = button(text)?.config?.getOrNull(SemanticsActions.OnClick)?.action ?: error("«$text» не нажимается")
        action()
        frames(2)
    }

    fun back() {
        controller.get().onBackPressedDispatcher.onBackPressed()
        frames(2)
    }

    /** Приложение ушло с экрана и вернулось. */
    fun leaveAndReturn() {
        controller.pause().stop()
        frames(5)
        controller.start().resume()
        frames(5)
    }

    /** Рисует окно целиком: ошибки шейдеров, картинок и слоёв видны только при рисовании. */
    fun draw(name: String) {
        controller.get().window.decorView.captureRoboImage(File("build/launch", "$name.png"))
        frames(2)
    }

    fun frames(count: Int) = repeat(count) {
        shadowOf(Looper.getMainLooper()).idleFor(FRAME)
        // Сеть и файлы живут на настоящих потоках: им нужно настоящее время.
        Thread.sleep(REAL_PAUSE_MS)
    }

    private fun waitUntil(what: String, ready: () -> Boolean) {
        val deadline = System.nanoTime() + TIMEOUT.toNanos()
        while (!ready()) {
            failures.peek()?.let { throw AssertionError("ошибка в фоне, пока ждали $what", it) }
            check(System.nanoTime() < deadline) { "не дождались: $what. На экране: ${nodes().map { it.words() }.filter { it.isNotBlank() }}. Спросили: ${FakeWeb.asked}" }
            frames(1)
        }
    }

    private fun find(text: String): SemanticsNode? = nodes().firstOrNull { text in it.words() }

    private fun button(text: String): SemanticsNode? =
        nodes().filter { it.config.getOrNull(SemanticsActions.OnClick) != null && text in it.words() }.minByOrNull { it.words().length }

    private fun SemanticsNode.words(): String {
        val texts = config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
        val descriptions = config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        return (texts + descriptions).joinToString(" ")
    }

    /** Все части всех окон: у окна с вопросом (Dialog) своё дерево. */
    private fun nodes(): List<SemanticsNode> = WindowInspector.getGlobalWindowViews().flatMap(::roots)
        .flatMap { it.semanticsOwner.getAllSemanticsNodes(mergingEnabled = true) }

    private fun roots(view: View): List<RootForTest> = buildList {
        if (view is RootForTest) add(view)
        if (view is ViewGroup) for (index in 0 until view.childCount) addAll(roots(view.getChildAt(index)))
    }

    override fun close() {
        controller.pause().stop().destroy()
        Thread.setDefaultUncaughtExceptionHandler(before)
        failures.peek()?.let { throw AssertionError("ошибка в фоне", it) }
    }

    private companion object {
        val FRAME: Duration = Duration.ofMillis(16)
        val TIMEOUT: Duration = Duration.ofSeconds(30)
        const val REAL_PAUSE_MS = 2L
    }
}
