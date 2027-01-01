package com.juhao.murexide.ui.chat.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.juhao.murexide.ui.icons.AppIcons
import java.util.Locale

@Immutable
internal data class CodeCompletionCandidate(
    val id: String,
    val displayText: String,
    val category: String,
    val insertText: String,
    val cursorOffsetInInsert: Int = insertText.length,
    val replaceStart: Int,
    val replaceEnd: Int
)

private data class CompletionEntry(
    val trigger: String,
    val display: String = trigger,
    val category: String,
    val insertText: String = trigger,
    val cursorBackOffset: Int = 0
)

internal object CodeAutocompleteEngine {
    private const val MAX_SUGGESTIONS = 12

    private val fenceLanguageEntries = listOf(
        CompletionEntry("kotlin", "```kotlin", "代码块", "```kotlin\n\n```", cursorBackOffset = 4),
        CompletionEntry("python", "```python", "代码块", "```python\n\n```", cursorBackOffset = 4),
        CompletionEntry("javascript", "```javascript", "代码块", "```javascript\n\n```", cursorBackOffset = 4),
        CompletionEntry("typescript", "```typescript", "代码块", "```typescript\n\n```", cursorBackOffset = 4),
        CompletionEntry("java", "```java", "代码块", "```java\n\n```", cursorBackOffset = 4),
        CompletionEntry("json", "```json", "代码块", "```json\n\n```", cursorBackOffset = 4),
        CompletionEntry("html", "```html", "代码块", "```html\n\n```", cursorBackOffset = 4),
        CompletionEntry("css", "```css", "代码块", "```css\n\n```", cursorBackOffset = 4),
        CompletionEntry("sql", "```sql", "代码块", "```sql\n\n```", cursorBackOffset = 4),
        CompletionEntry("bash", "```bash", "代码块", "```bash\n\n```", cursorBackOffset = 4),
        CompletionEntry("cpp", "```cpp", "代码块", "```cpp\n\n```", cursorBackOffset = 4),
        CompletionEntry("rust", "```rust", "代码块", "```rust\n\n```", cursorBackOffset = 4),
        CompletionEntry("go", "```go", "代码块", "```go\n\n```", cursorBackOffset = 4),
        CompletionEntry("yaml", "```yaml", "代码块", "```yaml\n\n```", cursorBackOffset = 4),
        CompletionEntry("xml", "```xml", "代码块", "```xml\n\n```", cursorBackOffset = 4)
    )

    private val htmlTagEntries = listOf(
        CompletionEntry("<div", "<div>…</div>", "标签", "<div></div>", cursorBackOffset = 6),
        CompletionEntry("<span", "<span>…</span>", "标签", "<span style=\"\"></span>", cursorBackOffset = 9),
        CompletionEntry("<p", "<p>…</p>", "标签", "<p></p>", cursorBackOffset = 4),
        CompletionEntry("<h1", "<h1>…</h1>", "标签", "<h1></h1>", cursorBackOffset = 5),
        CompletionEntry("<h2", "<h2>…</h2>", "标签", "<h2></h2>", cursorBackOffset = 5),
        CompletionEntry("<h3", "<h3>…</h3>", "标签", "<h3></h3>", cursorBackOffset = 5),
        CompletionEntry("<a", "<a href=\"\">…</a>", "标签", "<a href=\"https://\"></a>", cursorBackOffset = 6),
        CompletionEntry("<img", "<img src=\"\"/>", "标签", "<img src=\"https://\" alt=\"\" />", cursorBackOffset = 11),
        CompletionEntry("<pre", "<pre><code>…</code></pre>", "标签", "<pre><code></code></pre>", cursorBackOffset = 13),
        CompletionEntry("<code", "<code>…</code>", "标签", "<code></code>", cursorBackOffset = 7),
        CompletionEntry("<blockquote", "<blockquote>…</blockquote>", "标签", "<blockquote></blockquote>", cursorBackOffset = 13),
        CompletionEntry("<ul", "<ul><li>…</li></ul>", "标签", "<ul>\n  <li></li>\n</ul>", cursorBackOffset = 11),
        CompletionEntry("<ol", "<ol><li>…</li></ol>", "标签", "<ol>\n  <li></li>\n</ol>", cursorBackOffset = 11),
        CompletionEntry("<li", "<li>…</li>", "标签", "<li></li>", cursorBackOffset = 5),
        CompletionEntry("<b", "<b>…</b>", "标签", "<b></b>", cursorBackOffset = 4),
        CompletionEntry("<strong", "<strong>…</strong>", "标签", "<strong></strong>", cursorBackOffset = 9),
        CompletionEntry("<i", "<i>…</i>", "标签", "<i></i>", cursorBackOffset = 4),
        CompletionEntry("<em", "<em>…</em>", "标签", "<em></em>", cursorBackOffset = 5),
        CompletionEntry("<u", "<u>…</u>", "标签", "<u></u>", cursorBackOffset = 4),
        CompletionEntry("<s", "<s>…</s>", "标签", "<s></s>", cursorBackOffset = 4),
        CompletionEntry("<details", "<details>…</details>", "标签", "<details>\n  <summary>点击展开</summary>\n  \n</details>", cursorBackOffset = 11),
        CompletionEntry("<summary", "<summary>…</summary>", "标签", "<summary></summary>", cursorBackOffset = 10),
        CompletionEntry("<table", "<table>…</table>", "标签", "<table>\n  <tr><th>标题</th></tr>\n  <tr><td>内容</td></tr>\n</table>"),
        CompletionEntry("<br", "<br/>", "标签", "<br/>"),
        CompletionEntry("<hr", "<hr/>", "标签", "<hr/>")
    )

    private val htmlAttributeEntries = listOf(
        CompletionEntry("style", "style=\"\"", "属性", "style=\"\"", cursorBackOffset = 1),
        CompletionEntry("href", "href=\"https://\"", "属性", "href=\"https://\"", cursorBackOffset = 1),
        CompletionEntry("src", "src=\"https://\"", "属性", "src=\"https://\"", cursorBackOffset = 1),
        CompletionEntry("alt", "alt=\"\"", "属性", "alt=\"\"", cursorBackOffset = 1),
        CompletionEntry("width", "width=\"\"", "属性", "width=\"\"", cursorBackOffset = 1),
        CompletionEntry("height", "height=\"\"", "属性", "height=\"\"", cursorBackOffset = 1),
        CompletionEntry("color", "color:#1A73E8;", "样式", "color:#1A73E8;"),
        CompletionEntry("background", "background-color:#F1F5F9;", "样式", "background-color:#F1F5F9;"),
        CompletionEntry("padding", "padding:12px;", "样式", "padding:12px;"),
        CompletionEntry("border-radius", "border-radius:10px;", "样式", "border-radius:10px;"),
        CompletionEntry("font-weight", "font-weight:600;", "样式", "font-weight:600;")
    )

    private val a2uiEntries = listOf(
        CompletionEntry("version", "\"version\": \"1.0\"", "协议", "\"version\": \"1.0\""),
        CompletionEntry("createSurface", "\"createSurface\": {…}", "操作", "\"createSurface\": {\n  \"surfaceId\": \"card_1\",\n  \"components\": [\n    \n  ]\n}", cursorBackOffset = 6),
        CompletionEntry("updateComponents", "\"updateComponents\": {…}", "操作", "\"updateComponents\": {\n  \"surfaceId\": \"card_1\",\n  \"components\": [\n    \n  ]\n}", cursorBackOffset = 6),
        CompletionEntry("updateDataModel", "\"updateDataModel\": {…}", "操作", "\"updateDataModel\": {\n  \"surfaceId\": \"card_1\",\n  \"path\": \"/\",\n  \"value\": {}\n}", cursorBackOffset = 3),
        CompletionEntry("deleteSurface", "\"deleteSurface\": {…}", "操作", "\"deleteSurface\": {\n  \"surfaceId\": \"card_1\"\n}"),
        CompletionEntry("surfaceId", "\"surfaceId\": \"\"", "字段", "\"surfaceId\": \"\"", cursorBackOffset = 1),
        CompletionEntry("components", "\"components\": []", "字段", "\"components\": [\n  \n]", cursorBackOffset = 2),
        CompletionEntry("dataModel", "\"dataModel\": {}", "字段", "\"dataModel\": {\n  \n}", cursorBackOffset = 2),
        CompletionEntry("component", "\"component\": \"\"", "字段", "\"component\": \"\"", cursorBackOffset = 1),
        CompletionEntry("Column", "Column 组件", "组件", "\"Column\""),
        CompletionEntry("Row", "Row 组件", "组件", "\"Row\""),
        CompletionEntry("Card", "Card 组件", "组件", "\"Card\""),
        CompletionEntry("Text", "Text 组件", "组件", "\"Text\""),
        CompletionEntry("Button", "Button 组件", "组件", "\"Button\""),
        CompletionEntry("Image", "Image 组件", "组件", "\"Image\""),
        CompletionEntry("TextField", "TextField 组件", "组件", "\"TextField\""),
        CompletionEntry("CheckBox", "CheckBox 组件", "组件", "\"CheckBox\""),
        CompletionEntry("ChoicePicker", "ChoicePicker 组件", "组件", "\"ChoicePicker\""),
        CompletionEntry("Slider", "Slider 组件", "组件", "\"Slider\""),
        CompletionEntry("Tabs", "Tabs 组件", "组件", "\"Tabs\""),
        CompletionEntry("Modal", "Modal 组件", "组件", "\"Modal\""),
        CompletionEntry("Divider", "Divider 组件", "组件", "\"Divider\""),
        CompletionEntry("Icon", "Icon 组件", "组件", "\"Icon\""),
        CompletionEntry("List", "List 组件", "组件", "\"List\""),
        CompletionEntry("children", "\"children\": []", "字段", "\"children\": [\"\"]", cursorBackOffset = 2),
        CompletionEntry("child", "\"child\": \"\"", "字段", "\"child\": \"\"", cursorBackOffset = 1),
        CompletionEntry("text", "\"text\": \"\"", "字段", "\"text\": \"\"", cursorBackOffset = 1),
        CompletionEntry("url", "\"url\": \"https://\"", "字段", "\"url\": \"https://\"", cursorBackOffset = 1),
        CompletionEntry("label", "\"label\": \"\"", "字段", "\"label\": \"\"", cursorBackOffset = 1),
        CompletionEntry("value", "\"value\": \"\"", "字段", "\"value\": \"\"", cursorBackOffset = 1),
        CompletionEntry("variant", "\"variant\": \"\"", "字段", "\"variant\": \"primary\"", cursorBackOffset = 1),
        CompletionEntry("primary", "\"primary\"", "样式", "\"primary\""),
        CompletionEntry("borderless", "\"borderless\"", "样式", "\"borderless\""),
        CompletionEntry("action", "\"action\": {\"event\": …}", "事件", "\"action\": {\n  \"event\": {\n    \"name\": \"click\"\n  }\n}", cursorBackOffset = 10),
        CompletionEntry("event", "\"event\": {\"name\": …}", "事件", "\"event\": {\n  \"name\": \"click\"\n}", cursorBackOffset = 6),
        CompletionEntry("functionCall", "\"functionCall\": {…}", "函数", "\"functionCall\": {\n  \"call\": \"openUrl\",\n  \"args\": {\"url\": \"https://\"}\n}", cursorBackOffset = 5),
        CompletionEntry("@path", "{\"@path\": \"/\"}", "绑定", "{\"@path\": \"/\"}" , cursorBackOffset = 2),
        CompletionEntry("@call", "{\"@call\": \"\"}", "函数", "{\"@call\": \"formatString\", \"args\": {}}", cursorBackOffset = 2)
    )

    private val languageKeywords: Map<String, List<CompletionEntry>> = mapOf(
        "kotlin" to listOf(
            CompletionEntry("fun", "fun …()", "关键字", "fun () {\n  \n}", cursorBackOffset = 8),
            CompletionEntry("suspend", "suspend fun", "关键字", "suspend fun "),
            CompletionEntry("val", "val", "关键字", "val "),
            CompletionEntry("var", "var", "关键字", "var "),
            CompletionEntry("class", "class", "关键字", "class "),
            CompletionEntry("data", "data class", "关键字", "data class "),
            CompletionEntry("sealed", "sealed interface", "关键字", "sealed interface "),
            CompletionEntry("object", "object", "关键字", "object "),
            CompletionEntry("interface", "interface", "关键字", "interface "),
            CompletionEntry("when", "when (…) {…}", "关键字", "when () {\n  \n}", cursorBackOffset = 8),
            CompletionEntry("if", "if (…) {…}", "关键字", "if () {\n  \n}", cursorBackOffset = 8),
            CompletionEntry("else", "else", "关键字", "else "),
            CompletionEntry("for", "for (item in …)", "关键字", "for (item in ) {\n  \n}", cursorBackOffset = 8),
            CompletionEntry("while", "while (…)", "关键字", "while () {\n  \n}", cursorBackOffset = 8),
            CompletionEntry("return", "return", "关键字", "return "),
            CompletionEntry("private", "private", "关键字", "private "),
            CompletionEntry("internal", "internal", "关键字", "internal "),
            CompletionEntry("override", "override", "关键字", "override "),
            CompletionEntry("import", "import", "关键字", "import "),
            CompletionEntry("println", "println(…)", "函数", "println()", cursorBackOffset = 1),
            CompletionEntry("listOf", "listOf(…)", "函数", "listOf()", cursorBackOffset = 1),
            CompletionEntry("mapOf", "mapOf(…)", "函数", "mapOf()", cursorBackOffset = 1),
            CompletionEntry("remember", "remember { … }", "Compose", "remember {  }", cursorBackOffset = 2),
            CompletionEntry("LaunchedEffect", "LaunchedEffect(…) {…}", "Compose", "LaunchedEffect(Unit) {\n  \n}", cursorBackOffset = 2),
            CompletionEntry("Composable", "@Composable", "Compose", "@Composable\nfun ")
        ),
        "java" to listOf(
            CompletionEntry("public", "public", "关键字", "public "),
            CompletionEntry("private", "private", "关键字", "private "),
            CompletionEntry("protected", "protected", "关键字", "protected "),
            CompletionEntry("static", "static", "关键字", "static "),
            CompletionEntry("final", "final", "关键字", "final "),
            CompletionEntry("class", "class", "关键字", "class "),
            CompletionEntry("interface", "interface", "关键字", "interface "),
            CompletionEntry("void", "void", "关键字", "void "),
            CompletionEntry("return", "return", "关键字", "return "),
            CompletionEntry("new", "new", "关键字", "new "),
            CompletionEntry("System.out.println", "System.out.println(…)", "函数", "System.out.println();", cursorBackOffset = 2),
            CompletionEntry("String", "String", "类型", "String "),
            CompletionEntry("List", "List<…>", "类型", "List<>", cursorBackOffset = 1),
            CompletionEntry("Map", "Map<…>", "类型", "Map<>", cursorBackOffset = 1)
        ),
        "python" to listOf(
            CompletionEntry("def", "def …():", "关键字", "def ():\n    ", cursorBackOffset = 8),
            CompletionEntry("async", "async def …():", "关键字", "async def ():\n    ", cursorBackOffset = 8),
            CompletionEntry("class", "class …:", "关键字", "class :\n    ", cursorBackOffset = 6),
            CompletionEntry("import", "import", "关键字", "import "),
            CompletionEntry("from", "from … import", "关键字", "from  import ", cursorBackOffset = 8),
            CompletionEntry("if", "if …:", "关键字", "if :\n    ", cursorBackOffset = 6),
            CompletionEntry("elif", "elif …:", "关键字", "elif :\n    ", cursorBackOffset = 6),
            CompletionEntry("else", "else:", "关键字", "else:\n    "),
            CompletionEntry("for", "for … in …:", "关键字", "for item in :\n    ", cursorBackOffset = 6),
            CompletionEntry("while", "while …:", "关键字", "while :\n    ", cursorBackOffset = 6),
            CompletionEntry("return", "return", "关键字", "return "),
            CompletionEntry("try", "try / except", "关键字", "try:\n    \nexcept Exception as e:\n    ", cursorBackOffset = 29),
            CompletionEntry("with", "with … as …:", "关键字", "with  as f:\n    ", cursorBackOffset = 11),
            CompletionEntry("print", "print(…)", "函数", "print()", cursorBackOffset = 1),
            CompletionEntry("len", "len(…)", "函数", "len()", cursorBackOffset = 1),
            CompletionEntry("range", "range(…)", "函数", "range()", cursorBackOffset = 1),
            CompletionEntry("True", "True", "常量", "True"),
            CompletionEntry("False", "False", "常量", "False"),
            CompletionEntry("None", "None", "常量", "None")
        ),
        "javascript" to listOf(
            CompletionEntry("function", "function …()", "关键字", "function () {\n  \n}", cursorBackOffset = 8),
            CompletionEntry("const", "const", "关键字", "const "),
            CompletionEntry("let", "let", "关键字", "let "),
            CompletionEntry("async", "async function", "关键字", "async function () {\n  \n}", cursorBackOffset = 8),
            CompletionEntry("await", "await", "关键字", "await "),
            CompletionEntry("return", "return", "关键字", "return "),
            CompletionEntry("import", "import … from", "关键字", "import  from '';", cursorBackOffset = 9),
            CompletionEntry("export", "export default", "关键字", "export default "),
            CompletionEntry("class", "class", "关键字", "class "),
            CompletionEntry("interface", "interface", "关键字", "interface "),
            CompletionEntry("type", "type", "关键字", "type "),
            CompletionEntry("console.log", "console.log(…)", "函数", "console.log()", cursorBackOffset = 1),
            CompletionEntry("Promise", "Promise.all(…)", "类型", "Promise.all([])", cursorBackOffset = 2),
            CompletionEntry("JSON.stringify", "JSON.stringify(…)", "函数", "JSON.stringify()", cursorBackOffset = 1)
        ),
        "sql" to listOf(
            CompletionEntry("SELECT", "SELECT … FROM", "SQL", "SELECT * FROM "),
            CompletionEntry("WHERE", "WHERE", "SQL", "WHERE "),
            CompletionEntry("INSERT", "INSERT INTO", "SQL", "INSERT INTO  VALUES ()", cursorBackOffset = 10),
            CompletionEntry("UPDATE", "UPDATE … SET", "SQL", "UPDATE  SET ", cursorBackOffset = 5),
            CompletionEntry("DELETE", "DELETE FROM", "SQL", "DELETE FROM "),
            CompletionEntry("CREATE", "CREATE TABLE", "SQL", "CREATE TABLE  (\n  \n);", cursorBackOffset = 8),
            CompletionEntry("ORDER", "ORDER BY", "SQL", "ORDER BY "),
            CompletionEntry("GROUP", "GROUP BY", "SQL", "GROUP BY "),
            CompletionEntry("JOIN", "LEFT JOIN … ON", "SQL", "LEFT JOIN  ON ", cursorBackOffset = 4),
            CompletionEntry("LIMIT", "LIMIT", "SQL", "LIMIT ")
        ),
        "bash" to listOf(
            CompletionEntry("echo", "echo", "Shell", "echo \"\"", cursorBackOffset = 1),
            CompletionEntry("export", "export", "Shell", "export "),
            CompletionEntry("if", "if [ … ]; then", "Shell", "if [  ]; then\n  \nfi", cursorBackOffset = 14),
            CompletionEntry("for", "for i in …; do", "Shell", "for i in ; do\n  \ndone", cursorBackOffset = 12),
            CompletionEntry("function", "function", "Shell", "function () {\n  \n}", cursorBackOffset = 8),
            CompletionEntry("curl", "curl -X POST", "Shell", "curl -X POST ")
        ),
        "cpp" to listOf(
            CompletionEntry("#include", "#include <…>", "预处理", "#include <>", cursorBackOffset = 1),
            CompletionEntry("int", "int main()", "类型", "int main() {\n  return 0;\n}"),
            CompletionEntry("std::string", "std::string", "类型", "std::string "),
            CompletionEntry("std::vector", "std::vector<…>", "类型", "std::vector<>", cursorBackOffset = 1),
            CompletionEntry("std::cout", "std::cout << …", "函数", "std::cout <<  << std::endl;", cursorBackOffset = 14),
            CompletionEntry("struct", "struct", "关键字", "struct "),
            CompletionEntry("class", "class", "关键字", "class "),
            CompletionEntry("auto", "auto", "关键字", "auto "),
            CompletionEntry("const", "const", "关键字", "const "),
            CompletionEntry("return", "return", "关键字", "return "),
            CompletionEntry("fn", "fn …()", "Rust/Go", "fn () {\n  \n}", cursorBackOffset = 8),
            CompletionEntry("func", "func …()", "Go", "func () {\n  \n}", cursorBackOffset = 8),
            CompletionEntry("let", "let mut", "Rust", "let mut ")
        )
    )

    fun computeSuggestions(
        text: String,
        selectionStart: Int,
        selectionEnd: Int,
        sendType: String
    ): List<CodeCompletionCandidate> {
        if (text.isEmpty() || selectionStart != selectionEnd) return emptyList()
        val cursor = selectionStart.coerceIn(0, text.length)
        if (cursor == 0) return emptyList()

        val lineStart = text.lastIndexOf('\n', cursor - 1).let { if (it < 0) 0 else it + 1 }
        val linePrefix = text.substring(lineStart, cursor)

        // 1. Check if typing a Markdown code fence opener like ``` or ```ko
        val trimmedLine = linePrefix.trimStart()
        if (trimmedLine.startsWith("```") && !trimmedLine.drop(3).contains('`')) {
            val langQuery = trimmedLine.drop(3).trim()
            val replaceFrom = lineStart + linePrefix.indexOf("```")
            val hasClosingFenceBelow = hasUnmatchedFenceBelow(text, cursor)
            return fenceLanguageEntries
                .filter { langQuery.isEmpty() || it.trigger.startsWith(langQuery, ignoreCase = true) }
                .take(MAX_SUGGESTIONS)
                .map { entry ->
                    val insert = if (hasClosingFenceBelow) {
                        "```${entry.trigger}"
                    } else {
                        entry.insertText
                    }
                    val cursorOffset = if (hasClosingFenceBelow) {
                        insert.length
                    } else {
                        (insert.length - entry.cursorBackOffset).coerceIn(0, insert.length)
                    }
                    CodeCompletionCandidate(
                        id = "fence_${entry.trigger}",
                        displayText = entry.display,
                        category = entry.category,
                        insertText = insert,
                        cursorOffsetInInsert = cursorOffset,
                        replaceStart = replaceFrom,
                        replaceEnd = cursor
                    )
                }
        }

        // 2. Check if cursor is inside a fenced code block ```lang
        val activeFenceLang = detectEnclosingFenceLanguage(text, cursor)
        if (activeFenceLang != null) {
            val normalized = normalizeCompletionLang(activeFenceLang)
            if (normalized == "json" || normalized == "a2ui") {
                return matchA2uiCompletions(text, cursor, linePrefix)
            }
            if (normalized == "html" || normalized == "xml") {
                return matchHtmlCompletions(text, cursor, linePrefix)
            }
            return matchLanguageCompletions(normalized, text, cursor)
        }

        // 3. Mode-specific completions
        return when (sendType) {
            "a2ui" -> matchA2uiCompletions(text, cursor, linePrefix)
            "html" -> matchHtmlCompletions(text, cursor, linePrefix)
            "markdown", "text" -> {
                if (sendType == "markdown" && linePrefix.contains('<')) {
                    matchHtmlCompletions(text, cursor, linePrefix)
                } else {
                    matchMarkdownCompletions(text, cursor, linePrefix)
                }
            }
            else -> emptyList()
        }
    }

    private fun hasUnmatchedFenceBelow(text: String, cursor: Int): Boolean {
        if (cursor >= text.length) return false
        val rest = text.substring(cursor)
        return Regex("(?m)^\\s*```\\s*$").containsMatchIn(rest)
    }

    internal fun detectEnclosingFenceLanguage(text: String, cursor: Int): String? {
        val before = text.substring(0, cursor.coerceIn(0, text.length))
        var insideFence = false
        var currentLang = ""
        for (line in before.split('\n')) {
            val trimmed = line.trimStart()
            if (trimmed.startsWith("```")) {
                if (!insideFence) {
                    insideFence = true
                    currentLang = trimmed.drop(3).trim().substringBefore(' ').lowercase(Locale.ROOT)
                } else {
                    insideFence = false
                    currentLang = ""
                }
            }
        }
        return if (insideFence) currentLang else null
    }

    private fun normalizeCompletionLang(lang: String): String = when (lang.lowercase(Locale.ROOT)) {
        "kt", "kts", "kotlin" -> "kotlin"
        "java" -> "java"
        "py", "python" -> "python"
        "js", "jsx", "ts", "tsx", "javascript", "typescript" -> "javascript"
        "sql", "sqlite", "mysql", "postgres" -> "sql"
        "sh", "bash", "zsh", "shell" -> "bash"
        "c", "cpp", "cc", "cxx", "h", "hpp", "rs", "rust", "go", "golang" -> "cpp"
        "json", "jsonc", "a2ui" -> "a2ui"
        "html", "htm", "xml", "svg" -> "html"
        else -> "kotlin"
    }

    private fun matchA2uiCompletions(
        text: String,
        cursor: Int,
        linePrefix: String
    ): List<CodeCompletionCandidate> {
        var tokenStart = cursor
        while (tokenStart > 0) {
            val ch = text[tokenStart - 1]
            if (ch.isLetterOrDigit() || ch == '@' || ch == '_') {
                tokenStart--
            } else {
                break
            }
        }
        val rawToken = text.substring(tokenStart, cursor)
        val hasLeadingQuote = tokenStart > 0 && text[tokenStart - 1] == '"'
        val hasTrailingQuote = cursor < text.length && text[cursor] == '"'

        if (rawToken.isEmpty() && !hasLeadingQuote) return emptyList()
        if (rawToken.isEmpty() && hasLeadingQuote) {
            // Just typed `"`, offer top A2UI keys/components
            val repStart = tokenStart - 1
            val repEnd = if (hasTrailingQuote) cursor + 1 else cursor
            return a2uiEntries.take(8).map { entry ->
                entry.toCandidate(idPrefix = "a2ui", replaceStart = repStart, replaceEnd = repEnd)
            }
        }

        val repStart = if (hasLeadingQuote) tokenStart - 1 else tokenStart
        val repEnd = if (hasLeadingQuote && hasTrailingQuote) cursor + 1 else cursor
        return a2uiEntries
            .filter {
                it.trigger.startsWith(rawToken, ignoreCase = true) &&
                    !it.trigger.equals(rawToken, ignoreCase = false)
            }
            .take(MAX_SUGGESTIONS)
            .map { entry ->
                // If user is typing inside quotes as a value (after ':'), keep value-only for non-key entries
                val afterColon = linePrefix.substringBeforeLast('"', "").trimEnd().endsWith(":")
                val effectiveEntry = if (afterColon && entry.insertText.contains(":") && !entry.trigger.startsWith("@")) {
                    entry.copy(
                        insertText = "\"${entry.trigger}\"",
                        cursorBackOffset = 0
                    )
                } else {
                    entry
                }
                effectiveEntry.toCandidate(idPrefix = "a2ui", replaceStart = repStart, replaceEnd = repEnd)
            }
    }

    private fun matchHtmlCompletions(
        text: String,
        cursor: Int,
        linePrefix: String
    ): List<CodeCompletionCandidate> {
        val lastOpenAngle = linePrefix.lastIndexOf('<')
        val lastCloseAngle = linePrefix.lastIndexOf('>')
        if (lastOpenAngle > lastCloseAngle) {
            val tagFragment = linePrefix.substring(lastOpenAngle)
            val lineStart = cursor - linePrefix.length
            // Typing tag name like `<` or `<di`
            if (!tagFragment.contains(' ')) {
                val replaceStart = lineStart + lastOpenAngle
                val replaceEnd = if (cursor < text.length && text[cursor] == '>') cursor + 1 else cursor
                return htmlTagEntries
                    .filter {
                        tagFragment == "<" ||
                            (it.trigger.startsWith(tagFragment, ignoreCase = true) &&
                                !it.trigger.equals(tagFragment, ignoreCase = true))
                    }
                    .take(MAX_SUGGESTIONS)
                    .map { it.toCandidate("html_tag", replaceStart, replaceEnd) }
            } else {
                // Inside `<tag attr...`, match HTML attribute or CSS property
                var tokenStart = cursor
                while (tokenStart > 0 && (text[tokenStart - 1].isLetterOrDigit() || text[tokenStart - 1] == '-')) {
                    tokenStart--
                }
                val attrPrefix = text.substring(tokenStart, cursor)
                if (attrPrefix.isEmpty()) return emptyList()
                return htmlAttributeEntries
                    .filter {
                        it.trigger.startsWith(attrPrefix, ignoreCase = true) &&
                            !it.trigger.equals(attrPrefix, ignoreCase = true)
                    }
                    .take(MAX_SUGGESTIONS)
                    .map { it.toCandidate("html_attr", tokenStart, cursor) }
            }
        }
        return emptyList()
    }

    private fun matchMarkdownCompletions(
        text: String,
        cursor: Int,
        linePrefix: String
    ): List<CodeCompletionCandidate> {
        val trimmed = linePrefix.trimStart()
        if (trimmed == "`" || trimmed == "``") {
            val repStart = cursor - trimmed.length
            return fenceLanguageEntries.take(8).map { entry ->
                CodeCompletionCandidate(
                    id = "md_fence_${entry.trigger}",
                    displayText = entry.display,
                    category = entry.category,
                    insertText = entry.insertText,
                    cursorOffsetInInsert = entry.insertText.length - entry.cursorBackOffset,
                    replaceStart = repStart,
                    replaceEnd = cursor
                )
            }
        }
        return emptyList()
    }

    private fun matchLanguageCompletions(
        lang: String,
        text: String,
        cursor: Int
    ): List<CodeCompletionCandidate> {
        var tokenStart = cursor
        while (tokenStart > 0) {
            val ch = text[tokenStart - 1]
            if (ch.isLetterOrDigit() || ch == '_' || ch == '#' || ch == ':' || ch == '.') {
                tokenStart--
            } else {
                break
            }
        }
        val token = text.substring(tokenStart, cursor)
        if (token.isEmpty()) return emptyList()
        val entries = languageKeywords[lang] ?: languageKeywords["kotlin"].orEmpty()
        return entries
            .filter {
                it.trigger.startsWith(token, ignoreCase = lang == "sql") &&
                    it.trigger != token
            }
            .take(MAX_SUGGESTIONS)
            .map { it.toCandidate("kw_$lang", tokenStart, cursor) }
    }

    private fun CompletionEntry.toCandidate(
        idPrefix: String,
        replaceStart: Int,
        replaceEnd: Int
    ): CodeCompletionCandidate {
        val offset = (insertText.length - cursorBackOffset).coerceIn(0, insertText.length)
        return CodeCompletionCandidate(
            id = "${idPrefix}_$trigger",
            displayText = display,
            category = category,
            insertText = insertText,
            cursorOffsetInInsert = offset,
            replaceStart = replaceStart,
            replaceEnd = replaceEnd
        )
    }

    fun applyCandidate(
        current: TextFieldValue,
        candidate: CodeCompletionCandidate
    ): TextFieldValue {
        val text = current.text
        val safeStart = candidate.replaceStart.coerceIn(0, text.length)
        val safeEnd = candidate.replaceEnd.coerceIn(safeStart, text.length)
        val updated = buildString(text.length + candidate.insertText.length) {
            append(text, 0, safeStart)
            append(candidate.insertText)
            append(text, safeEnd, text.length)
        }
        val cursor = (safeStart + candidate.cursorOffsetInInsert).coerceIn(0, updated.length)
        return TextFieldValue(
            text = updated,
            selection = TextRange(cursor, cursor)
        )
    }

    /**
     * Smart auto-indentation & pair expansion for code/markup editing (when composition == null).
     * Safely returns the unmodified [newValue] if no smart code assist applies.
     */
    fun applySmartCodeTyping(
        oldValue: TextFieldValue,
        newValue: TextFieldValue,
        sendType: String,
        hasMentions: Boolean
    ): TextFieldValue {
        if (hasMentions || newValue.composition != null || !newValue.selection.collapsed) {
            return newValue
        }
        val oldText = oldValue.text
        val newText = newValue.text
        if (newText.length != oldText.length + 1) return newValue

        val cursor = newValue.selection.start
        if (cursor <= 0 || cursor > newText.length) return newValue
        val insertedChar = newText[cursor - 1]

        val isCodeMode = sendType == "a2ui" ||
            sendType == "html" ||
            detectEnclosingFenceLanguage(newText, cursor) != null

        if (!isCodeMode) return newValue

        // Smart auto-indent on newline
        if (insertedChar == '\n') {
            val prevNewline = newText.lastIndexOf('\n', (cursor - 2).coerceAtLeast(0))
            val prevLineStart = if (prevNewline < 0 || cursor <= 1) 0 else prevNewline + 1
            val prevLine = newText.substring(prevLineStart, cursor - 1)
            val baseIndent = prevLine.takeWhile { it == ' ' || it == '\t' }
            val trimmedPrev = prevLine.trimEnd()
            val opensBlock = trimmedPrev.endsWith("{") ||
                trimmedPrev.endsWith("[") ||
                trimmedPrev.endsWith("(")
            val nextChar = newText.getOrNull(cursor)
            val matchingClose = (trimmedPrev.endsWith("{") && nextChar == '}') ||
                (trimmedPrev.endsWith("[") && nextChar == ']') ||
                (trimmedPrev.endsWith("(") && nextChar == ')')

            if (matchingClose) {
                val innerIndent = "$baseIndent  "
                val expanded = buildString(newText.length + innerIndent.length + baseIndent.length + 1) {
                    append(newText, 0, cursor)
                    append(innerIndent)
                    append('\n')
                    append(baseIndent)
                    append(newText, cursor, newText.length)
                }
                val newCursor = cursor + innerIndent.length
                return TextFieldValue(expanded, TextRange(newCursor, newCursor))
            } else if (baseIndent.isNotEmpty() || opensBlock) {
                val nextIndent = if (opensBlock) "$baseIndent  " else baseIndent
                if (nextIndent.isNotEmpty()) {
                    val expanded = buildString(newText.length + nextIndent.length) {
                        append(newText, 0, cursor)
                        append(nextIndent)
                        append(newText, cursor, newText.length)
                    }
                    val newCursor = cursor + nextIndent.length
                    return TextFieldValue(expanded, TextRange(newCursor, newCursor))
                }
            }
        }

        // Smart pair closing for `{`, `[`, `(` when next char is whitespace, newline, comma, or end
        val closingPair = when (insertedChar) {
            '{' -> '}'
            '[' -> ']'
            '(' -> ')'
            else -> null
        }
        if (closingPair != null) {
            val nextChar = newText.getOrNull(cursor)
            if (nextChar == null || nextChar.isWhitespace() || nextChar == ',' || nextChar == '}' || nextChar == ']' || nextChar == ')') {
                val paired = buildString(newText.length + 1) {
                    append(newText, 0, cursor)
                    append(closingPair)
                    append(newText, cursor, newText.length)
                }
                return TextFieldValue(paired, TextRange(cursor, cursor))
            }
        }

        return newValue
    }
}

@Composable
internal fun CodeAutocompleteFloatingBar(
    suggestions: List<CodeCompletionCandidate>,
    onSelectCandidate: (CodeCompletionCandidate) -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = suggestions.isNotEmpty(),
        enter = fadeIn(tween(140)) + slideInVertically(
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow
            ),
            initialOffsetY = { it / 2 }
        ),
        exit = fadeOut(tween(110)) + slideOutVertically(
            animationSpec = tween(110),
            targetOffsetY = { it / 2 }
        ),
        modifier = modifier
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.97f),
            tonalElevation = 4.dp,
            shadowElevation = 6.dp,
            border = BorderStroke(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("code_autocomplete_bar")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = AppIcons.Code,
                    contentDescription = "代码自动补全",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(start = 4.dp)
                        .size(16.dp)
                )

                LazyRow(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items(suggestions, key = { it.id }) { candidate ->
                        Surface(
                            onClick = { onSelectCandidate(candidate) },
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("autocomplete_chip_${candidate.id}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .heightIn(min = 32.dp)
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(
                                    text = candidate.displayText,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    maxLines = 1
                                )
                                Text(
                                    text = candidate.category,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.68f),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
