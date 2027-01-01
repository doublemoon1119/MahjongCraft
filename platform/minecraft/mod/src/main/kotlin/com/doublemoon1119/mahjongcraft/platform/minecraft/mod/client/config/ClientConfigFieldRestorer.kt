package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config

/**
 * 設定檔中一個受控欄位的位置：它的鍵與所在的段落。
 *
 * @property key TOML 欄位鍵。
 * @property section 欄位所在的段落名稱，例如 `hud-layout`。在檔案最上層、不屬於任何段落時為 null。
 */
internal data class ControlledClientConfigField(val key: String, val section: String?)

/**
 * 補上設定檔缺少的受控欄位後的結果。
 *
 * @property content 補上之後的設定檔內容。沒有缺少時與原內容相同。
 * @property addedKeys 補上的欄位鍵，依 [restoreMissingClientConfigFields] 收到的順序。
 */
internal data class RestoredClientConfig(val content: String, val addedKeys: List<String>)

/**
 * 從內附範本補上設定檔缺少的受控欄位，其他內容（玩家的註解與排版）一律不動：
 *
 * - 缺少的欄位取範本中那一行，連同緊接在上方的說明註解，插入設定檔中對應段落的末尾。
 * - 整個段落都缺少時，把範本中的整段（段落上方的說明註解、段落標題與所有欄位）補在檔案末尾。
 * - 最上層的欄位插入在第一個段落之前，以免落進段落裡。
 * - 欄位所屬段落中已有同一個鍵的一行（即使值寫錯）就不補，避免重複的鍵。寫在別的段落的同名鍵不算，
 *   欄位仍補進它所屬的段落。
 *
 * @param content 設定檔目前的內容。
 * @param template 內附的帶註解範本。
 * @param fields 受控欄位。
 * @return 補上之後的內容與補上的欄位鍵。
 * @throws IllegalStateException 範本中沒有某個受控欄位時。
 */
internal fun restoreMissingClientConfigFields(
    content: String,
    template: String,
    fields: List<ControlledClientConfigField>,
): RestoredClientConfig {
    val newline = if ("\r\n" in content) "\r\n" else "\n"
    val lines = content.split(newline).toMutableList()
    val templateLines = template.replace("\r\n", "\n").split("\n")
    val added = mutableListOf<String>()
    fields.filterNot { hasKeyInSection(lines, it) }.groupBy { it.section }.forEach { (section, missing) ->
        if (section != null && headerIndex(lines, section) == null) {
            appendSection(lines, templateLines, section)
            added += missing.map { it.key }
            return@forEach
        }
        missing.forEach { field ->
            val snippet = templateFieldLines(templateLines, field)
            insertAtSectionEnd(lines, section, snippet)
            added += field.key
        }
    }
    return RestoredClientConfig(content = lines.joinToString(newline), addedKeys = added)
}

/**
 * 判斷欄位所屬的段落中是否已有這個鍵的一行。
 *
 * @param lines 設定檔的各行。
 * @param field 欄位。
 * @return 有時為 true；段落不存在時為 false。
 */
private fun hasKeyInSection(lines: List<String>, field: ControlledClientConfigField): Boolean {
    val range = sectionLineRange(lines, field.section) ?: return false
    val pattern = Regex("""^\s*${Regex.escape(field.key)}\s*=""")
    return range.any { pattern.containsMatchIn(lines[it]) }
}

/**
 * 只在欄位所屬的段落中替換欄位那一行，其他段落的同名鍵不動。
 *
 * @param content 設定檔內容。
 * @param section 段落名稱。最上層時為 null。
 * @param lineRegex 比對欄位那一行的比對式，以多行模式比對。
 * @param replacement 由比對結果產生替換內容。
 * @return 替換後的內容；段落不存在或段落中沒有這一行時為 null。
 */
internal fun replaceFieldInSection(
    content: String,
    section: String?,
    lineRegex: Regex,
    replacement: (MatchResult) -> CharSequence,
): String? {
    val newline = if ("\r\n" in content) "\r\n" else "\n"
    val lines = content.split(newline)
    val range = sectionLineRange(lines, section)?.takeUnless(IntRange::isEmpty) ?: return null
    val body = lines.subList(range.first, range.last + 1).joinToString(newline)
    if (!lineRegex.containsMatchIn(body)) return null
    val replaced = lineRegex.replace(body, replacement)
    return (lines.subList(0, range.first) + replaced + lines.subList(range.last + 1, lines.size)).joinToString(newline)
}

/**
 * 段落內容所在的行：段落標題的下一行到下一個段落標題之前。最上層是第一個段落標題之前的各行。
 *
 * @param lines 設定檔的各行。
 * @param section 段落名稱。最上層時為 null。
 * @return 行號範圍；段落不存在時為 null。
 */
private fun sectionLineRange(lines: List<String>, section: String?): IntRange? {
    val start = if (section == null) 0 else (headerIndex(lines, section) ?: return null) + 1
    val end = (start until lines.size).firstOrNull { isHeader(lines[it]) } ?: lines.size
    return start until end
}

/**
 * 找出段落標題所在的行，標題後面可以有註解。
 *
 * @param lines 設定檔的各行。
 * @param section 段落名稱。
 * @return 標題的行號。沒有這個段落時為 null。
 */
private fun headerIndex(lines: List<String>, section: String): Int? {
    val header = Regex("""^\s*\[\s*${Regex.escape(section)}\s*]\s*(#.*)?$""")
    return lines.indexOfFirst(header::matches).takeIf { it >= 0 }
}

/**
 * 判斷一行是否是段落標題。
 *
 * @param line 一行內容。
 * @return 是段落標題時為 true。
 */
private fun isHeader(line: String): Boolean = line.trimStart().startsWith("[")

/**
 * 判斷一行是否是註解。
 *
 * @param line 一行內容。
 * @return 是註解時為 true。
 */
private fun isComment(line: String): Boolean = line.trimStart().startsWith("#")

/**
 * 從 [index] 往上取緊接的註解行的起點，中間沒有空行。
 *
 * @param lines 各行。
 * @param index 要找上方註解的那一行。
 * @return 註解起點的行號。上方沒有註解時為 [index]。
 */
private fun leadingCommentStart(lines: List<String>, index: Int): Int {
    var start = index
    while (start > 0 && isComment(lines[start - 1])) start--
    return start
}

/**
 * 取範本中一個欄位的那一行，連同緊接在上方的說明註解。
 *
 * @param templateLines 範本的各行。
 * @param field 欄位。
 * @return 要插入的各行。
 * @throws IllegalStateException 範本中沒有這個欄位時。
 */
private fun templateFieldLines(templateLines: List<String>, field: ControlledClientConfigField): List<String> {
    val pattern = Regex("""^\s*${Regex.escape(field.key)}\s*=""")
    val index = templateLines.indexOfFirst(pattern::containsMatchIn)
    check(index >= 0) { "The bundled client config template has no field '${field.key}'" }
    val commentStart = leadingCommentStart(templateLines, index)
    // 緊接在段落標題下方的註解屬於段落，不跟著欄位走。
    val start = if (commentStart > 0 && isHeader(templateLines[commentStart - 1])) index else commentStart
    return templateLines.subList(start, index + 1)
}

/**
 * 把幾行插入段落的末尾：下一個段落（連同它上方的說明註解）之前，最後一行內容之後。
 *
 * @param lines 設定檔的各行，直接修改。
 * @param section 段落名稱。最上層時為 null。
 * @param snippet 要插入的各行。
 */
private fun insertAtSectionEnd(lines: MutableList<String>, section: String?, snippet: List<String>) {
    val sectionStart = section?.let { checkNotNull(headerIndex(lines, it)) + 1 } ?: 0
    val nextHeader = (sectionStart until lines.size).firstOrNull { isHeader(lines[it]) } ?: lines.size
    var end = if (nextHeader < lines.size) leadingCommentStart(lines, nextHeader) else nextHeader
    while (end > sectionStart && lines[end - 1].isBlank()) end--
    val separated = if (isComment(snippet.first()) && end > sectionStart) listOf("") + snippet else snippet
    val trailing = if (end < lines.size && lines[end].isNotBlank()) listOf("") else emptyList()
    lines.addAll(end, separated + trailing)
}

/**
 * 把範本中的整個段落補在檔案末尾：段落上方的說明註解、標題與段落裡的各行。
 *
 * @param lines 設定檔的各行，直接修改。
 * @param templateLines 範本的各行。
 * @param section 段落名稱。
 * @throws IllegalStateException 範本中沒有這個段落時。
 */
private fun appendSection(lines: MutableList<String>, templateLines: List<String>, section: String) {
    val header = checkNotNull(headerIndex(templateLines, section)) { "The bundled client config template has no section '$section'" }
    val nextHeader = (header + 1 until templateLines.size).firstOrNull { isHeader(templateLines[it]) } ?: templateLines.size
    var end = if (nextHeader < templateLines.size) leadingCommentStart(templateLines, nextHeader) else nextHeader
    while (end > header + 1 && templateLines[end - 1].isBlank()) end--
    val block = templateLines.subList(leadingCommentStart(templateLines, header), end)
    val trailingNewline = lines.lastOrNull() == ""
    if (trailingNewline) lines.removeAt(lines.lastIndex)
    while (lines.isNotEmpty() && lines.last().isBlank()) lines.removeAt(lines.lastIndex)
    if (lines.isNotEmpty()) lines += ""
    lines += block
    if (trailingNewline) lines += ""
}
