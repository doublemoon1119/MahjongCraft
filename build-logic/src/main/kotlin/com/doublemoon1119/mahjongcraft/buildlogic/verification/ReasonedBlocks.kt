package com.doublemoon1119.mahjongcraft.buildlogic.verification

/** 原因行的開頭。 */
private const val REASON_PREFIX: String = "# "

/**
 * 清單檔中附有原因的一段。
 *
 * @property line 這一段在檔案中的第一行，從 1 開始。
 * @property reasons 原因，每一行一個元素，不含開頭的 `# `。
 * @property values 原因以外的行。
 */
internal class ReasonedBlock(val line: Int, val reasons: List<String>, val values: List<String>)

/**
 * 讀取以空行分段、每一段都要說明原因的清單檔。
 *
 * - 以 `# ` 開頭的行是原因，其餘的行是內容。
 * - 只有原因、沒有內容的段落是說明，不在結果中。
 *
 * @param text 清單檔的內容。
 * @param name 清單的名稱，寫在錯誤訊息中。
 * @return 有內容的段落，依出現順序。
 * @throws IllegalArgumentException 某一段有內容卻沒有原因，或原因行少了 `# ` 之後的文字。
 */
internal fun parseReasonedBlocks(text: String, name: String): List<ReasonedBlock> {
    val blocks = mutableListOf<ReasonedBlock>()
    var start = 0
    val block = mutableListOf<String>()
    fun close() {
        val (reasons, values) = block.partition { it.startsWith("#") }
        block.clear()
        require(reasons.all { it.startsWith(REASON_PREFIX) && it.length > REASON_PREFIX.length }) {
            "$name line $start: a reason line must start with '$REASON_PREFIX' followed by text"
        }
        if (values.isEmpty()) return
        require(reasons.isNotEmpty()) { "$name line $start: an entry needs a reason line starting with '$REASON_PREFIX'" }
        blocks += ReasonedBlock(line = start, reasons = reasons.map { it.removePrefix(REASON_PREFIX) }, values = values)
    }
    text.lines().forEachIndexed { index, raw ->
        val line = raw.trim()
        if (line.isEmpty()) {
            close()
        } else {
            if (block.isEmpty()) start = index + 1
            block += line
        }
    }
    close()
    return blocks
}
