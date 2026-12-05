package com.juhao.murexide.data

object MxMessageCodec {
    private const val OFFSET = 1
    private val envelope = Regex("""!\[(?:\\[^\r\n]|[^\]\\\r\n])*\]\(forMX_([0-9a-fA-F]+)\)""")

    fun encode(text: String, placeholder: String): String {
        val label = buildString {
            placeholder.forEach { char ->
                when (char) {
                    '\r', '\n' -> append(' ')
                    '\\', '[', ']' -> {
                        append('\\')
                        append(char)
                    }
                    else -> append(char)
                }
            }
        }
        val payload = buildString(text.length * 4) {
            text.forEach { char ->
                append(((char.code + OFFSET) and 0xFFFF).toString(16).padStart(4, '0'))
            }
        }
        return "![$label](forMX_$payload)"
    }

    fun decode(text: String): String? {
        val payload = envelope.matchEntire(text)?.groupValues?.get(1) ?: return null
        if (payload.length % 4 != 0) return null
        return buildString(payload.length / 4) {
            var index = 0
            while (index < payload.length) {
                val value = payload.substring(index, index + 4).toInt(16)
                append(((value - OFFSET) and 0xFFFF).toChar())
                index += 4
            }
        }
    }
}
