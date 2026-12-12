package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 記錄一段報告所屬的版本、情境與執行設定，供比對兩輪執行。
 *
 * @property schema 這個格式的版本，目前為 [SCHEMA]。
 * @property runId 所屬的那一輪的識別碼。
 * @property target 測試的模組名稱。
 * @property revision 這一輪所測的提交的完整雜湊（[AutotestRunManifest.revision]）。取不到時為 null。
 * @property worktree 這一輪開始時工作樹的狀態。
 * @property scenario 情境名稱，例如 `server-matches`。
 * @property scenarioVersion 情境的版本。情境內容（規則、桌、座位、AI 策略、亂數來源、關服重開的流程）改變時遞增。
 * @property phase 這份報告是哪一段，例如 `start`、`resume`。
 * @property tickMode 這一段的設定要求的刻模式，不代表實際執行的情況：要求 sprint 試驗時兩段都記為 sprint 試驗，要求加速但沒有任何
 *   窗口加速時仍記為加速。實際是否加速由每個窗口的證據判定。
 * @property handoffId 關服重開交接的識別碼，第一段寫入重開紀錄、第二段讀出。還沒有交接時為 null。
 */
@Serializable
internal data class AutotestReportIdentity(
    val schema: Int,
    val runId: String,
    val target: String,
    val revision: String?,
    val worktree: AutotestWorktreeState,
    val scenario: String,
    val scenarioVersion: Int,
    val phase: String,
    val tickMode: AutotestTickMode,
    val handoffId: String?,
) {
    companion object {
        /** 目前的格式版本。 */
        const val SCHEMA: Int = 1
    }
}

/** 一輪自動測試開始時工作樹的狀態。 */
@Serializable
internal enum class AutotestWorktreeState {
    /** Git 沒有回報已暫存、未暫存或未追蹤的改動，不含被忽略的檔案。 */
    @SerialName("clean")
    CLEAN,

    /** Git 回報了已暫存、未暫存或未追蹤的改動。 */
    @SerialName("modified")
    MODIFIED,

    /** 取不到 Git 資訊。 */
    @SerialName("unknown")
    UNKNOWN,
}

/** 牌局步驟要求的刻模式。 */
@Serializable
internal enum class AutotestTickMode {
    /** 原速。 */
    @SerialName("normal")
    NORMAL,

    /** 以刻加速等各桌回到房間。 */
    @SerialName("accelerated")
    ACCELERATED,

    /** 第一場對局以原版 `/tick sprint` 試驗。 */
    @SerialName("sprint-trial")
    SPRINT_TRIAL,
}
