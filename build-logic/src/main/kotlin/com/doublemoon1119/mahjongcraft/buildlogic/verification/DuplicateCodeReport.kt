package com.doublemoon1119.mahjongcraft.buildlogic.verification

import kotlin.time.Duration

/** 重複程式碼檢查的完整報告。 */
internal object DuplicateCodeReport {
    /**
     * 產生報告文字：摘要、新出現的重複、各項保留的重複與過時的項目。
     *
     * @param verdict 依清單分類的掃描結果。
     * @param minimumTokens 算作重複的最少 token 數。
     * @param directoryCount 掃描的目錄數。
     * @param duration 掃描所花的時間。
     * @return 報告文字。
     */
    fun render(verdict: DuplicateCodeVerdict, minimumTokens: Int, directoryCount: Int, duration: Duration): String = buildString {
        val allowedCount = verdict.allowed.values.sumOf { it.size }
        appendLine("Duplicate code report")
        appendLine("Minimum tokens: $minimumTokens")
        appendLine("Scanned directories: $directoryCount")
        appendLine("Scan time: $duration")
        appendLine("Duplicate groups: ${verdict.unexpected.size + allowedCount} (new ${verdict.unexpected.size}, allowed $allowedCount)")
        appendLine("Stale allow-list entries: ${verdict.stale.size}")
        if (verdict.unexpected.isNotEmpty()) {
            appendLine()
            appendLine("== New duplicates ==")
            verdict.unexpected.forEach { appendLine(it) }
        }
        if (verdict.allowed.isNotEmpty()) {
            appendLine()
            appendLine("== Allowed duplicates ==")
            verdict.allowed.forEach { (entry, groups) ->
                appendLine()
                entry.reasons.forEach { appendLine("# $it") }
                groups.forEach { appendLine(it) }
            }
        }
        if (verdict.stale.isNotEmpty()) {
            appendLine()
            appendLine("== Stale allow-list entries ==")
            verdict.stale.forEach { appendLine(it) }
        }
    }
}
