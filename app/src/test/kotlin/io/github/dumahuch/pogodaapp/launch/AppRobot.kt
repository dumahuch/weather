package io.github.dumahuch.pogodaapp.launch

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.inspector.WindowInspector
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.WindowRecomposerPolicy
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.ViewModelProvider
import io.github.dumahuch.pogodaapp.MainActivity
import io.github.dumahuch.pogodaapp.sky.SkyOverride
import io.github.dumahuch.pogodaapp.tour.TourStep
import io.github.dumahuch.pogodaapp.ui.sky.SkyCheckModel
import io.github.dumahuch.pogodaapp.ui.tour.TourModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.shadows.ShadowChoreographer
import java.io.File
import java.time.Duration
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * Запускает настоящее окно приложения и пользуется им: ждёт надписей, нажимает, уходит назад. Время окна идёт кадрами по
 * 16 мс: бесконечные движения неба и дождя не дают ждать «пока всё успокоится», как это делает обычная проверка Compose.
 * Любая ошибка на главном потоке роняет проверку сама, ошибки остальных потоков собираются в [failures].
 */
@OptIn(InternalComposeUiApi::class, ExperimentalComposeUiApi::class)
internal class AppRobot : AutoCloseable {
    private val failures = ConcurrentLinkedQueue<Throwable>()
    private val before = Thread.getDefaultUncaughtExceptionHandler()
    private val controller: ActivityController<MainActivity>

    init {
        Thread.setDefaultUncaughtExceptionHandler { _, error -> failures += error }
        // Compose запоминает часы кадров первого окна процесса, а Robolectric ставит новые на каждую проверку: без своих
        // часов вторая проверка не получила бы ни одного кадра.
        WindowRecomposerPolicy.setFactory { root -> root.createLifecycleAwareWindowRecomposer(Dispatchers.Main.immediate + Frames) }
        // Иначе Robolectric сам двигает время на каждый запрошенный кадр, и бесконечное движение (дождь, туман) не отпускает поток.
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(FRAME)
        controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        // На телефоне открытое окно получает фокус само; без него приложение считает, что поверх него вопрос системы. Корень
        // окна появляется с первым кадром.
        frames(1)
        controller.windowFocusChanged(true)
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

    /** Вводит текст в поле на экране (оно одно). */
    fun type(text: String) {
        fun field() = nodes().firstNotNullOfOrNull { it.config.getOrNull(SemanticsActions.SetText)?.action }
        waitUntil("поле ввода") { field() != null }
        field()?.invoke(AnnotatedString(text))
        frames(2)
    }

    fun back() {
        controller.get().onBackPressedDispatcher.onBackPressed()
        frames(2)
    }

    /** Подставляет погоду и время суток, как экран проверки. */
    fun show(look: SkyOverride) {
        ViewModelProvider(controller.get())[SkyCheckModel::class.java].set(look)
        frames(2)
    }

    /** Показывает сразу подсказку [step], минуя прежние: «Карту» на компьютере открыть нечем. */
    fun jumpTo(step: TourStep) {
        ViewModelProvider(controller.get())[TourModel::class.java].open(TourStep.entries, step.ordinal)
        frames(2)
    }

    fun hasTag(tag: String): Boolean = nodes().any { it.config.getOrNull(SemanticsProperties.TestTag) == tag }

    /** Приложение ушло с экрана и вернулось. */
    fun leaveAndReturn() {
        controller.pause().stop()
        frames(5)
        controller.start().resume()
        frames(5)
    }

    /** Рисует верхнее окно (открытое окно с вопросом или само приложение) целиком и кладёт снимок в app/build/launch: ошибки шейдеров, картинок и слоёв видны только при рисовании. */
    fun draw(name: String) = draw(name) {}

    /** То же, и [read] читает снимок. */
    fun <T> draw(name: String, read: (Bitmap) -> T): T {
        val dialog = WindowInspector.getGlobalWindowViews().firstNotNullOfOrNull(::dialogWindow)
        val window = dialog ?: controller.get().window
        val picture = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
        var result: Int? = null
        PixelCopy.request(window, picture, { result = it }, Handler(Looper.getMainLooper()))
        frames(2)
        check(result == PixelCopy.SUCCESS) { "«$name» не нарисовано: $result" }
        File("build/launch").mkdirs()
        File("build/launch", "$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return read(picture).also { picture.recycle() }
    }

    fun frames(count: Int) = repeat(count) {
        shadowOf(Looper.getMainLooper()).idleFor(FRAME)
        // Нажатие меняет состояние вне кадра: на телефоне о нём сообщает поток Compose, привязанный к первому окну процесса.
        Snapshot.sendApplyNotifications()
        // Телефон раскладывает окно перед каждым рисованием, а здесь рисования по кадрам нет.
        WindowInspector.getGlobalWindowViews().flatMap(::roots).forEach { it.measureAndLayoutForTest() }
        // Сеть и файлы живут на настоящих потоках: им нужно настоящее время.
        Thread.sleep(REAL_PAUSE_MS)
    }

    fun waitUntil(what: String, ready: () -> Boolean) {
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

    /**
     * Части всех окон (у окна с вопросом своё дерево), до которых человек может добраться. Соседние вкладки и «завтра»
     * собраны заранее и стоят за краем экрана или не стоят нигде: нажимать на них нельзя.
     */
    private fun nodes(): List<SemanticsNode> = WindowInspector.getGlobalWindowViews().flatMap(::roots).flatMap { root ->
        val nodes = root.semanticsOwner.getAllSemanticsNodes(mergingEnabled = true)
        val width = root.semanticsOwner.rootSemanticsNode.size.width
        nodes.filter { it.layoutInfo.isPlaced && it.positionInRoot.x < width }
    }

    private fun roots(view: View): List<RootForTest> = buildList {
        if (view is RootForTest) add(view)
        if (view is ViewGroup) for (index in 0 until view.childCount) addAll(roots(view.getChildAt(index)))
    }

    private fun dialogWindow(view: View): Window? {
        if (view is DialogWindowProvider) return view.window
        return (view as? ViewGroup)?.let { group -> (0 until group.childCount).firstNotNullOfOrNull { dialogWindow(group.getChildAt(it)) } }
    }

    override fun close() {
        controller.pause().stop().destroy()
        Thread.setDefaultUncaughtExceptionHandler(before)
        failures.peek()?.let { throw AssertionError("ошибка в фоне", it) }
    }

    /** Кадры от нынешнего Choreographer, а не от запомненного. */
    private object Frames : MonotonicFrameClock {
        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R = suspendCancellableCoroutine { waiting ->
            val callback = Choreographer.FrameCallback { nanos -> waiting.resumeWith(runCatching { onFrame(nanos) }) }
            Choreographer.getInstance().postFrameCallback(callback)
            waiting.invokeOnCancellation { Choreographer.getInstance().removeFrameCallback(callback) }
        }
    }

    private companion object {
        val FRAME: Duration = Duration.ofMillis(16)
        val TIMEOUT: Duration = Duration.ofSeconds(30)
        const val REAL_PAUSE_MS = 2L
    }
}
