package com.juhao.murexide.ui.components

internal data class MarkdownCodeOptions(
    val language: String?,
    val title: String?,
    val highlightedLines: List<IntRange>,
    val collapsedLines: Int? = null
) {
    fun highlights(line: Int): Boolean = highlightedLines.any { line in it }
}

internal data class MarkdownCodeLine(val text: String, val notation: Set<String>)

private val codeTitleRegex = Regex("""(?:^|\s)title=(?:"([^"]*)"|'([^']*)'|([^\s]+))""")
private val codeLanguageRegex = Regex("^[A-Za-z0-9_+.-]+")
private val codeRangesRegex = Regex("\\{([0-9, \\-]+)\\}")
private val codeCollapsedRegex = Regex(":collapsed-lines=(\\d+)")
private val codeMarkerRegex = Regex("\\[!code (\\+\\+|--|focus|highlight|warning|error)(?::(\\d+))?]")
private val codeTrailingCommentRegex = Regex("\\s*(?://|#|/\\*\\s*\\*/|<!--\\s*-->)\\s*$")

internal fun parseMarkdownCodeOptions(info: String?): MarkdownCodeOptions {
    val raw = info.orEmpty().take(4096)
    val titleMatch = codeTitleRegex.find(raw)
    val title = titleMatch?.let { match ->
        (match.groups[1]?.value ?: match.groups[2]?.value ?: match.groups[3]?.value)?.take(256)
    }
    val flags = if (titleMatch == null) raw else raw.removeRange(titleMatch.range)
    val language = codeLanguageRegex.find(flags.trim())?.value
    val ranges = codeRangesRegex.find(flags)?.groupValues?.get(1)
        ?.split(',')?.take(128)?.mapNotNull { item ->
            val ends = item.trim().split('-', limit = 2)
            val start = ends[0].trim().toIntOrNull() ?: return@mapNotNull null
            val end = if (ends.size == 2) ends[1].trim().toIntOrNull() ?: return@mapNotNull null else start
            if (start <= 0 || end < start) null else start..end
        }.orEmpty()
    val collapsed = if (":no-collapsed-lines" in flags || ":collapsed-lines" !in flags) null else {
        (codeCollapsedRegex.find(flags)?.groupValues?.get(1)
            ?.toIntOrNull() ?: 15).coerceIn(1, 10_000)
    }
    return MarkdownCodeOptions(
        language = language,
        title = title,
        highlightedLines = ranges,
        collapsedLines = collapsed
    )
}

internal fun markdownCodeLines(code: String): List<MarkdownCodeLine> {
    val marker = codeMarkerRegex
    val source = code.lines()
    val flags = List(source.size) { mutableSetOf<String>() }
    val display = source.mapIndexed { index, line ->
        var quote: Char? = null
        var cursor = 0
        var commentStart = -1
        while (cursor < line.length) {
            val char = line[cursor]
            if (quote != null) {
                if (char == '\\') {
                    cursor += 2
                    continue
                }
                if (char == quote) quote = null
            } else if (char == '\'' || char == '"' || char == '`') {
                quote = char
            } else if (line.startsWith("//", cursor) || line.startsWith("/*", cursor) ||
                line.startsWith("<!--", cursor) || char == '#') {
                commentStart = cursor
                break
            }
            cursor++
        }
        val closer = when {
            commentStart < 0 -> null
            line.startsWith("/*", commentStart) -> "*/"
            line.startsWith("<!--", commentStart) -> "-->"
            else -> null
        }
        val commentEnd = if (closer == null) line.length else {
            line.indexOf(closer, commentStart + 2).takeIf { it >= 0 }?.plus(closer.length) ?: line.length
        }
        val comment = if (commentStart < 0) "" else line.substring(commentStart, commentEnd)
        val matches = marker.findAll(comment).toList()
        matches.forEach { match ->
            val count = match.groupValues[2].toIntOrNull()?.coerceIn(1, source.size) ?: 1
            for (target in index until minOf(source.size, index + count)) {
                flags[target].add(match.groupValues[1])
            }
        }
        if (matches.isEmpty()) {
            line
        } else {
            val cleaned = (
                line.substring(0, commentStart) + marker.replace(comment, "") + line.substring(commentEnd)
            ).trimEnd()
            cleaned.replace(codeTrailingCommentRegex, "")
        }
    }
    return display.mapIndexed { index, text -> MarkdownCodeLine(text, flags[index]) }
}
