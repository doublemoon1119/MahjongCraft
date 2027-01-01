package com.doublemoon1119.mahjongcraft.platform.minecraft.config

/**
 * 只替換伺服器設定檔中指定欄位的值，註解、空行、順序與換行方式都保持原樣。
 *
 * - 檔案沒有寫出的欄位加在它的表格最後；沒有這個表格時加在檔案最後。
 * - 改完後重新解碼，確認只有指定的欄位改變。檔案的寫法無法安全修改時（例如行內表格）拒絕修改。
 *
 * @property codec 解碼設定檔以確認修改結果。
 */
class ServerConfigTomlEditor(private val codec: MinecraftServerConfigTomlCodec) {
    /**
     * 替換設定檔中的值。
     *
     * @param content 設定檔文字。
     * @param changes 要改的設定與標準的值。
     * @return 修改後的設定檔文字。
     * @throws InvalidMinecraftServerConfigException 原本的內容無法解碼，或無法只改變指定的欄位。
     */
    fun replace(content: String, changes: Map<ServerConfigSetting, String>): String {
        val expected = ServerConfigSetting.valuesOf(codec.decode(content)) + changes
        val updated = changes.entries.fold(content) { text, (setting, value) -> replace(text, setting, setting.input.toToml(value)) }
        val actual = ServerConfigSetting.valuesOf(codec.decode(updated))
        val unexpected = expected.keys.filter { expected[it] != actual[it] }
        if (unexpected.isNotEmpty()) {
            throw InvalidMinecraftServerConfigException("The file layout does not allow changing ${unexpected.joinToString { it.id }} automatically")
        }
        return updated
    }

    /**
     * 替換或加入一個欄位。
     *
     * @param content 設定檔文字。
     * @param setting 要改的設定。
     * @param value 寫在等號右側的文字。
     * @return 修改後的文字。
     */
    private fun replace(content: String, setting: ServerConfigSetting, value: String): String {
        val layout = TomlLayout.scan(content)
        val section = setting.section.split(".")
        layout.values[section + setting.key]?.let { range -> return content.replaceRange(range, value) }
        val newline = if ("\r\n" in content) "\r\n" else "\n"
        val line = "${setting.key} = $value"
        val sectionEnd = layout.sectionEnds[section]
        return if (sectionEnd != null) {
            content.replaceRange(sectionEnd, sectionEnd, newline + line)
        } else {
            content.trimEnd() + newline + newline + "[${setting.section}]" + newline + line + newline
        }
    }
}

/**
 * 設定檔中各欄位的值與各表格結尾的位置。
 *
 * @property values 欄位的完整名稱與值的範圍，不含值後面的空白與註解。
 * @property sectionEnds 表格名稱與它最後一個欄位（沒有欄位時為標題）那一行的結尾。
 */
private class TomlLayout(
    val values: Map<List<String>, IntRange>,
    val sectionEnds: Map<List<String>, Int>,
) {
    /** 讀取檔案的寫法。 */
    companion object {
        /**
         * 找出每個欄位與表格的位置。
         *
         * @param content 可以解碼的設定檔文字。
         * @return 欄位與表格的位置。
         */
        fun scan(content: String): TomlLayout {
            val values = mutableMapOf<List<String>, IntRange>()
            val sectionEnds = mutableMapOf<List<String>, Int>()
            var section = emptyList<String>()
            var position = 0
            while (position < content.length) {
                val character = content[position]
                when {
                    character.isWhitespace() || character == BYTE_ORDER_MARK -> position++
                    character == '#' -> position = lineEnd(content, position)
                    character == '[' -> {
                        val end = lineEnd(content, position)
                        section = names(content.substring(position, end).substringBefore('#').trim().trim('[', ']'))
                        sectionEnds[section] = end
                        position = end
                    }
                    else -> {
                        val equals = content.indexOf('=', position)
                        if (equals < 0) return TomlLayout(values, sectionEnds)
                        val start = (equals + 1 until content.length).firstOrNull { !content[it].isWhitespace() } ?: content.length
                        val end = valueEnd(content, start)
                        values[section + names(content.substring(position, equals))] = start until end
                        position = lineEnd(content, end)
                        sectionEnds[section] = position
                    }
                }
            }
            return TomlLayout(values, sectionEnds)
        }

        /**
         * 拆開以點分隔的名稱。
         *
         * @param text 表格或欄位名稱。
         * @return 去掉空白與引號的各段名稱。
         */
        private fun names(text: String): List<String> = text.split('.').map { it.trim().trim('"', '\'') }

        /**
         * 找出一行的結尾。
         *
         * @param content 設定檔文字。
         * @param start 這一行中的位置。
         * @return 換行符號的位置。最後一行時為文字長度。
         */
        private fun lineEnd(content: String, start: Int): Int {
            val newline = content.indexOf('\n', start)
            return when {
                newline < 0 -> content.length
                newline > start && content[newline - 1] == '\r' -> newline - 1
                else -> newline
            }
        }

        /**
         * 找出值的結尾。陣列可以跨行，也可以夾著註解。
         *
         * @param content 設定檔文字。
         * @param start 值的開頭。
         * @return 值最後一個字元之後的位置。
         */
        private fun valueEnd(content: String, start: Int): Int {
            var depth = 0
            var position = start
            var end = start
            while (position < content.length) {
                when (val character = content[position]) {
                    '"', '\'' -> {
                        position = stringEnd(content, position, character)
                        end = position
                    }
                    '#' -> if (depth == 0) return end else position = lineEnd(content, position)
                    '\n' -> if (depth == 0) return end else position++
                    else -> {
                        if (character == '[') depth++
                        if (character == ']') depth--
                        position++
                        if (!character.isWhitespace()) end = position
                    }
                }
            }
            return end
        }

        /**
         * 找出字串的結尾。
         *
         * @param content 設定檔文字。
         * @param start 開頭引號的位置。
         * @param quote 引號。單引號的字串沒有跳脫字元。
         * @return 結尾引號之後的位置。
         */
        private fun stringEnd(content: String, start: Int, quote: Char): Int {
            val triple = quote.toString().repeat(3)
            val delimiter = if (content.startsWith(triple, start)) triple else quote.toString()
            var position = start + delimiter.length
            while (position < content.length && !content.startsWith(delimiter, position)) {
                position += if (quote == '"' && content[position] == '\\') 2 else 1
            }
            return (position + delimiter.length).coerceAtMost(content.length)
        }

        /** 部分文字編輯器加在檔案開頭的標記。 */
        private const val BYTE_ORDER_MARK = '\uFEFF'
    }
}
