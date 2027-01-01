package com.juhao.murexide.ui.chat.components

import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import com.juhao.murexide.R
import com.juhao.murexide.data.MessageItem
import com.juhao.murexide.data.parseA2uiMessages
import com.juhao.murexide.ui.icons.AppIcons
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal data class ComposerFormatMeta(
    val type: String,
    val label: String,
    val menuLabel: String,
    val shortBadge: String,
    val placeholder: String,
    val contentType: Int?
)

internal val ComposerFormatMetas = listOf(
    ComposerFormatMeta(
        type = "text",
        label = "文本",
        menuLabel = "普通文本",
        shortBadge = "文本",
        placeholder = "输入消息...",
        contentType = MessageItem.CONTENT_TYPE_TEXT
    ),
    ComposerFormatMeta(
        type = "markdown",
        label = "Markdown",
        menuLabel = "Markdown",
        shortBadge = "MD",
        placeholder = "输入 Markdown 消息...",
        contentType = MessageItem.CONTENT_TYPE_MARKDOWN
    ),
    ComposerFormatMeta(
        type = "html",
        label = "HTML",
        menuLabel = "HTML",
        shortBadge = "HTML",
        placeholder = "输入 HTML 消息...",
        contentType = MessageItem.CONTENT_TYPE_HTML
    ),
    ComposerFormatMeta(
        type = "a2ui",
        label = "A2UI",
        menuLabel = "A2UI 交互消息",
        shortBadge = "A2UI",
        placeholder = "输入 A2UI JSON 消息...",
        contentType = MessageItem.CONTENT_TYPE_A2UI
    )
)

internal fun composerFormatMeta(sendType: String): ComposerFormatMeta =
    ComposerFormatMetas.firstOrNull { it.type == sendType } ?: ComposerFormatMetas.first()

internal fun sendTypeToContentType(type: String): Int? =
    ComposerFormatMetas.firstOrNull { it.type == type }?.contentType

internal fun placeholderForSendType(sendType: String): String =
    composerFormatMeta(sendType).placeholder

internal val A2uiTemplateSnippet = """
{
  "version": "1.0",
  "createSurface": {
    "surfaceId": "card_1",
    "components": [
      {
        "id": "root",
        "component": "Column",
        "children": ["title", "body", "action_btn"]
      },
      {
        "id": "title",
        "component": "Text",
        "text": "卡片标题",
        "variant": "h3"
      },
      {
        "id": "body",
        "component": "Text",
        "text": "这里是一段 A2UI 1.0 交互消息内容。"
      },
      {
        "id": "btn_label",
        "component": "Text",
        "text": "确认操作"
      },
      {
        "id": "action_btn",
        "component": "Button",
        "child": "btn_label",
        "variant": "primary",
        "action": {
          "event": {
            "name": "confirm"
          }
        }
      }
    ]
  }
}
""".trimIndent()

@Composable
internal fun FormatOptionIcon(
    type: String?,
    tint: Color,
    modifier: Modifier = Modifier
) {
    when (type) {
        "markdown" -> Icon(
            painter = painterResource(R.drawable.markdown),
            contentDescription = "Markdown",
            tint = tint,
            modifier = modifier
        )
        "html" -> Icon(
            imageVector = AppIcons.Code,
            contentDescription = "HTML",
            tint = tint,
            modifier = modifier
        )
        "a2ui" -> Icon(
            imageVector = AppIcons.Layers,
            contentDescription = "A2UI",
            tint = tint,
            modifier = modifier
        )
        else -> Icon(
            imageVector = AppIcons.TextFields,
            contentDescription = "普通文本",
            tint = tint,
            modifier = modifier
        )
    }
}

internal data class TextTransformResult(
    val text: String,
    val selectionStart: Int,
    val selectionEnd: Int,
    val feedbackMessage: String? = null,
    val isError: Boolean = false
)

internal enum class FormatToolKind {
    WRAP,
    LINE_PREFIX,
    INSERT_BLOCK,
    ACTION_MENTION,
    ACTION_TIMESTAMP,
    ACTION_A2UI_TEMPLATE,
    ACTION_A2UI_PRETTIFY,
    ACTION_A2UI_VALIDATE
}

internal data class ComposerFormatTool(
    val id: String,
    val label: String,
    val badge: String? = null,
    val kind: FormatToolKind,
    val prefix: String = "",
    val suffix: String = "",
    val placeholder: String = "",
    val cursorOffsetFromInsertStart: Int? = null
)

internal fun formatToolsForType(
    sendType: String,
    canMention: Boolean
): List<ComposerFormatTool> = when (sendType) {
    "markdown" -> listOf(
        ComposerFormatTool(
            id = "md_h1",
            label = "一级标题",
            badge = "H1",
            kind = FormatToolKind.LINE_PREFIX,
            prefix = "# "
        ),
        ComposerFormatTool(
            id = "md_h2",
            label = "二级标题",
            badge = "H2",
            kind = FormatToolKind.LINE_PREFIX,
            prefix = "## "
        ),
        ComposerFormatTool(
            id = "md_h3",
            label = "三级标题",
            badge = "H3",
            kind = FormatToolKind.LINE_PREFIX,
            prefix = "### "
        ),
        ComposerFormatTool(
            id = "md_bold",
            label = "粗体",
            badge = "B",
            kind = FormatToolKind.WRAP,
            prefix = "**",
            suffix = "**",
            placeholder = "粗体文字"
        ),
        ComposerFormatTool(
            id = "md_italic",
            label = "斜体",
            badge = "I",
            kind = FormatToolKind.WRAP,
            prefix = "*",
            suffix = "*",
            placeholder = "斜体文字"
        ),
        ComposerFormatTool(
            id = "md_strike",
            label = "删除线",
            badge = "S",
            kind = FormatToolKind.WRAP,
            prefix = "~~",
            suffix = "~~",
            placeholder = "删除文字"
        ),
        ComposerFormatTool(
            id = "md_inline_code",
            label = "行内代码",
            badge = "`c`",
            kind = FormatToolKind.WRAP,
            prefix = "`",
            suffix = "`",
            placeholder = "code"
        ),
        ComposerFormatTool(
            id = "md_code_block",
            label = "代码块",
            badge = "</>",
            kind = FormatToolKind.WRAP,
            prefix = "\n```kotlin\n",
            suffix = "\n```\n",
            placeholder = "// 在此输入代码"
        ),
        ComposerFormatTool(
            id = "md_quote",
            label = "引用",
            badge = ">",
            kind = FormatToolKind.LINE_PREFIX,
            prefix = "> "
        ),
        ComposerFormatTool(
            id = "md_bullet",
            label = "无序列表",
            badge = "•",
            kind = FormatToolKind.LINE_PREFIX,
            prefix = "- "
        ),
        ComposerFormatTool(
            id = "md_ordered",
            label = "有序列表",
            badge = "1.",
            kind = FormatToolKind.LINE_PREFIX,
            prefix = "1. "
        ),
        ComposerFormatTool(
            id = "md_task",
            label = "任务项",
            badge = "[ ]",
            kind = FormatToolKind.LINE_PREFIX,
            prefix = "- [ ] "
        ),
        ComposerFormatTool(
            id = "md_link",
            label = "链接",
            badge = "Link",
            kind = FormatToolKind.WRAP,
            prefix = "[",
            suffix = "](https://)",
            placeholder = "链接标题"
        ),
        ComposerFormatTool(
            id = "md_image",
            label = "图片",
            badge = "Img",
            kind = FormatToolKind.WRAP,
            prefix = "![",
            suffix = "](https://)",
            placeholder = "图片描述"
        ),
        ComposerFormatTool(
            id = "md_table",
            label = "表格",
            badge = "表格",
            kind = FormatToolKind.INSERT_BLOCK,
            prefix = "\n| 列一 | 列二 |\n| --- | --- |\n| 内容 | 内容 |\n",
            cursorOffsetFromInsertStart = 3
        ),
        ComposerFormatTool(
            id = "md_math",
            label = "公式",
            badge = "∑",
            kind = FormatToolKind.WRAP,
            prefix = "$",
            suffix = "$",
            placeholder = "E = mc^2"
        ),
        ComposerFormatTool(
            id = "md_details",
            label = "折叠块",
            badge = "折叠",
            kind = FormatToolKind.WRAP,
            prefix = "\n<details>\n<summary>点击展开</summary>\n\n",
            suffix = "\n</details>\n",
            placeholder = "折叠内容"
        ),
        ComposerFormatTool(
            id = "md_hr",
            label = "分割线",
            badge = "—",
            kind = FormatToolKind.INSERT_BLOCK,
            prefix = "\n---\n"
        )
    )

    "html" -> listOf(
        ComposerFormatTool(
            id = "html_h3",
            label = "标题",
            badge = "<h3>",
            kind = FormatToolKind.WRAP,
            prefix = "<h3>",
            suffix = "</h3>",
            placeholder = "标题内容"
        ),
        ComposerFormatTool(
            id = "html_p",
            label = "段落",
            badge = "<p>",
            kind = FormatToolKind.WRAP,
            prefix = "<p>",
            suffix = "</p>",
            placeholder = "段落文字"
        ),
        ComposerFormatTool(
            id = "html_b",
            label = "加粗",
            badge = "<b>",
            kind = FormatToolKind.WRAP,
            prefix = "<b>",
            suffix = "</b>",
            placeholder = "加粗文字"
        ),
        ComposerFormatTool(
            id = "html_i",
            label = "斜体",
            badge = "<i>",
            kind = FormatToolKind.WRAP,
            prefix = "<i>",
            suffix = "</i>",
            placeholder = "斜体文字"
        ),
        ComposerFormatTool(
            id = "html_u",
            label = "下划线",
            badge = "<u>",
            kind = FormatToolKind.WRAP,
            prefix = "<u>",
            suffix = "</u>",
            placeholder = "下划线文字"
        ),
        ComposerFormatTool(
            id = "html_span",
            label = "强调色",
            badge = "<span>",
            kind = FormatToolKind.WRAP,
            prefix = "<span style=\"color:#1A73E8;\">",
            suffix = "</span>",
            placeholder = "彩色文字"
        ),
        ComposerFormatTool(
            id = "html_a",
            label = "链接",
            badge = "<a>",
            kind = FormatToolKind.WRAP,
            prefix = "<a href=\"https://\">",
            suffix = "</a>",
            placeholder = "链接文本"
        ),
        ComposerFormatTool(
            id = "html_img",
            label = "图片",
            badge = "<img>",
            kind = FormatToolKind.INSERT_BLOCK,
            prefix = "<img src=\"https://\" alt=\"图片\" />",
            cursorOffsetFromInsertStart = 18
        ),
        ComposerFormatTool(
            id = "html_card",
            label = "卡片",
            badge = "<div>",
            kind = FormatToolKind.WRAP,
            prefix = "<div style=\"padding:12px;border-radius:10px;border:1px solid #d0d7de;\">\n  ",
            suffix = "\n</div>",
            placeholder = "卡片内容"
        ),
        ComposerFormatTool(
            id = "html_code",
            label = "代码块",
            badge = "<pre>",
            kind = FormatToolKind.WRAP,
            prefix = "<pre><code>",
            suffix = "</code></pre>",
            placeholder = "code"
        ),
        ComposerFormatTool(
            id = "html_ul",
            label = "列表",
            badge = "<ul>",
            kind = FormatToolKind.INSERT_BLOCK,
            prefix = "<ul>\n  <li>项目一</li>\n  <li>项目二</li>\n</ul>",
            cursorOffsetFromInsertStart = 11
        ),
        ComposerFormatTool(
            id = "html_quote",
            label = "引用",
            badge = "<blockquote>",
            kind = FormatToolKind.WRAP,
            prefix = "<blockquote>",
            suffix = "</blockquote>",
            placeholder = "引用内容"
        ),
        ComposerFormatTool(
            id = "html_br",
            label = "换行",
            badge = "<br>",
            kind = FormatToolKind.INSERT_BLOCK,
            prefix = "<br/>\n"
        ),
        ComposerFormatTool(
            id = "html_hr",
            label = "分割线",
            badge = "<hr>",
            kind = FormatToolKind.INSERT_BLOCK,
            prefix = "\n<hr/>\n"
        )
    )

    "a2ui" -> listOf(
        ComposerFormatTool(
            id = "a2ui_template",
            label = "基础模板",
            badge = "模板",
            kind = FormatToolKind.ACTION_A2UI_TEMPLATE
        ),
        ComposerFormatTool(
            id = "a2ui_prettify",
            label = "美化缩进",
            badge = "格式化",
            kind = FormatToolKind.ACTION_A2UI_PRETTIFY
        ),
        ComposerFormatTool(
            id = "a2ui_validate",
            label = "校验协议",
            badge = "校验",
            kind = FormatToolKind.ACTION_A2UI_VALIDATE
        ),
        ComposerFormatTool(
            id = "a2ui_text",
            label = "文本组件",
            badge = "Text",
            kind = FormatToolKind.INSERT_BLOCK,
            prefix = """{"id": "text_1", "component": "Text", "text": "文本内容"}""",
            cursorOffsetFromInsertStart = 47
        ),
        ComposerFormatTool(
            id = "a2ui_button",
            label = "按钮组件",
            badge = "Button",
            kind = FormatToolKind.INSERT_BLOCK,
            prefix = """{"id": "btn_1", "component": "Button", "child": "btn_text_1", "variant": "primary", "action": {"event": {"name": "click"}}}"""
        ),
        ComposerFormatTool(
            id = "a2ui_image",
            label = "图片组件",
            badge = "Image",
            kind = FormatToolKind.INSERT_BLOCK,
            prefix = """{"id": "img_1", "component": "Image", "url": "https://"}""",
            cursorOffsetFromInsertStart = 54
        ),
        ComposerFormatTool(
            id = "a2ui_column",
            label = "列布局",
            badge = "Column",
            kind = FormatToolKind.INSERT_BLOCK,
            prefix = """{"id": "col_1", "component": "Column", "children": ["item_1"]}"""
        ),
        ComposerFormatTool(
            id = "a2ui_row",
            label = "行布局",
            badge = "Row",
            kind = FormatToolKind.INSERT_BLOCK,
            prefix = """{"id": "row_1", "component": "Row", "children": ["item_1"]}"""
        ),
        ComposerFormatTool(
            id = "a2ui_card",
            label = "卡片",
            badge = "Card",
            kind = FormatToolKind.INSERT_BLOCK,
            prefix = """{"id": "card_1", "component": "Card", "child": "content_1"}"""
        ),
        ComposerFormatTool(
            id = "a2ui_quotes",
            label = "双引号",
            badge = "\"\"",
            kind = FormatToolKind.WRAP,
            prefix = "\"",
            suffix = "\"",
            placeholder = ""
        ),
        ComposerFormatTool(
            id = "a2ui_braces",
            label = "花括号",
            badge = "{}",
            kind = FormatToolKind.WRAP,
            prefix = "{",
            suffix = "}",
            placeholder = ""
        ),
        ComposerFormatTool(
            id = "a2ui_brackets",
            label = "方括号",
            badge = "[]",
            kind = FormatToolKind.WRAP,
            prefix = "[",
            suffix = "]",
            placeholder = ""
        )
    )

    else -> buildList {
        if (canMention) {
            add(
                ComposerFormatTool(
                    id = "txt_mention",
                    label = "提及成员",
                    badge = "@",
                    kind = FormatToolKind.ACTION_MENTION
                )
            )
        }
        add(
            ComposerFormatTool(
                id = "txt_quote_cn",
                label = "书名引号",
                badge = "「」",
                kind = FormatToolKind.WRAP,
                prefix = "「",
                suffix = "」",
                placeholder = ""
            )
        )
        add(
            ComposerFormatTool(
                id = "txt_parens",
                label = "括号",
                badge = "()",
                kind = FormatToolKind.WRAP,
                prefix = "（",
                suffix = "）",
                placeholder = ""
            )
        )
        add(
            ComposerFormatTool(
                id = "txt_indent",
                label = "段首缩进",
                badge = "Tab",
                kind = FormatToolKind.INSERT_BLOCK,
                prefix = "    "
            )
        )
        add(
            ComposerFormatTool(
                id = "txt_bullet",
                label = "条目符号",
                badge = "•",
                kind = FormatToolKind.LINE_PREFIX,
                prefix = "• "
            )
        )
        add(
            ComposerFormatTool(
                id = "txt_divider",
                label = "分割线",
                badge = "——",
                kind = FormatToolKind.INSERT_BLOCK,
                prefix = "\n──────────\n"
            )
        )
        add(
            ComposerFormatTool(
                id = "txt_time",
                label = "当前时间",
                badge = "时间",
                kind = FormatToolKind.ACTION_TIMESTAMP
            )
        )
    }
}

internal fun applyComposerFormatTool(
    text: String,
    selectionStart: Int,
    selectionEnd: Int,
    tool: ComposerFormatTool
): TextTransformResult {
    val start = minOf(selectionStart, selectionEnd).coerceIn(0, text.length)
    val end = maxOf(selectionStart, selectionEnd).coerceIn(0, text.length)

    return when (tool.kind) {
        FormatToolKind.WRAP -> {
            val selected = text.substring(start, end)
            val inner = selected.ifEmpty { tool.placeholder }
            val replacement = "${tool.prefix}$inner${tool.suffix}"
            val updated = buildString(text.length + replacement.length) {
                append(text, 0, start)
                append(replacement)
                append(text, end, text.length)
            }
            val newStart = start + tool.prefix.length
            val newEnd = newStart + inner.length
            TextTransformResult(
                text = updated,
                selectionStart = if (selected.isNotEmpty()) newEnd + tool.suffix.length else newStart,
                selectionEnd = if (selected.isNotEmpty()) newEnd + tool.suffix.length else newEnd
            )
        }

        FormatToolKind.LINE_PREFIX -> {
            val lineStart = text.lastIndexOf('\n', (start - 1).coerceAtLeast(0))
                .let { if (it < 0 || start == 0) 0 else it + 1 }
            val lineEnd = text.indexOf('\n', end).let { if (it < 0) text.length else it }
            val block = text.substring(lineStart, lineEnd)
            val lines = block.split('\n')
            val allPrefixed = lines.all { it.startsWith(tool.prefix) }
            val transformed = lines.joinToString("\n") { line ->
                if (allPrefixed) line.removePrefix(tool.prefix) else "${tool.prefix}$line"
            }
            val updated = buildString(text.length + transformed.length) {
                append(text, 0, lineStart)
                append(transformed)
                append(text, lineEnd, text.length)
            }
            val delta = transformed.length - block.length
            val cursor = (end + delta).coerceIn(0, updated.length)
            TextTransformResult(
                text = updated,
                selectionStart = cursor,
                selectionEnd = cursor
            )
        }

        FormatToolKind.INSERT_BLOCK -> {
            val updated = buildString(text.length + tool.prefix.length) {
                append(text, 0, start)
                append(tool.prefix)
                append(text, end, text.length)
            }
            val cursor = (start + (tool.cursorOffsetFromInsertStart ?: tool.prefix.length))
                .coerceIn(0, updated.length)
            TextTransformResult(
                text = updated,
                selectionStart = cursor,
                selectionEnd = cursor
            )
        }

        FormatToolKind.ACTION_MENTION -> {
            val updated = buildString(text.length + 1) {
                append(text, 0, start)
                append('@')
                append(text, end, text.length)
            }
            val cursor = (start + 1).coerceIn(0, updated.length)
            TextTransformResult(
                text = updated,
                selectionStart = cursor,
                selectionEnd = cursor
            )
        }

        FormatToolKind.ACTION_TIMESTAMP -> {
            val formatted = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
            val updated = buildString(text.length + formatted.length) {
                append(text, 0, start)
                append(formatted)
                append(text, end, text.length)
            }
            val cursor = (start + formatted.length).coerceIn(0, updated.length)
            TextTransformResult(
                text = updated,
                selectionStart = cursor,
                selectionEnd = cursor
            )
        }

        FormatToolKind.ACTION_A2UI_TEMPLATE -> {
            val updated = if (text.isBlank()) {
                A2uiTemplateSnippet
            } else {
                buildString {
                    append(text, 0, start)
                    if (start > 0 && text[start - 1] != '\n') append('\n')
                    append(A2uiTemplateSnippet)
                    append(text, end, text.length)
                }
            }
            TextTransformResult(
                text = updated,
                selectionStart = updated.length,
                selectionEnd = updated.length,
                feedbackMessage = "已插入 A2UI 1.0 示例模板"
            )
        }

        FormatToolKind.ACTION_A2UI_PRETTIFY -> prettifyJsonText(text, start, end)

        FormatToolKind.ACTION_A2UI_VALIDATE -> {
            val result = runCatching { parseA2uiMessages(text) }
            if (result.isSuccess) {
                val count = result.getOrNull()?.size ?: 0
                TextTransformResult(
                    text = text,
                    selectionStart = start,
                    selectionEnd = end,
                    feedbackMessage = "A2UI 1.0 协议校验通过（$count 条消息）"
                )
            } else {
                TextTransformResult(
                    text = text,
                    selectionStart = start,
                    selectionEnd = end,
                    feedbackMessage = result.exceptionOrNull()?.message ?: "A2UI JSON 格式无效",
                    isError = true
                )
            }
        }
    }
}

private fun prettifyJsonText(
    text: String,
    start: Int,
    end: Int
): TextTransformResult {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) {
        return TextTransformResult(
            text = text,
            selectionStart = start,
            selectionEnd = end,
            feedbackMessage = "请先输入 JSON 内容",
            isError = true
        )
    }
    return try {
        val formatted = when {
            trimmed.startsWith("[") -> JSONArray(trimmed).toString(2)
            trimmed.startsWith("{") -> JSONObject(trimmed).toString(2)
            else -> {
                val formattedLines = trimmed.lineSequence()
                    .filter { it.isNotBlank() }
                    .map { line ->
                        val t = line.trim()
                        if (t.startsWith("[")) JSONArray(t).toString(2) else JSONObject(t).toString(2)
                    }
                    .toList()
                formattedLines.joinToString("\n")
            }
        }
        val cursor = formatted.length
        TextTransformResult(
            text = formatted,
            selectionStart = cursor,
            selectionEnd = cursor,
            feedbackMessage = "已完成 JSON 缩进美化"
        )
    } catch (e: Exception) {
        TextTransformResult(
            text = text,
            selectionStart = start,
            selectionEnd = end,
            feedbackMessage = "JSON 语法错误：${e.message?.take(60) ?: "无法格式化"}",
            isError = true
        )
    }
}
