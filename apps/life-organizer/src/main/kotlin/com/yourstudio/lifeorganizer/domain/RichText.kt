package com.yourstudio.lifeorganizer.domain

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp

/**
 * Notes are stored as plain text with a small markup, so they stay readable anywhere
 * (copy, share, export) and never lose content:
 *   **bold**   _italic_   ~~strike~~   # Heading   - bullet   [ ] task   [x] done task
 */
object RichText {
    fun render(text: String): AnnotatedString = buildAnnotatedString {
        text.lines().forEachIndexed { i, rawLine ->
            if (i > 0) append('\n')
            var line = rawLine
            when {
                line.startsWith("# ") -> { withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, fontSize = 20.sp)) { inline(line.removePrefix("# ")) }; return@forEachIndexed }
                line.startsWith("- ") -> { append("•  "); line = line.removePrefix("- ") }
                line.startsWith("[ ] ") -> { append("☐  "); line = line.removePrefix("[ ] ") }
                line.startsWith("[x] ", ignoreCase = true) -> {
                    append("☑  "); withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { inline(line.substring(4)) }; return@forEachIndexed
                }
            }
            inline(line)
        }
    }

    private val Inline = Regex("""\*\*(.+?)\*\*|_(.+?)_|~~(.+?)~~""")

    private fun AnnotatedString.Builder.inline(s: String) {
        var last = 0
        for (m in Inline.findAll(s)) {
            append(s.substring(last, m.range.first))
            val (style, content) = when {
                m.groups[1] != null -> SpanStyle(fontWeight = FontWeight.Bold) to m.groupValues[1]
                m.groups[2] != null -> SpanStyle(fontStyle = FontStyle.Italic) to m.groupValues[2]
                else -> SpanStyle(textDecoration = TextDecoration.LineThrough) to m.groupValues[3]
            }
            withStyle(style) { append(content) }
            last = m.range.last + 1
        }
        append(s.substring(last))
    }

    /** Plain text for search, previews and sharing: markup removed. */
    fun plain(text: String): String = text.lines().joinToString("\n") { l ->
        l.removePrefix("# ").replaceFirst(Regex("""^(- |\[ \] |\[[xX]\] )"""), "")
            .replace(Regex("""\*\*(.+?)\*\*"""), "$1").replace(Regex("""~~(.+?)~~"""), "$1").replace(Regex("""(?<!\w)_(.+?)_(?!\w)"""), "$1")
    }

    /** Wraps [start, end) in [marker]; with an empty selection inserts a pair and returns the cursor between them. */
    fun wrap(text: String, start: Int, end: Int, marker: String): Pair<String, IntRange> {
        val a = minOf(start, end).coerceIn(0, text.length); val b = maxOf(start, end).coerceIn(0, text.length)
        val out = text.substring(0, a) + marker + text.substring(a, b) + marker + text.substring(b)
        return out to (a + marker.length)..(b + marker.length)
    }

    /** Toggles a line prefix ("# ", "- ", "[ ] ") on the line containing [cursor]. */
    fun toggleLinePrefix(text: String, cursor: Int, prefix: String): Pair<String, Int> {
        val c = cursor.coerceIn(0, text.length)
        val lineStart = text.lastIndexOf('\n', c - 1) + 1
        val known = listOf("# ", "- ", "[ ] ", "[x] ", "[X] ")
        val existing = known.firstOrNull { text.startsWith(it, lineStart) }
        val withoutOld = if (existing != null) text.removeRange(lineStart, lineStart + existing.length) else text
        val shift = -(existing?.length ?: 0)
        return if (existing == prefix) withoutOld to (c + shift).coerceAtLeast(lineStart)
        else (withoutOld.substring(0, lineStart) + prefix + withoutOld.substring(lineStart)) to (c + shift + prefix.length)
    }

    /** Toggles "[ ] " ⇄ "[x] " on line [lineIndex]; used when tapping a task in the preview. */
    fun toggleTask(text: String, lineIndex: Int): String {
        val lines = text.lines().toMutableList()
        val l = lines.getOrNull(lineIndex) ?: return text
        lines[lineIndex] = when {
            l.startsWith("[ ] ") -> "[x] " + l.substring(4)
            l.startsWith("[x] ", true) -> "[ ] " + l.substring(4)
            else -> l
        }
        return lines.joinToString("\n")
    }
}
