package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.command

/**
 * 開發指令 `[key=value,...]` 選項中一個選項可接受的值。
 *
 * @param T 解析後的值。
 */
internal sealed interface DebugOptionValues<T : Any> {
    /** 補全時列出的值。 */
    val suggestions: List<String>

    /** 補全選項名稱時顯示的可用值說明，例如 `0..600` 或 `write | encode | off`。 */
    val hint: String

    /**
     * 解析輸入的值。
     *
     * @param text 輸入的值。
     * @return 解析後的值；不接受時為 null。
     */
    fun parse(text: String): T?

    /**
     * 從固定的名稱中選一個。
     *
     * @param T 解析後的值。
     * @property choices 名稱與對應的值，依補全順序排列。
     */
    class Choices<T : Any>(private val choices: Map<String, T>) : DebugOptionValues<T> {
        override val suggestions: List<String> = choices.keys.toList()
        override val hint: String = choices.keys.joinToString(" | ")

        override fun parse(text: String): T? = choices[text]
    }

    /**
     * 範圍內的整數。
     *
     * @property range 接受的範圍。
     * @property suggestions 補全時列出的值；空的時候不列。
     */
    class WholeNumber(val range: IntRange, override val suggestions: List<String> = emptyList()) : DebugOptionValues<Int> {
        override val hint: String = "${range.first}..${range.last}"

        override fun parse(text: String): Int? = text.toIntOrNull()?.takeIf { it in range }
    }

    /** 任意的 [Long] 整數。 */
    data object AnyLong : DebugOptionValues<Long> {
        override val suggestions: List<String> = emptyList()
        override val hint: String = "${Long.MIN_VALUE}..${Long.MAX_VALUE}"

        override fun parse(text: String): Long? = text.toLongOrNull()
    }
}

/**
 * 開發指令選項中的一個選項。
 *
 * @param T 解析後的值。
 * @property key 選項名稱。
 * @property values 可接受的值。
 */
internal class DebugOption<T : Any>(val key: String, val values: DebugOptionValues<T>)

/**
 * 解析成功的選項。
 *
 * @property valuesByKey 寫出的選項與值。
 * @property valueStarts 每個寫出的選項的值在選項文字中的起點，用於指出組合錯誤的位置。
 */
internal class ParsedDebugOptions(private val valuesByKey: Map<String, Any>, val valueStarts: Map<String, Int>) {
    /**
     * 取得選項的值。
     *
     * @param T 選項的值。
     * @param option 選項。
     * @return 寫出時的值；沒有寫時為 null。
     */
    @Suppress("UNCHECKED_CAST")
    operator fun <T : Any> get(option: DebugOption<T>): T? = valuesByKey[option.key] as T?
}

/**
 * 選項文字的錯誤。
 *
 * @property cursor 錯誤在選項文字中的位置。
 */
internal sealed interface DebugOptionError {
    val cursor: Int

    /** 選項要以 `[` 開頭。 */
    data class ExpectedOpen(override val cursor: Int) : DebugOptionError

    /** 這裡要寫選項名稱。 */
    data class ExpectedOption(override val cursor: Int) : DebugOptionError

    /**
     * 沒有這個選項。
     *
     * @property key 寫出的名稱。
     */
    data class UnknownOption(val key: String, override val cursor: Int) : DebugOptionError

    /**
     * 選項重複。
     *
     * @property key 選項名稱。
     */
    data class DuplicateOption(val key: String, override val cursor: Int) : DebugOptionError

    /**
     * 選項名稱之後要寫 `=`。
     *
     * @property key 選項名稱。
     */
    data class ExpectedEquals(val key: String, override val cursor: Int) : DebugOptionError

    /**
     * `=` 之後沒有值。
     *
     * @property key 選項名稱。
     */
    data class MissingValue(val key: String, override val cursor: Int) : DebugOptionError

    /**
     * 值不被接受。
     *
     * @property key 選項名稱。
     * @property value 寫出的值。
     * @property hint 可用值的說明。
     */
    data class InvalidValue(val key: String, val value: String, val hint: String, override val cursor: Int) : DebugOptionError

    /** 一個選項之後要寫 `,` 或 `]`。 */
    data class ExpectedSeparator(override val cursor: Int) : DebugOptionError

    /** `]` 之後還有文字。 */
    data class TrailingText(override val cursor: Int) : DebugOptionError
}

/** 選項文字的解析結果。 */
internal sealed interface DebugOptionParse {
    /**
     * 解析成功。
     *
     * @property options 寫出的選項。
     */
    data class Parsed(val options: ParsedDebugOptions) : DebugOptionParse

    /**
     * 解析失敗。
     *
     * @property error 第一個錯誤。
     */
    data class Failed(val error: DebugOptionError) : DebugOptionParse
}

/**
 * 補全的一個候選。
 *
 * @property text 候選文字。
 * @property tooltip 補全清單中的說明；沒有時為 null。
 */
internal data class DebugOptionCandidate(val text: String, val tooltip: String? = null)

/**
 * 補全結果。
 *
 * @property start 候選取代的文字在選項文字中的起點。
 * @property candidates 候選，尚未依已輸入的前綴篩選。
 */
internal data class DebugOptionSuggestions(val start: Int, val candidates: List<DebugOptionCandidate>)

/**
 * 開發指令共用的 `[key=value,...]` 選項語法，例如 `[history=off,warmup=30]`。
 *
 * - 整段以 `[` 開頭、`]` 結尾，選項以 `,` 分隔，名稱與值以 `=` 連接；順序不限，每個選項最多一次，`[]` 表示不指定任何選項。
 * - 符號前後可以有空白。
 * - 錯誤回報第一個問題與它在文字中的位置。
 *
 * @property options 可用的選項，依補全順序排列。
 */
internal class DebugOptionSyntax(val options: List<DebugOption<*>>) {
    init {
        require(options.map { it.key }.toSet().size == options.size) { "Option keys must be unique" }
        require(options.all { it.key.isNotEmpty() && it.key.all(::isKeyCharacter) }) { "Option keys use a-z, 0-9 and _" }
    }

    /**
     * 解析選項文字。
     *
     * @param text 選項文字。
     * @return 解析結果。
     */
    fun parse(text: String): DebugOptionParse {
        val values = mutableMapOf<String, Any>()
        val starts = mutableMapOf<String, Int>()
        var index = skipSpaces(text, 0)
        if (index >= text.length || text[index] != '[') return DebugOptionParse.Failed(DebugOptionError.ExpectedOpen(index))
        index = skipSpaces(text, index + 1)
        if (index < text.length && text[index] == ']') return closed(text, index, values, starts)
        while (true) {
            val keyStart = index
            while (index < text.length && isKeyCharacter(text[index])) index++
            val key = text.substring(keyStart, index)
            if (key.isEmpty()) return DebugOptionParse.Failed(DebugOptionError.ExpectedOption(keyStart))
            val option = options.firstOrNull { it.key == key } ?: return DebugOptionParse.Failed(DebugOptionError.UnknownOption(key, keyStart))
            if (key in values) return DebugOptionParse.Failed(DebugOptionError.DuplicateOption(key, keyStart))
            index = skipSpaces(text, index)
            if (index >= text.length || text[index] != '=') return DebugOptionParse.Failed(DebugOptionError.ExpectedEquals(key, index))
            index = skipSpaces(text, index + 1)
            val valueStart = index
            while (index < text.length && !isValueTerminator(text[index])) index++
            val raw = text.substring(valueStart, index)
            if (raw.isEmpty()) return DebugOptionParse.Failed(DebugOptionError.MissingValue(key, valueStart))
            val value = option.values.parse(raw)
                ?: return DebugOptionParse.Failed(DebugOptionError.InvalidValue(key, raw, option.values.hint, valueStart))
            values[key] = value
            starts[key] = valueStart
            index = skipSpaces(text, index)
            when {
                index < text.length && text[index] == ',' -> index = skipSpaces(text, index + 1)
                index < text.length && text[index] == ']' -> return closed(text, index, values, starts)
                else -> return DebugOptionParse.Failed(DebugOptionError.ExpectedSeparator(index))
            }
        }
    }

    /**
     * 依目前輸入到一半的選項文字列出補全候選。
     *
     * - 還沒有 `[` 時補 `[`。
     * - 在 `[` 或 `,` 之後補尚未使用的選項名稱加上 `=`，說明為可用值。
     * - 在 `=` 之後補這個選項的值；已輸入完整且可接受的值時，另補上接著的 `,` 與 `]`；值之後已有空白時只補 `,` 與 `]`。
     * - 目前這一項之前的文字已經不合語法，或在 `]` 之後時不補。
     *
     * @param text 目前已輸入的選項文字。
     * @return 補全結果。
     */
    fun suggest(text: String): DebugOptionSuggestions {
        val last = text.indexOfLast { it in STRUCTURE }
        if (last < 0) return DebugOptionSuggestions(start = skipSpaces(text, 0), candidates = listOf(DebugOptionCandidate("[")))
        val none = DebugOptionSuggestions(start = text.length, candidates = emptyList())
        return when (text[last]) {
            '[', ',' -> {
                val used = keysBefore(text, last) ?: return none
                DebugOptionSuggestions(
                    start = skipSpaces(text, last + 1),
                    candidates = options.filterNot { it.key in used }.map { DebugOptionCandidate(text = "${it.key}=", tooltip = it.values.hint) },
                )
            }
            '=' -> {
                val entryStart = text.lastIndexOfAny(charArrayOf('[', ','), last - 1)
                if (entryStart < 0) return none
                val used = keysBefore(text, entryStart) ?: return none
                val option = options.firstOrNull { it.key == text.substring(entryStart + 1, last).trim() }
                if (option == null || option.key in used) return none
                valueSuggestions(text, valueStart = skipSpaces(text, last + 1), option = option, followersAllowed = options.size - used.size > 1)
            }
            else -> none
        }
    }

    /**
     * 列出 `=` 之後的補全候選。
     *
     * @param text 目前已輸入的選項文字。
     * @param valueStart 值的起點。
     * @param option 目前這一項的選項。
     * @param followersAllowed 還有其他未使用的選項，可以補 `,`。
     * @return 補全結果。
     */
    private fun valueSuggestions(text: String, valueStart: Int, option: DebugOption<*>, followersAllowed: Boolean): DebugOptionSuggestions {
        val typed = text.substring(valueStart)
        val value = typed.trimEnd(Char::isWhitespace)
        val complete = value.isNotEmpty() && value.none(Char::isWhitespace) && option.values.parse(value) != null
        if (typed.length > value.length) {
            // 值之後已有空白，只能接 `,` 或 `]`。
            val candidates = if (complete) listOfNotNull(DebugOptionCandidate(",").takeIf { followersAllowed }, DebugOptionCandidate("]")) else emptyList()
            return DebugOptionSuggestions(start = text.length, candidates = candidates)
        }
        val followers = if (complete) listOfNotNull(DebugOptionCandidate("$value,").takeIf { followersAllowed }, DebugOptionCandidate("$value]")) else emptyList()
        return DebugOptionSuggestions(start = valueStart, candidates = option.values.suggestions.map(::DebugOptionCandidate) + followers)
    }

    /**
     * 位於 [entryStart] 的 `[` 或 `,` 之前已寫出的選項名稱。
     *
     * @param text 目前已輸入的選項文字。
     * @param entryStart 目前這一項之前的 `[` 或 `,` 的位置。
     * @return 已寫出的選項名稱；之前的文字不合語法時為 null。
     */
    private fun keysBefore(text: String, entryStart: Int): Set<String>? {
        val before = text.substring(0, entryStart)
        if (text[entryStart] == '[') return if (before.isBlank()) emptySet() else null
        return when (val parsed = parse("$before]")) {
            // `,` 之前至少要有一項，否則 `[,` 會被當成空的 `[]`。
            is DebugOptionParse.Parsed -> parsed.options.valueStarts.keys.takeIf { it.isNotEmpty() }
            is DebugOptionParse.Failed -> null
        }
    }

    /**
     * 結束 `]` 之後只能有空白。
     *
     * @param text 選項文字。
     * @param close `]` 的位置。
     * @param values 已解析的值。
     * @param starts 值的起點。
     * @return 解析結果。
     */
    private fun closed(text: String, close: Int, values: Map<String, Any>, starts: Map<String, Int>): DebugOptionParse {
        val after = skipSpaces(text, close + 1)
        if (after < text.length) return DebugOptionParse.Failed(DebugOptionError.TrailingText(after))
        return DebugOptionParse.Parsed(ParsedDebugOptions(values, starts))
    }

    private companion object {
        /** 分隔結構的符號。 */
        val STRUCTURE = charArrayOf('[', ',', '=', ']')

        /**
         * 結束一個值的字元。
         *
         * @param char 字元。
         * @return `,`、`]` 或空白時為 true。
         */
        fun isValueTerminator(char: Char): Boolean = char == ',' || char == ']' || char.isWhitespace()

        /**
         * 選項名稱可用的字元。
         *
         * @param char 字元。
         * @return 可用時為 true。
         */
        fun isKeyCharacter(char: Char): Boolean = char in 'a'..'z' || char in '0'..'9' || char == '_'

        /**
         * 略過空白。
         *
         * @param text 文字。
         * @param from 起點。
         * @return 第一個不是空白的位置，或文字長度。
         */
        fun skipSpaces(text: String, from: Int): Int {
            var index = from
            while (index < text.length && text[index].isWhitespace()) index++
            return index
        }
    }
}
