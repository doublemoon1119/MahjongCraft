package com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotest

import java.io.File

/**
 * 比對時記下問題的範圍。
 *
 * @property findings 收集問題的清單。
 * @property side 哪一邊。
 * @property target 哪個目標。
 * @property source 來源。
 */
internal class AutotestComparisonScope(
    val findings: MutableList<AutotestComparisonFinding>,
    val side: String?,
    val target: String?,
    val source: String?,
) {
    /** 記下問題前的數量，用來判斷某段驗證是否有新問題。 */
    val count: Int get() = findings.size

    /**
     * 記下一個問題。說明與紀錄都截短：報告中的值可能很大，不能整份留在問題清單裡。
     *
     * @param message 問題的說明。
     * @param key 哪一筆紀錄；沒有時為 null。
     */
    fun fail(message: String, key: Any? = null) {
        findings += AutotestComparisonFinding(
            side = side,
            target = target,
            source = source,
            key = key?.toString()?.let { AutotestReplayFile.bounded(it, FINDING_LIMIT) },
            message = AutotestReplayFile.bounded(message, FINDING_LIMIT),
        )
    }

    /**
     * 同一邊與目標、另一個來源的範圍。
     *
     * @param file 來源。
     * @return 新的範圍。
     */
    fun at(file: File): AutotestComparisonScope = AutotestComparisonScope(findings, side, target, file.path)

    private companion object {
        /** 每個問題的說明與紀錄最多的字數。 */
        const val FINDING_LIMIT = 2000
    }
}
