package com.doublemoon1119.mahjongcraft.buildlogic.verification

import com.doublemoon1119.mahjongcraft.buildlogic.publishing.compatibility.ReleaseVersion

/** 字串與註解。其中提到的標記不算。 */
private val STRING_OR_COMMENT: Regex =
    Regex("""\"{3}.*?\"{3}|"(?:[^"\\\n]|\\.)*"|'(?:[^'\\\n]|\\.)+'|/\*.*?\*/|//[^\n]*""", RegexOption.DOT_MATCHES_ALL)

/** 沒有改名的匯入。改名的匯入不在其中，因為之後的標記認不出來。 */
private val PLAIN_IMPORT: Regex = Regex("""^import[ \t]+[\w.]+[ \t\r]*$""", RegexOption.MULTILINE)

/** 提到標記名稱的地方，不含標記自己的宣告。不限定前面的寫法，所以指定對象、完整名稱與 `@[...]` 都算。 */
private val MARKER: Regex = Regex("""(?<!\bclass )\bRemoveIn\b""")

/** 標記的參數：版本與要做的事，都直接寫成字串。 */
private val ARGUMENTS: Regex =
    Regex("""\s*\(\s*(?:version\s*=\s*)?"(\d+\.\d+\.\d+)"\s*,\s*(?:action\s*=\s*)?"((?:[^"\\\n]|\\.)+)"\s*,?\s*\)""")

/**
 * 原始碼中一個 `@RemoveIn` 標記。
 *
 * @property line 標記所在的行，從 1 開始。
 * @property version 開始不再保留的版本。讀不出參數時為 null。
 * @property action 屆時要做的事。讀不出參數時為空字串。
 */
internal data class PendingRemoval(val line: Int, val version: String?, val action: String) {
    /**
     * 目前的版本是否已經到了要移除的時候。
     *
     * 開發中與預覽的版本也算，例如 `0.5.0-SNAPSHOT` 已經到達 `0.5.0`。
     *
     * @param current 模組目前的版本。
     * @return 到達或超過 [version] 時為 true。讀不出版本時為 false。
     */
    fun isDue(current: String): Boolean = version != null && ReleaseVersion(current.substringBefore('-')) >= ReleaseVersion(version)
}

/**
 * 找出一個 Kotlin 檔案中的 `@RemoveIn` 標記。
 *
 * @param source 檔案內容。
 * @return 依出現順序排列的標記，包含讀不出參數的標記。
 */
internal fun pendingRemovals(source: String): List<PendingRemoval> {
    // 換成等長的空白，位置與行號不變。字串只在找標記時清空，讀參數時仍要用到。
    val withoutComments = source.replace(STRING_OR_COMMENT) { if (it.value.startsWith("/")) it.value.blanked() else it.value }
    val code = withoutComments.replace(STRING_OR_COMMENT) { it.value.blanked() }.replace(PLAIN_IMPORT) { it.value.blanked() }
    return MARKER.findAll(code).map { marker ->
        val line = code.take(marker.range.first).count { it == '\n' } + 1
        val arguments = ARGUMENTS.matchAt(withoutComments, marker.range.last + 1)
        PendingRemoval(line, arguments?.groupValues?.get(1), arguments?.groupValues?.get(2).orEmpty())
    }.toList()
}

/** 換成等長的空白，保留換行。 */
private fun String.blanked(): String = map { if (it == '\n') it else ' ' }.joinToString("")
