package io.github.dumahuch.pogodaapp.layout

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult

/** Одна находка в окне: вид («слово разорвано», «обрезано…») и текст, где это случилось. */
data class LayoutFinding(val kind: String, val text: String)

/**
 * Обходит дерево экрана и ищет то, что видно в раскладке строк, а не в дереве Android: слово, перенесённое посреди слова,
 * текст с многоточием, текст шире своего места и текст за краем окна. Заодно запоминает высоты нажимаемых плиток
 * и то, прокручивается ли страница.
 */
class LayoutProbe {
    val findings = mutableListOf<LayoutFinding>()
    val tiles = mutableListOf<Rect>()
    var scrollable = false
        private set
    private var windowWidth = 0f

    fun run(root: SemanticsNode): LayoutProbe {
        windowWidth = root.size.width.toFloat()
        visit(root)
        return this
    }

    private fun visit(node: SemanticsNode) {
        val config = node.config
        val parts = config.getOrNull(SemanticsProperties.Text)
        if (!parts.isNullOrEmpty()) inspect(node, parts.joinToString(" ") { it.text })
        val axis = config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)
        if (axis != null && axis.maxValue() > 0f) scrollable = true
        if (config.getOrNull(SemanticsActions.OnClick) != null) tiles += node.boundsInRoot
        node.children.forEach { visit(it) }
    }

    private fun inspect(node: SemanticsNode, text: String) {
        val bounds = node.boundsInRoot
        if (bounds.right > windowWidth + 1f || bounds.left < -1f) findings += LayoutFinding("OUTSIDE", text)
        val results = mutableListOf<TextLayoutResult>()
        val getter = node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action ?: return
        if (!getter(results) || results.isEmpty()) return
        val layout = results[0]
        val full = layout.layoutInput.text.text
        for (line in 0 until layout.lineCount - 1) {
            val end = layout.getLineEnd(line)
            if (end in 1 until full.length && full[end - 1].isLetterOrDigit() && full[end].isLetterOrDigit()) {
                findings += LayoutFinding("WORDBREAK", full)
                break
            }
        }
        if ((0 until layout.lineCount).any { layout.isLineEllipsized(it) }) findings += LayoutFinding("ELLIPSIS", full)
        if (layout.didOverflowWidth) findings += LayoutFinding("OVERFLOW", full)
    }

    /** Одна строка итога для окна: прокрутка, высоты плиток в dp, находки по видам с примером. */
    fun summary(case: LayoutCase): String {
        val heights = tiles.map { (it.height / LayoutCase.DENSITY).toInt() }
        val kinds = findings.groupBy { it.kind }.entries.joinToString(" ") { (kind, list) ->
            "$kind:${list.size}[${list.first().text.take(28).replace('\n', ' ')}]"
        }
        return "${case.name} scroll=${if (scrollable) "yes" else "no"} tiles=$heights ${kinds.ifEmpty { "ok" }}"
    }
}
