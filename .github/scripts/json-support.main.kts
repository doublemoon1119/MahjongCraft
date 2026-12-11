// JSON reading and writing for the CI scripts, imported with @file:Import("json-support.main.kts").
//
// The scripts use only the Kotlin standard library and the JDK, so they need no download when they run.
// Values map to Kotlin as follows:
// - object: Map<String, Any?>, keeping the key order;
// - array: List<Any?>;
// - string: String;
// - number: Long when it has no fraction or exponent and fits, otherwise Double; a number beyond Double is rejected;
// - true / false: Boolean;
// - null: null.

/** Thrown when text is not valid JSON. */
class JsonSyntaxException(message: String) : IllegalArgumentException(message)

/** Parses one JSON value that fills the whole text, apart from surrounding whitespace. */
fun parseJson(text: String): Any? {
    val parser = JsonParser(text)
    val value = parser.value()
    parser.end()
    return value
}

/** Writes a value as compact JSON; a value of another type than those listed above is rejected. */
fun toJson(value: Any?): String = StringBuilder().also { appendJson(it, value) }.toString()

private fun appendJson(out: StringBuilder, value: Any?) {
    when (value) {
        null -> out.append("null")
        is Boolean, is Int, is Long -> out.append(value)
        is Double -> {
            require(value.isFinite()) { "JSON has no $value" }
            out.append(value)
        }
        is String -> appendString(out, value)
        is Map<*, *> -> {
            out.append('{')
            value.entries.forEachIndexed { index, (key, item) ->
                if (index > 0) out.append(',')
                appendString(out, requireNotNull(key as? String) { "JSON object keys are strings, not $key" })
                out.append(':')
                appendJson(out, item)
            }
            out.append('}')
        }
        is Iterable<*> -> {
            out.append('[')
            value.forEachIndexed { index, item ->
                if (index > 0) out.append(',')
                appendJson(out, item)
            }
            out.append(']')
        }
        else -> throw IllegalArgumentException("${value::class} has no JSON form")
    }
}

private fun appendString(out: StringBuilder, value: String) {
    out.append('"')
    for (char in value) {
        when {
            char == '"' -> out.append("\\\"")
            char == '\\' -> out.append("\\\\")
            char == '\n' -> out.append("\\n")
            char == '\r' -> out.append("\\r")
            char == '\t' -> out.append("\\t")
            char < ' ' -> out.append("\\u%04x".format(char.code))
            else -> out.append(char)
        }
    }
    out.append('"')
}

private class JsonParser(private val text: String) {
    private var index = 0

    fun value(): Any? {
        skipWhitespace()
        return when (peek()) {
            '{' -> objectValue()
            '[' -> arrayValue()
            '"' -> stringValue()
            't' -> literal("true", true)
            'f' -> literal("false", false)
            'n' -> literal("null", null)
            else -> numberValue()
        }
    }

    fun end() {
        skipWhitespace()
        if (index != text.length) fail("unexpected text after the value")
    }

    private fun objectValue(): Map<String, Any?> {
        val result = linkedMapOf<String, Any?>()
        index++
        skipWhitespace()
        if (peek() == '}') return result.also { index++ }
        while (true) {
            skipWhitespace()
            if (peek() != '"') fail("expected a key")
            val key = stringValue()
            skipWhitespace()
            expect(':')
            result[key] = value()
            skipWhitespace()
            when (next()) {
                ',' -> continue
                '}' -> return result
                else -> fail("expected , or }")
            }
        }
    }

    private fun arrayValue(): List<Any?> {
        val result = mutableListOf<Any?>()
        index++
        skipWhitespace()
        if (peek() == ']') return result.also { index++ }
        while (true) {
            result += value()
            skipWhitespace()
            when (next()) {
                ',' -> continue
                ']' -> return result
                else -> fail("expected , or ]")
            }
        }
    }

    private fun stringValue(): String {
        expect('"')
        val out = StringBuilder()
        while (true) {
            val char = next()
            when {
                char == '"' -> return out.toString()
                char == '\\' -> when (val escape = next()) {
                    '"', '\\', '/' -> out.append(escape)
                    'b' -> out.append('\b')
                    'f' -> out.append('\u000C')
                    'n' -> out.append('\n')
                    'r' -> out.append('\r')
                    't' -> out.append('\t')
                    'u' -> {
                        if (index + 4 > text.length) fail("short unicode escape")
                        val digits = text.substring(index, index + 4)
                        if (!digits.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) fail("bad unicode escape")
                        val code = digits.toInt(16)
                        out.append(code.toChar())
                        index += 4
                    }
                    else -> fail("bad escape \\$escape")
                }
                char < ' ' -> fail("control character in a string")
                else -> out.append(char)
            }
        }
    }

    private fun numberValue(): Number {
        val match = NUMBER.matchAt(text, index) ?: fail("unexpected character")
        index = match.range.last + 1
        val raw = match.value
        if (raw.none { it == '.' || it == 'e' || it == 'E' }) raw.toLongOrNull()?.let { return it }
        // A number beyond the range of Double would become infinity, which has no JSON form.
        return raw.toDouble().takeIf { it.isFinite() } ?: fail("number out of range")
    }

    private fun literal(word: String, value: Any?): Any? {
        if (!text.startsWith(word, index)) fail("unexpected character")
        index += word.length
        return value
    }

    private fun skipWhitespace() {
        while (index < text.length && text[index] in " \t\r\n") index++
    }

    private fun peek(): Char = if (index < text.length) text[index] else fail("unexpected end")

    private fun next(): Char = peek().also { index++ }

    private fun expect(char: Char) {
        if (next() != char) fail("expected $char")
    }

    private fun fail(message: String): Nothing = throw JsonSyntaxException("$message at offset $index")

    private companion object {
        val NUMBER = Regex("-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][+-]?[0-9]+)?")
    }
}
