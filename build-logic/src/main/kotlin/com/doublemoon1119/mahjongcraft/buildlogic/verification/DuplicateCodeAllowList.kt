package com.doublemoon1119.mahjongcraft.buildlogic.verification

/**
 * 刻意保留的重複程式碼清單。
 *
 * 檔案以空行分成多段，每一段是一項：
 *
 * - 以 `# ` 開頭的行是保留的原因，至少一行；
 * - 其餘的行各是一個路徑樣式，相對於 repository 根目錄，至少一行。
 * - 只有原因、沒有路徑樣式的段落是說明，不是項目。
 *
 * 路徑樣式中 `**` 代表任意層目錄，`*` 代表一層之內的任意字元，`?` 代表一個字元。一組重複的每一處都符合同一項的某個
 * 路徑樣式時，這一組就由該項保留；多項都符合時由最前面的一項保留。
 *
 * @property entries 清單中的項目，依出現順序。
 */
internal class DuplicateCodeAllowList(val entries: List<Entry>) {
    /**
     * 依清單把掃描結果分成保留與新出現的重複，並找出已經沒有重複可保留的項目。
     *
     * @param groups 掃描到的重複片段。
     * @return 分類結果。
     */
    fun evaluate(groups: List<DuplicateCodeGroup>): DuplicateCodeVerdict {
        val allowed = linkedMapOf<Entry, MutableList<DuplicateCodeGroup>>()
        val unexpected = mutableListOf<DuplicateCodeGroup>()
        groups.forEach { group ->
            val entry = entries.firstOrNull { it.allows(group) }
            if (entry == null) unexpected += group else allowed.getOrPut(entry) { mutableListOf() } += group
        }
        return DuplicateCodeVerdict(
            unexpected = unexpected,
            allowed = allowed,
            stale = entries.filter { it !in allowed },
        )
    }

    /**
     * 清單中的一項。
     *
     * @property line 這一項在檔案中的第一行，從 1 開始。
     * @property reasons 保留的原因，每一行一個元素，不含開頭的 `# `。
     * @property patterns 路徑樣式。
     */
    class Entry(val line: Int, val reasons: List<String>, val patterns: List<String>) {
        /** 由路徑樣式轉成的正規表示式。 */
        private val regexes = patterns.map(::globRegex)

        /**
         * 這一項是否保留指定的一組重複。
         *
         * @param group 一組重複。
         * @return 每一處都符合某個路徑樣式時為 true。
         */
        fun allows(group: DuplicateCodeGroup): Boolean = group.places.all { place -> regexes.any { it.matches(place.path) } }

        /** 以行號與第一行原因表示。 */
        override fun toString(): String = "line $line: ${reasons.first()}"
    }

    companion object {
        /** 原因行的開頭。 */
        private const val REASON_PREFIX = "# "

        /**
         * 讀取清單內容。
         *
         * @param text 清單檔的內容。
         * @return 清單。
         * @throws IllegalArgumentException 某一段有路徑樣式卻沒有原因，或原因行少了 `# ` 之後的文字。
         */
        fun parse(text: String): DuplicateCodeAllowList {
            val entries = mutableListOf<Entry>()
            var blockStart = 0
            val block = mutableListOf<String>()
            fun closeBlock() {
                if (block.isEmpty()) return
                val reasons = block.filter { it.startsWith("#") }
                val patterns = block.filterNot { it.startsWith("#") }
                require(reasons.all { it.startsWith(REASON_PREFIX) && it.length > REASON_PREFIX.length }) {
                    "Duplicate code allow list line $blockStart: a reason line must start with '$REASON_PREFIX' followed by text"
                }
                if (patterns.isNotEmpty()) {
                    require(reasons.isNotEmpty()) { "Duplicate code allow list line $blockStart: an entry needs a reason line starting with '$REASON_PREFIX'" }
                    entries += Entry(line = blockStart, reasons = reasons.map { it.removePrefix(REASON_PREFIX) }, patterns = patterns)
                }
                block.clear()
            }
            text.lines().forEachIndexed { index, raw ->
                val line = raw.trim()
                if (line.isEmpty()) {
                    closeBlock()
                } else {
                    if (block.isEmpty()) blockStart = index + 1
                    block += line
                }
            }
            closeBlock()
            return DuplicateCodeAllowList(entries)
        }

        /**
         * 把路徑樣式轉成正規表示式。
         *
         * @param pattern 路徑樣式。
         * @return 比對整個相對路徑的正規表示式。
         */
        private fun globRegex(pattern: String): Regex {
            val regex = StringBuilder()
            var index = 0
            while (index < pattern.length) {
                val char = pattern[index]
                when {
                    pattern.startsWith("**/", index) -> {
                        regex.append("(?:.*/)?")
                        index += "**/".length
                        continue
                    }
                    pattern.startsWith("**", index) -> {
                        regex.append(".*")
                        index += "**".length
                        continue
                    }
                    char == '*' -> regex.append("[^/]*")
                    char == '?' -> regex.append("[^/]")
                    else -> regex.append(Regex.escape(char.toString()))
                }
                index++
            }
            return Regex(regex.toString())
        }
    }
}
