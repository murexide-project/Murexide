package com.juhao.murexide.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.LruCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import com.juhao.murexide.data.MentionToken
import com.juhao.murexide.utils.LegacyStoragePermissionRequiredException
import com.juhao.murexide.utils.requestLegacyStoragePermission
import com.juhao.murexide.utils.saveMediaFileToDownloads
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal enum class SyntaxTokenKind {
    KEYWORD,
    TYPE,
    STRING,
    NUMBER,
    COMMENT,
    FUNCTION,
    PROPERTY,
    TAG,
    PUNCTUATION,
    ADDED,
    REMOVED
}

internal data class SyntaxSpan(
    val start: Int,
    val end: Int,
    val kind: SyntaxTokenKind
)

internal data class SyntaxPalette(
    val keyword: Color,
    val type: Color,
    val string: Color,
    val number: Color,
    val comment: Color,
    val function: Color,
    val property: Color,
    val tag: Color,
    val punctuation: Color,
    val added: Color,
    val removed: Color
) {
    fun styleFor(kind: SyntaxTokenKind): SpanStyle = when (kind) {
        SyntaxTokenKind.KEYWORD -> SpanStyle(color = keyword, fontWeight = FontWeight.Medium)
        SyntaxTokenKind.TYPE -> SpanStyle(color = type)
        SyntaxTokenKind.STRING -> SpanStyle(color = string)
        SyntaxTokenKind.NUMBER -> SpanStyle(color = number)
        SyntaxTokenKind.COMMENT -> SpanStyle(color = comment, fontStyle = FontStyle.Italic)
        SyntaxTokenKind.FUNCTION -> SpanStyle(color = function)
        SyntaxTokenKind.PROPERTY -> SpanStyle(color = property)
        SyntaxTokenKind.TAG -> SpanStyle(color = tag, fontWeight = FontWeight.Medium)
        SyntaxTokenKind.PUNCTUATION -> SpanStyle(color = punctuation)
        SyntaxTokenKind.ADDED -> SpanStyle(color = added)
        SyntaxTokenKind.REMOVED -> SpanStyle(color = removed)
    }

    companion object {
        val Dark = SyntaxPalette(
            keyword = Color(0xFFC792EA),
            type = Color(0xFFFFCB6B),
            string = Color(0xFFC3E88D),
            number = Color(0xFFF78C6C),
            comment = Color(0xFF7F8C98),
            function = Color(0xFF82AAFF),
            property = Color(0xFF89DDFF),
            tag = Color(0xFFF07178),
            punctuation = Color(0xFF94A3B8),
            added = Color(0xFFA5D6A7),
            removed = Color(0xFFEF9A9A)
        )

        val Light = SyntaxPalette(
            keyword = Color(0xFF7C3AED),
            type = Color(0xFFB45309),
            string = Color(0xFF15803D),
            number = Color(0xFFC2410C),
            comment = Color(0xFF64748B),
            function = Color(0xFF1D4ED8),
            property = Color(0xFF0F766E),
            tag = Color(0xFFB91C1C),
            punctuation = Color(0xFF475569),
            added = Color(0xFF166534),
            removed = Color(0xFF991B1B)
        )

        fun forTheme(isDark: Boolean): SyntaxPalette = if (isDark) Dark else Light
    }
}

internal data class CodeDownloadInfo(
    val fileName: String,
    val extension: String,
    val mimeType: String
)

internal object CodeSyntaxHighlighter {
    private const val MAX_HIGHLIGHT_CHARS = 48_000
    private const val MAX_COMPOSER_HIGHLIGHT_CHARS = 16_384
    private const val SPAN_CACHE_SIZE = 256

    private data class CacheKey(
        val language: String,
        val code: String
    )

    private val spanCache = object : LruCache<CacheKey, List<SyntaxSpan>>(SPAN_CACHE_SIZE) {}

    private val kotlinKeywords = setOf(
        "package", "import", "class", "interface", "object", "fun", "val", "var",
        "if", "else", "when", "for", "while", "do", "return", "break", "continue",
        "throw", "try", "catch", "finally", "in", "is", "as", "this", "super",
        "null", "true", "false", "override", "private", "protected", "public",
        "internal", "open", "abstract", "sealed", "data", "enum", "companion",
        "suspend", "inline", "reified", "crossinline", "noinline", "lateinit",
        "by", "get", "set", "init", "constructor", "typealias", "where", "const", "vararg"
    )

    private val javaKeywords = setOf(
        "package", "import", "class", "interface", "enum", "record", "extends", "implements",
        "public", "private", "protected", "static", "final", "abstract", "synchronized",
        "volatile", "transient", "native", "void", "if", "else", "switch", "case", "default",
        "for", "while", "do", "return", "break", "continue", "throw", "throws", "try",
        "catch", "finally", "new", "this", "super", "instanceof", "var", "yield"
    )

    private val pythonKeywords = setOf(
        "def", "class", "import", "from", "as", "if", "elif", "else", "for", "while",
        "break", "continue", "return", "yield", "pass", "raise", "try", "except",
        "finally", "with", "lambda", "and", "or", "not", "in", "is", "global",
        "nonlocal", "assert", "del", "async", "await", "match", "case"
    )

    private val jsTsKeywords = setOf(
        "function", "const", "let", "var", "if", "else", "switch", "case", "default",
        "for", "while", "do", "return", "break", "continue", "throw", "try", "catch",
        "finally", "class", "extends", "implements", "interface", "type", "enum",
        "import", "export", "from", "as", "default", "new", "this", "super", "typeof",
        "instanceof", "in", "of", "async", "await", "yield", "static", "get", "set",
        "public", "private", "protected", "readonly", "namespace", "declare", "keyof"
    )

    private val cFamilyKeywords = setOf(
        "auto", "break", "case", "catch", "class", "const", "constexpr", "continue",
        "default", "delete", "do", "else", "enum", "explicit", "export", "extern",
        "for", "friend", "goto", "if", "inline", "mutable", "namespace", "new",
        "noexcept", "operator", "override", "private", "protected", "public", "return",
        "sizeof", "static", "static_cast", "dynamic_cast", "reinterpret_cast", "const_cast",
        "struct", "switch", "template", "this", "throw", "try", "typedef", "typename",
        "union", "using", "virtual", "void", "volatile", "while",
        "fn", "let", "mut", "pub", "impl", "trait", "use", "mod", "crate", "match",
        "where", "unsafe", "move", "ref", "func", "defer", "go", "chan", "select", "fallthrough"
    )

    private val cFamilyTypes = setOf(
        "int", "long", "short", "char", "float", "double", "bool", "boolean", "byte",
        "size_t", "uint8_t", "uint16_t", "uint32_t", "uint64_t", "int8_t", "int16_t",
        "int32_t", "int64_t", "string", "String", "i8", "i16", "i32", "i64", "i128",
        "isize", "u8", "u16", "u32", "u64", "u128", "usize", "f32", "f64", "str",
        "Vec", "Option", "Result", "Box", "Rc", "Arc"
    )

    private val luaKeywords = setOf(
        "and", "break", "do", "else", "elseif", "end", "for", "function", "goto",
        "if", "in", "local", "not", "or", "repeat", "return", "then", "until", "while"
    )

    private val shellKeywords = setOf(
        "if", "then", "else", "elif", "fi", "case", "esac", "for", "in", "while",
        "until", "do", "done", "function", "select", "time", "export", "local",
        "readonly", "return", "exit", "unset", "shift", "source", "echo", "cd", "set"
    )

    private val sqlKeywords = setOf(
        "select", "from", "where", "insert", "into", "values", "update", "set", "delete",
        "create", "table", "alter", "drop", "index", "view", "join", "inner", "left",
        "right", "full", "outer", "on", "as", "and", "or", "not", "in", "is", "null",
        "like", "between", "exists", "group", "by", "order", "asc", "desc", "having",
        "limit", "offset", "union", "all", "distinct", "case", "when", "then", "else",
        "end", "primary", "key", "foreign", "references", "default", "constraint",
        "begin", "commit", "rollback", "transaction", "pragma", "with"
    )

    private val literalConstants = setOf(
        "true", "false", "null", "nil", "None", "True", "False", "undefined", "NaN", "Infinity"
    )

    private val a2uiHighlightKeys = setOf(
        "createSurface", "updateComponents", "updateDataModel", "deleteSurface",
        "callRendererFunction", "agentFunctionResponse", "surfaceId", "catalogId",
        "components", "dataModel", "version", "action"
    )

    private enum class LangFamily {
        KOTLIN,
        JAVA,
        PYTHON,
        JSTS,
        CFAMILY,
        LUA,
        SHELL,
        SQL,
        JSON_A2UI,
        HTML_XML,
        CSS,
        YAML_TOML,
        DIFF,
        MARKDOWN,
        GENERIC
    }

    fun normalizeLanguage(language: String?, codeSample: String = ""): String {
        val cleaned = language
            ?.trim()
            ?.lowercase(Locale.ROOT)
            ?.substringBefore(' ')
            ?.substringBefore('{')
            ?.substringBefore(':')
            .orEmpty()
        if (cleaned.isNotEmpty()) return cleaned
        return detectLanguageFromCode(codeSample)
    }

    private fun detectLanguageFromCode(code: String): String {
        val trimmed = code.trimStart()
        if (trimmed.isEmpty()) return ""
        return when {
            trimmed.startsWith("{") || trimmed.startsWith("[") -> {
                if (a2uiHighlightKeys.any { "\"$it\"" in trimmed }) "a2ui" else "json"
            }
            trimmed.startsWith("<!doctype", ignoreCase = true) ||
                trimmed.startsWith("<html", ignoreCase = true) ||
                trimmed.startsWith("<?xml", ignoreCase = true) ||
                (trimmed.startsWith("<") && trimmed.contains(">")) -> "html"
            trimmed.startsWith("#!") && ("bash" in trimmed.lineSequence().first() || "sh" in trimmed.lineSequence().first()) -> "sh"
            trimmed.startsWith("diff --git") || trimmed.startsWith("--- ") && "\n+++ " in trimmed -> "diff"
            "fun " in trimmed || "val " in trimmed || "@Composable" in trimmed -> "kotlin"
            "def " in trimmed && ":" in trimmed -> "python"
            "local " in trimmed && " end" in trimmed -> "lua"
            else -> ""
        }
    }

    private fun familyFor(lang: String): LangFamily = when (lang) {
        "kt", "kts", "kotlin" -> LangFamily.KOTLIN
        "java", "groovy", "gradle" -> LangFamily.JAVA
        "py", "python", "pyw", "starlark", "bazel" -> LangFamily.PYTHON
        "js", "jsx", "mjs", "cjs", "javascript", "ts", "tsx", "typescript" -> LangFamily.JSTS
        "c", "h", "cpp", "cc", "cxx", "c++", "hpp", "cs", "csharp", "rs", "rust", "go", "golang", "swift", "dart", "php", "zig" -> LangFamily.CFAMILY
        "lua" -> LangFamily.LUA
        "sh", "bash", "zsh", "shell", "console", "ps1", "powershell", "dockerfile" -> LangFamily.SHELL
        "sql", "sqlite", "mysql", "pgsql", "postgresql" -> LangFamily.SQL
        "json", "jsonc", "json5", "jsonl", "a2ui" -> LangFamily.JSON_A2UI
        "html", "htm", "xml", "svg", "xhtml", "vue", "svelte", "plist" -> LangFamily.HTML_XML
        "css", "scss", "sass", "less" -> LangFamily.CSS
        "yaml", "yml", "toml", "ini", "conf", "properties", "env" -> LangFamily.YAML_TOML
        "diff", "patch" -> LangFamily.DIFF
        "md", "markdown" -> LangFamily.MARKDOWN
        else -> LangFamily.GENERIC
    }

    fun getSpans(code: String, language: String?): List<SyntaxSpan> {
        if (code.isEmpty()) return emptyList()
        val target = if (code.length > MAX_HIGHLIGHT_CHARS) {
            code.substring(0, MAX_HIGHLIGHT_CHARS)
        } else {
            code
        }
        val normLang = normalizeLanguage(language, target)
        val key = CacheKey(normLang, target)
        synchronized(spanCache) {
            spanCache.get(key)?.let { return it }
        }
        val computed = tokenize(target, familyFor(normLang))
        synchronized(spanCache) {
            spanCache.put(key, computed)
        }
        return computed
    }

    /**
     * Build a highlighted AnnotatedString for chat composer real-time syntax preview.
     * Guarantees 1:1 character length identity with [text] so OffsetMapping.Identity is always safe.
     */
    fun highlightComposerText(
        text: String,
        sendType: String,
        mentions: List<MentionToken>,
        isDark: Boolean,
        highlightEnabled: Boolean,
        mentionColor: Color
    ): AnnotatedString {
        if (text.isEmpty()) return AnnotatedString("")
        val palette = SyntaxPalette.forTheme(isDark)
        val shouldHighlightSyntax = highlightEnabled && text.length <= MAX_COMPOSER_HIGHLIGHT_CHARS && (
            sendType == "html" ||
                sendType == "a2ui" ||
                sendType == "markdown" ||
                text.contains("```")
            )

        return buildAnnotatedString {
            append(text)
            if (shouldHighlightSyntax) {
                val lang = when (sendType) {
                    "html" -> "html"
                    "a2ui" -> "a2ui"
                    else -> "markdown"
                }
                val spans = getSpans(text, lang)
                for (span in spans) {
                    val s = span.start.coerceIn(0, text.length)
                    val e = span.end.coerceIn(s, text.length)
                    if (e > s) {
                        addStyle(palette.styleFor(span.kind), s, e)
                    }
                }
                if (sendType == "a2ui" || sendType == "html") {
                    addStyle(SpanStyle(fontFamily = FontFamily.Monospace), 0, text.length)
                }
            }
            for (mention in mentions) {
                val s = mention.start.coerceIn(0, text.length)
                val e = mention.endExclusive.coerceIn(s, text.length)
                if (e > s) {
                    addStyle(
                        SpanStyle(
                            color = mentionColor,
                            fontWeight = FontWeight.SemiBold
                        ),
                        s,
                        e
                    )
                }
            }
        }
    }

    private fun tokenize(code: String, family: LangFamily): List<SyntaxSpan> = when (family) {
        LangFamily.HTML_XML -> scanHtmlXml(code)
        LangFamily.JSON_A2UI -> scanJsonA2ui(code)
        LangFamily.YAML_TOML -> scanYamlToml(code)
        LangFamily.DIFF -> scanDiff(code)
        LangFamily.CSS -> scanCss(code)
        LangFamily.MARKDOWN -> scanMarkdown(code)
        LangFamily.KOTLIN -> scanCode(code, kotlinKeywords, emptySet(), slashComments = true, hashComments = false, luaComments = false, sqlCaseInsensitive = false)
        LangFamily.JAVA -> scanCode(code, javaKeywords, cFamilyTypes, slashComments = true, hashComments = false, luaComments = false, sqlCaseInsensitive = false)
        LangFamily.PYTHON -> scanCode(code, pythonKeywords, emptySet(), slashComments = false, hashComments = true, luaComments = false, sqlCaseInsensitive = false, tripleQuotes = true)
        LangFamily.JSTS -> scanCode(code, jsTsKeywords, emptySet(), slashComments = true, hashComments = false, luaComments = false, sqlCaseInsensitive = false)
        LangFamily.CFAMILY -> scanCode(code, cFamilyKeywords, cFamilyTypes, slashComments = true, hashComments = true, luaComments = false, sqlCaseInsensitive = false)
        LangFamily.LUA -> scanCode(code, luaKeywords, emptySet(), slashComments = false, hashComments = false, luaComments = true, sqlCaseInsensitive = false)
        LangFamily.SHELL -> scanCode(code, shellKeywords, emptySet(), slashComments = false, hashComments = true, luaComments = false, sqlCaseInsensitive = false)
        LangFamily.SQL -> scanCode(code, sqlKeywords, emptySet(), slashComments = true, hashComments = false, luaComments = true, sqlCaseInsensitive = true)
        LangFamily.GENERIC -> scanCode(
            code,
            kotlinKeywords + pythonKeywords + jsTsKeywords,
            cFamilyTypes,
            slashComments = true,
            hashComments = true,
            luaComments = false,
            sqlCaseInsensitive = false
        )
    }

    private fun scanCode(
        code: String,
        keywords: Set<String>,
        builtinTypes: Set<String>,
        slashComments: Boolean,
        hashComments: Boolean,
        luaComments: Boolean,
        sqlCaseInsensitive: Boolean,
        tripleQuotes: Boolean = true
    ): List<SyntaxSpan> {
        val spans = ArrayList<SyntaxSpan>(code.length / 8 + 8)
        val len = code.length
        var i = 0

        while (i < len) {
            val c = code[i]

            if (c.isWhitespace()) {
                i++
                continue
            }

            // Line & block comments
            if (slashComments && c == '/' && i + 1 < len) {
                if (code[i + 1] == '/') {
                    val end = code.indexOf('\n', i + 2).let { if (it < 0) len else it }
                    spans.add(SyntaxSpan(i, end, SyntaxTokenKind.COMMENT))
                    i = end
                    continue
                }
                if (code[i + 1] == '*') {
                    val close = code.indexOf("*/", i + 2)
                    val end = if (close < 0) len else close + 2
                    spans.add(SyntaxSpan(i, end, SyntaxTokenKind.COMMENT))
                    i = end
                    continue
                }
            }

            if (luaComments && c == '-' && i + 1 < len && code[i + 1] == '-') {
                if (i + 3 < len && code[i + 2] == '[' && code[i + 3] == '[') {
                    val close = code.indexOf("]]", i + 4)
                    val end = if (close < 0) len else close + 2
                    spans.add(SyntaxSpan(i, end, SyntaxTokenKind.COMMENT))
                    i = end
                } else {
                    val end = code.indexOf('\n', i + 2).let { if (it < 0) len else it }
                    spans.add(SyntaxSpan(i, end, SyntaxTokenKind.COMMENT))
                    i = end
                }
                continue
            }

            if (hashComments && c == '#') {
                val isPreprocessor = !tripleQuotes && i + 1 < len && code[i + 1].isLetter()
                val end = code.indexOf('\n', i + 1).let { if (it < 0) len else it }
                spans.add(
                    SyntaxSpan(
                        i,
                        end,
                        if (isPreprocessor) SyntaxTokenKind.KEYWORD else SyntaxTokenKind.COMMENT
                    )
                )
                i = end
                continue
            }

            // Annotations / Decorators (@Composable, @Serializable)
            if (c == '@' && i + 1 < len && (code[i + 1].isLetter() || code[i + 1] == '_')) {
                val start = i
                i++
                while (i < len && (code[i].isLetterOrDigit() || code[i] == '_' || code[i] == '.')) {
                    i++
                }
                spans.add(SyntaxSpan(start, i, SyntaxTokenKind.TYPE))
                continue
            }

            // Shell / PHP variables ($VAR, ${VAR})
            if (c == '$' && i + 1 < len && (code[i + 1].isLetter() || code[i + 1] == '_' || code[i + 1] == '{')) {
                val start = i
                i++
                if (code[i] == '{') {
                    val close = code.indexOf('}', i + 1)
                    i = if (close < 0) len else close + 1
                } else {
                    while (i < len && (code[i].isLetterOrDigit() || code[i] == '_')) i++
                }
                spans.add(SyntaxSpan(start, i, SyntaxTokenKind.PROPERTY))
                continue
            }

            // Strings (triple quotes & single/double/backtick)
            if (c == '"' || c == '\'' || c == '`') {
                val start = i
                if (tripleQuotes && (c == '"' || c == '\'') && i + 2 < len && code[i + 1] == c && code[i + 2] == c) {
                    val delim = "$c$c$c"
                    val close = code.indexOf(delim, i + 3)
                    i = if (close < 0) len else close + 3
                } else {
                    i++
                    while (i < len) {
                        val ch = code[i]
                        if (ch == '\\') {
                            i += 2
                            continue
                        }
                        if (ch == '\n' && c != '`') {
                            break
                        }
                        i++
                        if (ch == c) break
                    }
                    i = i.coerceAtMost(len)
                }
                spans.add(SyntaxSpan(start, i, SyntaxTokenKind.STRING))
                continue
            }

            // Numbers (hex, binary, float, int)
            if (c.isDigit() || (c == '.' && i + 1 < len && code[i + 1].isDigit())) {
                val start = i
                if (c == '0' && i + 1 < len && (code[i + 1] == 'x' || code[i + 1] == 'X' || code[i + 1] == 'b' || code[i + 1] == 'B')) {
                    i += 2
                    while (i < len && (code[i].isLetterOrDigit() || code[i] == '_')) i++
                } else {
                    i++
                    while (i < len && (code[i].isDigit() || code[i] == '_' || code[i] == '.' || code[i] == 'e' || code[i] == 'E' || code[i] == 'f' || code[i] == 'F' || code[i] == 'L' || code[i] == 'u')) {
                        i++
                    }
                }
                spans.add(SyntaxSpan(start, i, SyntaxTokenKind.NUMBER))
                continue
            }

            // Identifiers, Keywords, Types, Function calls
            if (c.isLetter() || c == '_') {
                val start = i
                i++
                while (i < len && (code[i].isLetterOrDigit() || code[i] == '_')) {
                    i++
                }
                val word = code.substring(start, i)
                val lookup = if (sqlCaseInsensitive) word.lowercase(Locale.ROOT) else word

                var lookahead = i
                while (lookahead < len && (code[lookahead] == ' ' || code[lookahead] == '\t')) {
                    lookahead++
                }
                val nextChar = if (lookahead < len) code[lookahead] else '\u0000'

                val kind = when {
                    word in literalConstants -> SyntaxTokenKind.NUMBER
                    lookup in keywords -> SyntaxTokenKind.KEYWORD
                    word in builtinTypes -> SyntaxTokenKind.TYPE
                    word[0].isUpperCase() && word.any { it.isLowerCase() } -> SyntaxTokenKind.TYPE
                    nextChar == '(' -> SyntaxTokenKind.FUNCTION
                    start > 0 && code[start - 1] == '.' -> SyntaxTokenKind.PROPERTY
                    else -> null
                }
                if (kind != null) {
                    spans.add(SyntaxSpan(start, i, kind))
                }
                continue
            }

            // Punctuation & Operators
            if (c in "{}[]().,:;+-*/%=<>!&|^~?") {
                val start = i
                i++
                while (i < len && code[i] in "=+-*/<>!&|^:") i++
                spans.add(SyntaxSpan(start, i, SyntaxTokenKind.PUNCTUATION))
                continue
            }

            i++
        }
        return spans
    }

    private fun scanJsonA2ui(code: String): List<SyntaxSpan> {
        val spans = ArrayList<SyntaxSpan>(code.length / 8 + 8)
        val len = code.length
        var i = 0
        while (i < len) {
            val c = code[i]
            if (c.isWhitespace()) {
                i++
                continue
            }
            if (c == '/' && i + 1 < len && (code[i + 1] == '/' || code[i + 1] == '*')) {
                if (code[i + 1] == '/') {
                    val end = code.indexOf('\n', i + 2).let { if (it < 0) len else it }
                    spans.add(SyntaxSpan(i, end, SyntaxTokenKind.COMMENT))
                    i = end
                } else {
                    val close = code.indexOf("*/", i + 2)
                    val end = if (close < 0) len else close + 2
                    spans.add(SyntaxSpan(i, end, SyntaxTokenKind.COMMENT))
                    i = end
                }
                continue
            }
            if (c == '"') {
                val start = i
                i++
                while (i < len) {
                    val ch = code[i]
                    if (ch == '\\') {
                        i += 2
                        continue
                    }
                    i++
                    if (ch == '"') break
                }
                i = i.coerceAtMost(len)
                var lookahead = i
                while (lookahead < len && code[lookahead].isWhitespace()) lookahead++
                val isKey = lookahead < len && code[lookahead] == ':'
                val inner = if (i - start >= 2) code.substring(start + 1, i - 1) else ""
                val kind = when {
                    isKey && inner in a2uiHighlightKeys -> SyntaxTokenKind.KEYWORD
                    isKey -> SyntaxTokenKind.PROPERTY
                    else -> SyntaxTokenKind.STRING
                }
                spans.add(SyntaxSpan(start, i, kind))
                continue
            }
            if (c == '-' || c.isDigit()) {
                val start = i
                i++
                while (i < len && (code[i].isDigit() || code[i] in ".eE+-")) i++
                spans.add(SyntaxSpan(start, i, SyntaxTokenKind.NUMBER))
                continue
            }
            if (c.isLetter()) {
                val start = i
                i++
                while (i < len && code[i].isLetter()) i++
                val word = code.substring(start, i)
                if (word == "true" || word == "false" || word == "null") {
                    spans.add(SyntaxSpan(start, i, SyntaxTokenKind.NUMBER))
                }
                continue
            }
            if (c in "{}[]:,") {
                spans.add(SyntaxSpan(i, i + 1, SyntaxTokenKind.PUNCTUATION))
            }
            i++
        }
        return spans
    }

    private fun scanHtmlXml(code: String): List<SyntaxSpan> {
        val spans = ArrayList<SyntaxSpan>(code.length / 8 + 8)
        val len = code.length
        var i = 0
        while (i < len) {
            if (code.startsWith("<!--", i)) {
                val close = code.indexOf("-->", i + 4)
                val end = if (close < 0) len else close + 3
                spans.add(SyntaxSpan(i, end, SyntaxTokenKind.COMMENT))
                i = end
                continue
            }
            if (code.startsWith("<!", i) || code.startsWith("<?", i)) {
                val close = code.indexOf('>', i + 2)
                val end = if (close < 0) len else close + 1
                spans.add(SyntaxSpan(i, end, SyntaxTokenKind.KEYWORD))
                i = end
                continue
            }
            if (code[i] == '<' && i + 1 < len && (code[i + 1].isLetter() || code[i + 1] == '/')) {
                val tagOpen = i
                i++
                if (i < len && code[i] == '/') i++
                val nameStart = i
                while (i < len && (code[i].isLetterOrDigit() || code[i] in "-:_")) i++
                val tagName = code.substring(nameStart, i).lowercase(Locale.ROOT)
                spans.add(SyntaxSpan(tagOpen, i, SyntaxTokenKind.TAG))

                // Scan attributes until '>'
                while (i < len && code[i] != '>') {
                    val ch = code[i]
                    if (ch.isWhitespace()) {
                        i++
                        continue
                    }
                    if (ch == '/' && i + 1 < len && code[i + 1] == '>') {
                        spans.add(SyntaxSpan(i, i + 2, SyntaxTokenKind.TAG))
                        i += 2
                        break
                    }
                    if (ch == '"' || ch == '\'') {
                        val sStart = i
                        i++
                        while (i < len && code[i] != ch) {
                            if (code[i] == '\\') i += 2 else i++
                        }
                        if (i < len) i++
                        spans.add(SyntaxSpan(sStart, i.coerceAtMost(len), SyntaxTokenKind.STRING))
                        continue
                    }
                    if (ch == '=') {
                        spans.add(SyntaxSpan(i, i + 1, SyntaxTokenKind.PUNCTUATION))
                        i++
                        continue
                    }
                    if (ch.isLetter() || ch in "@:_-") {
                        val aStart = i
                        i++
                        while (i < len && (code[i].isLetterOrDigit() || code[i] in "-:_.@")) i++
                        spans.add(SyntaxSpan(aStart, i, SyntaxTokenKind.PROPERTY))
                        continue
                    }
                    i++
                }
                if (i < len && code[i] == '>') {
                    spans.add(SyntaxSpan(i, i + 1, SyntaxTokenKind.TAG))
                    i++
                    // Highlight embedded <script> or <style> content
                    if (tagName == "script" && code[tagOpen + 1] != '/') {
                        val closeScript = code.indexOf("</script", i, ignoreCase = true)
                        val bodyEnd = if (closeScript < 0) len else closeScript
                        if (bodyEnd > i) {
                            val sub = code.substring(i, bodyEnd)
                            scanCode(sub, jsTsKeywords, emptySet(), slashComments = true, hashComments = false, luaComments = false, sqlCaseInsensitive = false)
                                .forEach { spans.add(SyntaxSpan(it.start + i, it.end + i, it.kind)) }
                            i = bodyEnd
                        }
                    } else if (tagName == "style" && code[tagOpen + 1] != '/') {
                        val closeStyle = code.indexOf("</style", i, ignoreCase = true)
                        val bodyEnd = if (closeStyle < 0) len else closeStyle
                        if (bodyEnd > i) {
                            val sub = code.substring(i, bodyEnd)
                            scanCss(sub).forEach { spans.add(SyntaxSpan(it.start + i, it.end + i, it.kind)) }
                            i = bodyEnd
                        }
                    }
                }
                continue
            }
            if (code[i] == '&') {
                val semi = code.indexOf(';', i + 1)
                if (semi in (i + 2)..(i + 12) && code.substring(i + 1, semi).all { it.isLetterOrDigit() || it == '#' }) {
                    spans.add(SyntaxSpan(i, semi + 1, SyntaxTokenKind.NUMBER))
                    i = semi + 1
                    continue
                }
            }
            i++
        }
        return spans
    }

    private fun scanCss(code: String): List<SyntaxSpan> {
        val spans = ArrayList<SyntaxSpan>(code.length / 8 + 8)
        val len = code.length
        var i = 0
        var inBlock = false
        while (i < len) {
            val c = code[i]
            if (c.isWhitespace()) {
                i++
                continue
            }
            if (c == '/' && i + 1 < len && code[i + 1] == '*') {
                val close = code.indexOf("*/", i + 2)
                val end = if (close < 0) len else close + 2
                spans.add(SyntaxSpan(i, end, SyntaxTokenKind.COMMENT))
                i = end
                continue
            }
            if (c == '{') {
                inBlock = true
                spans.add(SyntaxSpan(i, i + 1, SyntaxTokenKind.PUNCTUATION))
                i++
                continue
            }
            if (c == '}') {
                inBlock = false
                spans.add(SyntaxSpan(i, i + 1, SyntaxTokenKind.PUNCTUATION))
                i++
                continue
            }
            if (c == '"' || c == '\'') {
                val start = i
                i++
                while (i < len && code[i] != c) {
                    if (code[i] == '\\') i += 2 else i++
                }
                if (i < len) i++
                spans.add(SyntaxSpan(start, i.coerceAtMost(len), SyntaxTokenKind.STRING))
                continue
            }
            if (c == '@' && !inBlock) {
                val start = i
                i++
                while (i < len && (code[i].isLetterOrDigit() || code[i] == '-')) i++
                spans.add(SyntaxSpan(start, i, SyntaxTokenKind.KEYWORD))
                continue
            }
            if (c == '#' && inBlock) {
                val start = i
                i++
                while (i < len && code[i].isLetterOrDigit()) i++
                spans.add(SyntaxSpan(start, i, SyntaxTokenKind.NUMBER))
                continue
            }
            if (!inBlock && (c.isLetter() || c in ".#:*[" )) {
                val start = i
                while (i < len && code[i] != '{' && code[i] != '\n') i++
                spans.add(SyntaxSpan(start, i, SyntaxTokenKind.TAG))
                continue
            }
            if (inBlock && (c.isLetter() || c == '-')) {
                val start = i
                while (i < len && (code[i].isLetterOrDigit() || code[i] == '-')) i++
                var lookahead = i
                while (lookahead < len && code[lookahead].isWhitespace()) lookahead++
                if (lookahead < len && code[lookahead] == ':') {
                    spans.add(SyntaxSpan(start, i, SyntaxTokenKind.PROPERTY))
                } else if (lookahead < len && code[lookahead] == '(') {
                    spans.add(SyntaxSpan(start, i, SyntaxTokenKind.FUNCTION))
                } else {
                    spans.add(SyntaxSpan(start, i, SyntaxTokenKind.TYPE))
                }
                continue
            }
            if (c.isDigit()) {
                val start = i
                while (i < len && (code[i].isLetterOrDigit() || code[i] in ".%")) i++
                spans.add(SyntaxSpan(start, i, SyntaxTokenKind.NUMBER))
                continue
            }
            i++
        }
        return spans
    }

    private fun scanYamlToml(code: String): List<SyntaxSpan> {
        val spans = ArrayList<SyntaxSpan>(code.length / 10 + 8)
        var lineStart = 0
        val len = code.length
        while (lineStart < len) {
            val lineEnd = code.indexOf('\n', lineStart).let { if (it < 0) len else it }
            var i = lineStart
            while (i < lineEnd && code[i].isWhitespace()) i++
            if (i < lineEnd) {
                if (code[i] == '#' || code[i] == ';') {
                    spans.add(SyntaxSpan(i, lineEnd, SyntaxTokenKind.COMMENT))
                } else if (code[i] == '[' && code.indexOf(']', i + 1) in (i + 1) until lineEnd) {
                    val close = code.indexOf(']', i + 1) + 1
                    spans.add(SyntaxSpan(i, close, SyntaxTokenKind.TAG))
                } else {
                    val sep = code.indexOfAny(charArrayOf(':', '='), i)
                    if (sep in (i + 1) until lineEnd) {
                        spans.add(SyntaxSpan(i, sep, SyntaxTokenKind.PROPERTY))
                        spans.add(SyntaxSpan(sep, sep + 1, SyntaxTokenKind.PUNCTUATION))
                        var v = sep + 1
                        while (v < lineEnd && code[v].isWhitespace()) v++
                        if (v < lineEnd) {
                            val vc = code[v]
                            val commentIdx = code.indexOf(" #", v).takeIf { it in v until lineEnd } ?: lineEnd
                            val valText = code.substring(v, commentIdx).trim()
                            val kind = when {
                                vc == '"' || vc == '\'' -> SyntaxTokenKind.STRING
                                valText in literalConstants -> SyntaxTokenKind.NUMBER
                                valText.firstOrNull()?.let { it.isDigit() || it == '-' } == true -> SyntaxTokenKind.NUMBER
                                else -> SyntaxTokenKind.STRING
                            }
                            spans.add(SyntaxSpan(v, commentIdx, kind))
                            if (commentIdx < lineEnd) {
                                spans.add(SyntaxSpan(commentIdx, lineEnd, SyntaxTokenKind.COMMENT))
                            }
                        }
                    }
                }
            }
            lineStart = lineEnd + 1
        }
        return spans
    }

    private fun scanDiff(code: String): List<SyntaxSpan> {
        val spans = ArrayList<SyntaxSpan>()
        var lineStart = 0
        val len = code.length
        while (lineStart < len) {
            val lineEnd = code.indexOf('\n', lineStart).let { if (it < 0) len else it }
            if (lineEnd > lineStart) {
                val kind = when {
                    code.startsWith("@@", lineStart) -> SyntaxTokenKind.KEYWORD
                    code.startsWith("+++", lineStart) || code.startsWith("---", lineStart) || code.startsWith("diff ", lineStart) -> SyntaxTokenKind.TYPE
                    code[lineStart] == '+' -> SyntaxTokenKind.ADDED
                    code[lineStart] == '-' -> SyntaxTokenKind.REMOVED
                    else -> null
                }
                if (kind != null) {
                    spans.add(SyntaxSpan(lineStart, lineEnd, kind))
                }
            }
            lineStart = lineEnd + 1
        }
        return spans
    }

    private fun scanMarkdown(code: String): List<SyntaxSpan> {
        val spans = ArrayList<SyntaxSpan>()
        val len = code.length
        var lineStart = 0
        while (lineStart < len) {
            val lineEnd = code.indexOf('\n', lineStart).let { if (it < 0) len else it }
            var trimmedStart = lineStart
            while (trimmedStart < lineEnd && (code[trimmedStart] == ' ' || code[trimmedStart] == '\t')) {
                trimmedStart++
            }

            // Fenced code blocks ```lang ... ```
            if (code.startsWith("```", trimmedStart)) {
                spans.add(SyntaxSpan(trimmedStart, lineEnd, SyntaxTokenKind.KEYWORD))
                val fenceInfo = code.substring(trimmedStart + 3, lineEnd).trim()
                val innerLang = fenceInfo.substringBefore(' ').trim()
                val bodyStart = (lineEnd + 1).coerceAtMost(len)
                var closeLineStart = bodyStart
                var closeFenceLineEnd = -1
                var innerEnd = len
                while (closeLineStart < len) {
                    val cEnd = code.indexOf('\n', closeLineStart).let { if (it < 0) len else it }
                    var ts = closeLineStart
                    while (ts < cEnd && (code[ts] == ' ' || code[ts] == '\t')) ts++
                    if (code.startsWith("```", ts)) {
                        innerEnd = closeLineStart
                        closeFenceLineEnd = cEnd
                        spans.add(SyntaxSpan(ts, cEnd, SyntaxTokenKind.KEYWORD))
                        break
                    }
                    closeLineStart = cEnd + 1
                }
                if (innerEnd > bodyStart) {
                    val innerCode = code.substring(bodyStart, innerEnd)
                    val innerFamily = familyFor(normalizeLanguage(innerLang, innerCode))
                    if (innerFamily != LangFamily.MARKDOWN) {
                        tokenize(innerCode, innerFamily).forEach {
                            spans.add(SyntaxSpan(it.start + bodyStart, it.end + bodyStart, it.kind))
                        }
                    } else {
                        spans.add(SyntaxSpan(bodyStart, innerEnd, SyntaxTokenKind.STRING))
                    }
                }
                lineStart = if (closeFenceLineEnd >= 0) closeFenceLineEnd + 1 else len
                continue
            }

            // Headings (# ...)
            if (trimmedStart < lineEnd && code[trimmedStart] == '#') {
                spans.add(SyntaxSpan(trimmedStart, lineEnd, SyntaxTokenKind.TAG))
                lineStart = lineEnd + 1
                continue
            }

            // Blockquote (> ...)
            if (trimmedStart < lineEnd && code[trimmedStart] == '>') {
                spans.add(SyntaxSpan(trimmedStart, lineEnd, SyntaxTokenKind.COMMENT))
                lineStart = lineEnd + 1
                continue
            }

            // Inline spans (`code`, **bold**)
            var i = lineStart
            while (i < lineEnd) {
                if (code[i] == '`') {
                    val close = code.indexOf('`', i + 1)
                    if (close in (i + 1) until lineEnd) {
                        spans.add(SyntaxSpan(i, close + 1, SyntaxTokenKind.STRING))
                        i = close + 1
                        continue
                    }
                }
                if (code.startsWith("**", i)) {
                    val close = code.indexOf("**", i + 2)
                    if (close in (i + 2) until lineEnd) {
                        spans.add(SyntaxSpan(i, close + 2, SyntaxTokenKind.KEYWORD))
                        i = close + 2
                        continue
                    }
                }
                i++
            }

            lineStart = lineEnd + 1
        }
        return spans
    }
}

internal object CodeBlockDownloadHelper {
    private val safeFileNameChars = Regex("""[^A-Za-z0-9._\-\u4e00-\u9fa5]""")

    private val extensionByLanguage: Map<String, Pair<String, String>> = mapOf(
        "kt" to ("kt" to "text/x-kotlin"),
        "kotlin" to ("kt" to "text/x-kotlin"),
        "kts" to ("kts" to "text/x-kotlin"),
        "java" to ("java" to "text/x-java-source"),
        "py" to ("py" to "text/x-python"),
        "python" to ("py" to "text/x-python"),
        "js" to ("js" to "text/javascript"),
        "javascript" to ("js" to "text/javascript"),
        "mjs" to ("mjs" to "text/javascript"),
        "jsx" to ("jsx" to "text/jsx"),
        "ts" to ("ts" to "text/typescript"),
        "typescript" to ("ts" to "text/typescript"),
        "tsx" to ("tsx" to "text/tsx"),
        "html" to ("html" to "text/html"),
        "htm" to ("html" to "text/html"),
        "xml" to ("xml" to "application/xml"),
        "svg" to ("svg" to "image/svg+xml"),
        "vue" to ("vue" to "text/plain"),
        "css" to ("css" to "text/css"),
        "scss" to ("scss" to "text/x-scss"),
        "less" to ("less" to "text/plain"),
        "json" to ("json" to "application/json"),
        "jsonc" to ("json" to "application/json"),
        "jsonl" to ("jsonl" to "application/json"),
        "a2ui" to ("a2ui.json" to "application/json"),
        "yaml" to ("yaml" to "text/yaml"),
        "yml" to ("yml" to "text/yaml"),
        "toml" to ("toml" to "text/plain"),
        "ini" to ("ini" to "text/plain"),
        "properties" to ("properties" to "text/plain"),
        "lua" to ("lua" to "text/x-lua"),
        "sh" to ("sh" to "application/x-sh"),
        "bash" to ("sh" to "application/x-sh"),
        "zsh" to ("zsh" to "text/plain"),
        "shell" to ("sh" to "application/x-sh"),
        "ps1" to ("ps1" to "text/plain"),
        "powershell" to ("ps1" to "text/plain"),
        "bat" to ("bat" to "text/plain"),
        "cmd" to ("cmd" to "text/plain"),
        "sql" to ("sql" to "application/sql"),
        "c" to ("c" to "text/x-csrc"),
        "h" to ("h" to "text/x-chdr"),
        "cpp" to ("cpp" to "text/x-c++src"),
        "cc" to ("cc" to "text/x-c++src"),
        "cxx" to ("cxx" to "text/x-c++src"),
        "c++" to ("cpp" to "text/x-c++src"),
        "hpp" to ("hpp" to "text/x-c++hdr"),
        "cs" to ("cs" to "text/plain"),
        "csharp" to ("cs" to "text/plain"),
        "rs" to ("rs" to "text/rust"),
        "rust" to ("rs" to "text/rust"),
        "go" to ("go" to "text/x-go"),
        "golang" to ("go" to "text/x-go"),
        "swift" to ("swift" to "text/x-swift"),
        "dart" to ("dart" to "text/plain"),
        "rb" to ("rb" to "text/x-ruby"),
        "ruby" to ("rb" to "text/x-ruby"),
        "php" to ("php" to "text/x-php"),
        "md" to ("md" to "text/markdown"),
        "markdown" to ("md" to "text/markdown"),
        "diff" to ("patch" to "text/x-diff"),
        "patch" to ("patch" to "text/x-diff"),
        "gradle" to ("gradle" to "text/plain"),
        "dockerfile" to ("Dockerfile" to "text/plain")
    )

    fun resolveDownloadInfo(
        language: String?,
        title: String?,
        code: String
    ): CodeDownloadInfo {
        val normLang = CodeSyntaxHighlighter.normalizeLanguage(language, code)
        val (ext, mimeType) = extensionByLanguage[normLang] ?: ("txt" to "text/plain")

        val sanitizedTitle = title
            ?.trim()
            ?.substringAfterLast('/')
            ?.substringAfterLast('\\')
            ?.replace(safeFileNameChars, "_")
            ?.trim('_')
            .orEmpty()

        val fileName = when {
            sanitizedTitle.isNotEmpty() && sanitizedTitle.contains('.') && !sanitizedTitle.endsWith('.') ->
                sanitizedTitle
            sanitizedTitle.isNotEmpty() ->
                if (ext == "Dockerfile") sanitizedTitle else "$sanitizedTitle.$ext"
            ext == "Dockerfile" ->
                "Dockerfile_${timestampTag()}"
            else -> {
                val prefix = normLang.takeIf { it.isNotEmpty() }?.replace(safeFileNameChars, "_") ?: "snippet"
                "code_${prefix}_${timestampTag()}.$ext"
            }
        }
        return CodeDownloadInfo(
            fileName = fileName,
            extension = ext,
            mimeType = mimeType
        )
    }

    suspend fun saveCodeBlock(
        context: Context,
        code: String,
        language: String?,
        title: String?
    ): Result<String> = withContext(Dispatchers.IO) {
        val info = resolveDownloadInfo(language, title, code)
        val tempFile = File(context.cacheDir, "code_export_${System.nanoTime()}.tmp")
        try {
            tempFile.writeText(code, Charsets.UTF_8)
            saveMediaFileToDownloads(
                context = context,
                sourceFile = tempFile,
                displayName = info.fileName,
                mimeType = info.mimeType
            )
            Result.success(info.fileName)
        } catch (legacyError: LegacyStoragePermissionRequiredException) {
            context.findActivity()?.let { activity ->
                requestLegacyStoragePermission(activity) { }
            }
            Result.failure(legacyError)
        } catch (error: Throwable) {
            Result.failure(error)
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    private fun timestampTag(): String =
        SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}
