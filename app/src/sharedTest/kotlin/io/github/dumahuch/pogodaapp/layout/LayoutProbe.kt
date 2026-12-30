package io.github.dumahuch.pogodaapp.layout

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.Constraints
import io.github.dumahuch.pogodaapp.ui.home.HOUR_COLUMN_TAG

/** Одна находка в окне: вид («слово разорвано», «обрезано…») и текст, где это случилось. */
data class LayoutFinding(val kind: String, val text: String)

/**
 * Обходит дерево экрана и ищет то, что видно в раскладке строк, а не в дереве Android: слово, перенесённое посреди слова
 * (WORDBREAK), молча обрезанный конец текста (TRUNC), текст с многоточием (ELLIPSIS), текст за краем окна (OUTSIDE)
 * надписи, наезжающие друг на друга (OVERLAP), и текст, срезанный по высоте без прокрутки (CUT). Заодно запоминает высоты нажимаемых плиток и то, прокручивается ли страница.
 */
class LayoutProbe(private val density: Float = LayoutCase.DENSITY) {
    val findings = mutableListOf<LayoutFinding>()
    val tileHeights = mutableListOf<Int>()
    private val labels = mutableListOf<Pair<String, Rect>>()

    /** Те же надписи по настоящим краям букв в строке (а не по коробке): для поиска слипшихся по горизонтали. */
    private val inks = mutableListOf<Pair<String, Rect>>()
    var scrollable = false
        private set
    private var windowLeft = 0f
    private var windowRight = 0f

    /** [root]: корень проверяемого окна; его края считаются краями окна (на эмуляторе окно стоит внутри экрана). */
    fun run(root: SemanticsNode): LayoutProbe {
        windowLeft = root.boundsInRoot.left
        windowRight = root.boundsInRoot.right
        visit(root, insideScroll = false, insideStrip = false)
        for (i in labels.indices) {
            for (j in i + 1 until labels.size) {
                val a = labels[i].second
                val b = labels[j].second
                val across = minOf(a.right, b.right) - maxOf(a.left, b.left)
                val down = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
                if (across > OVERLAP_PX && down > OVERLAP_PX) findings += LayoutFinding("OVERLAP", "${labels[i].first} / ${labels[j].first} ${down.toInt()}px")
            }
        }
        findTight()
        return this
    }

    /** Две надписи на одной строке без просвета читаются как одно слово («Mond» и дата на окне 360 dp, 24.12.2026). */
    private fun findTight() {
        for (i in inks.indices) {
            for (j in i + 1 until inks.size) {
                val (first, second) = if (inks[i].second.left <= inks[j].second.left) inks[i] to inks[j] else inks[j] to inks[i]
                val a = first.second
                val b = second.second
                val down = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
                if (down <= minOf(a.height, b.height) / 2) continue
                val gap = b.left - a.right
                if (gap < TIGHT_GAP_DP * density && gap > -OVERLAP_PX) findings += LayoutFinding("GLUED", "${first.first} / ${second.first} ${gap.toInt()}px @${a.right.toInt()},${a.top.toInt()}")
            }
        }
    }

    private fun visit(node: SemanticsNode, insideScroll: Boolean, insideStrip: Boolean) {
        val config = node.config
        val parts = config.getOrNull(SemanticsProperties.Text)
        if (!parts.isNullOrEmpty()) {
            val text = parts.joinToString(" ") { it.text }
            inspect(node, text)
            // Текст, не влезший по высоте там, где прокручивать нечего, пропадает без следа.
            // В горизонтальной ленте то, что уехало за край, проверять нечем: оно покажется при листании.
            val scrolledAway = insideStrip && node.boundsInRoot.width < node.size.width - 1f
            if (!insideScroll && !scrolledAway && node.boundsInRoot.height < node.size.height - 1f && inkIsCut(node)) findings += LayoutFinding("CUT", text)
        }
        val axis = config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)
        if (axis != null && axis.maxValue() > 0f) scrollable = true
        if (config.getOrNull(SemanticsActions.OnClick) != null) tileHeights += node.size.height
        if (config.getOrNull(SemanticsProperties.TestTag) == HOUR_COLUMN_TAG) inspectHourColumn(node)
        val scrolls = insideScroll || (axis != null && axis.maxValue() > 0f)
        val sideways = config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange)
        val strip = insideStrip || (sideways != null && sideways.maxValue() > 0f)
        node.children.forEach { visit(it, scrolls, strip) }
    }

    /**
     * Подпись в колонке часа должна входить в подсветку выбранного часа (она уже колонки на 4 dp): сама подсветка видна
     * только после нажатия, поэтому сравниваются ширины.
     */
    private fun inspectHourColumn(column: SemanticsNode) {
        for (child in column.children) {
            val parts = child.config.getOrNull(SemanticsProperties.Text) ?: continue
            if (child.size.width > column.size.width - HOUR_HIGHLIGHT_NARROWER_DP * density) {
                findings += LayoutFinding("TIGHT", parts.joinToString(" ") { it.text })
            }
        }
    }

    /**
     * Срезаны сами буквы, а не запас над ними: у крупных цифр «Главной» пустой верх коробки заходит за край листаемого
     * блока, цифра при этом целая. Без раскладки текста считается срезанным.
     */
    private fun inkIsCut(node: SemanticsNode): Boolean {
        val results = mutableListOf<TextLayoutResult>()
        val getter = node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action ?: return true
        if (!getter(results) || results.isEmpty()) return true
        val top = node.positionInRoot.y
        val visible = node.boundsInRoot
        return visible.top > top + inkTop(results[0]) + 1f || visible.bottom < top + inkBottom(results[0]) - 1f
    }

    private fun inkTop(layout: TextLayoutResult): Float =
        layout.getLineTop(0) + (layout.getLineBaseline(0) - layout.getLineTop(0)) * INK_TOP_SHARE

    private fun inkBottom(layout: TextLayoutResult): Float = layout.getLineBaseline(layout.lineCount - 1)

    private fun inspect(node: SemanticsNode, text: String) {
        val bounds = node.boundsInRoot
        // Страница «Завтра» за краем блока погоды: её коробка пуста, пока до неё не долистали.
        if (!bounds.isEmpty && (bounds.right > windowRight + 1f || bounds.left < windowLeft - 1f)) findings += LayoutFinding("OUTSIDE", text)
        val results = mutableListOf<TextLayoutResult>()
        val getter = node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action ?: return
        if (!getter(results) || results.isEmpty()) return
        val layout = asShown(results[0], node.size.width)
        // Для наезда берём буквы, а не коробку строки: запас строки над буквами и хвосты под линией у крупных цифр
        // («8°» на «Главной») заходят на соседний текст законно.
        // Ниже видимого края букв нет: их срезала прокрутка внутри карточки, и на кнопки под ней они не наезжают.
        labels += text to Rect(bounds.left, bounds.top + inkTop(layout), bounds.right, minOf(bounds.top + inkBottom(layout), bounds.bottom))
        // Только однострочные: у перенесённых края строк разные, а соседство по строкам видно по каждой отдельно.
        if (!bounds.isEmpty && layout.lineCount == 1 && text.isNotBlank()) {
            inks += text to Rect(bounds.left + layout.getLineLeft(0), bounds.top + inkTop(layout), bounds.left + layout.getLineRight(0), bounds.top + inkBottom(layout))
        }
        val full = layout.layoutInput.text.text
        for (line in 0 until layout.lineCount - 1) {
            val end = layout.getLineEnd(line)
            if (end in 1 until full.length && full[end - 1].isLetterOrDigit() && full[end].isLetterOrDigit()) {
                findings += LayoutFinding("WORDBREAK", full)
                break
            }
        }
        if ((0 until layout.lineCount).any { layout.isLineEllipsized(it) }) findings += LayoutFinding("ELLIPSIS", full)
        // Видимая часть последней строки короче текста: конец съеден без многоточия.
        if (layout.getLineEnd(layout.lineCount - 1, visibleEnd = true) < full.length) findings += LayoutFinding("TRUNC", full)
    }

    /**
     * Разметка той ширины, что на экране. Дерево доступности отдаёт её собранной заново и с ограничениями последнего замера:
     * после замера по самому длинному слову (ряды плиток, карточка «Сейчас») она уже настоящей и даёт ложные находки.
     */
    @Suppress("DEPRECATION") // Замена требует список локалей; здесь он берётся из самого стиля, и замер тот же.
    private fun asShown(layout: TextLayoutResult, width: Int): TextLayoutResult {
        val inside = (0 until layout.lineCount).all { layout.getLineRight(it) <= width + 1f }
        if (width <= 0 || (layout.size.width == width && inside)) return layout
        val input = layout.layoutInput
        return TextMeasurer(input.fontFamilyResolver, input.density, input.layoutDirection, cacheSize = 0).measure(
            text = input.text,
            style = input.style,
            overflow = input.overflow,
            softWrap = input.softWrap,
            maxLines = input.maxLines,
            placeholders = input.placeholders,
            constraints = Constraints(minWidth = width, maxWidth = width),
        )
    }

    /** Одна строка итога для окна: прокрутка, высоты плиток в dp, находки по видам с примером. */
    fun summary(case: LayoutCase): String {
        val heights = tileHeights.map { (it / density).toInt() }
        val kinds = findings.groupBy { it.kind }.entries.joinToString(" ") { (kind, list) ->
            "$kind:${list.size}[${list.map { it.text.take(28).replace('\n', ' ') }.distinct().take(EXAMPLES).joinToString("|")}]"
        }
        return "${case.name} scroll=${if (scrollable) "yes" else "no"} tiles=$heights ${kinds.ifEmpty { "ok" }}"
    }

    private companion object {
        const val HOUR_HIGHLIGHT_NARROWER_DP = 4f

        /** Сколько разных мест находки показывать в строке итога. */
        const val EXAMPLES = 8

        /** Пересечение надписей меньше этого (px) в обе стороны не считается. */
        const val OVERLAP_PX = 3f

        /** Наименьший просвет между соседними надписями в строке. */
        const val TIGHT_GAP_DP = 4f

        /** Доля высоты от верха строки до линии букв, которую занимает запас над буквами. */
        const val INK_TOP_SHARE = 0.25f
    }
}
