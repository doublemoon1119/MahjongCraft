package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest

import kotlinx.serialization.Serializable

/**
 * 一次自動測試的報告。
 *
 * @property target 測試的目標，例如 Minecraft 版本與載入器。
 * @property runId 這份報告所屬的那一輪的識別碼（[AutotestRunEvidence]）。沒有經由 Gradle 的自動測試總任務啟動、沒有那一輪的清單時為 null。
 * @property identity 這份報告的執行身分，供比對兩輪執行。伺服器自動測試的報告都有；用戶端自動測試的報告在有這一輪的清單時有；
 *   其他為 null。
 * @property evidence 這一段自己產生的每場證據，供比對兩輪執行。只有伺服器自動測試的報告有，其他為 null。
 * @property client 用戶端自動測試自己產生的證據，供比對兩輪執行。只有用戶端自動測試的報告有，其他為 null。
 * @property shard 分成幾份執行時，這份報告是第幾份。沒有分份時為 null。
 * @property startedAt 開始時間，ISO 8601 格式。
 * @property durationMillis 總耗時（毫秒）。
 * @property status 整體結果：任何步驟失敗或中止時不是通過。
 * @property notes 執行測試的人需要知道的事，例如測試代為同意了 Minecraft EULA。沒有時為空。
 * @property steps 各步驟的結果，依執行順序。
 */
@Serializable
internal data class AutotestReport(
    val target: String,
    val runId: String?,
    val identity: AutotestReportIdentity?,
    val evidence: AutotestReportEvidence?,
    val client: AutotestClientEvidence?,
    val shard: AutotestReportShard?,
    val startedAt: String,
    val durationMillis: Long,
    val status: AutotestStatus,
    val notes: List<String>,
    val steps: List<AutotestStepResult>,
)

/**
 * 一個步驟的結果。
 *
 * @property id 步驟識別碼。
 * @property status 步驟結果。
 * @property durationMillis 耗時（毫秒）。
 * @property checks 步驟中的各項檢查。
 * @property screenshots 截圖檔名，相對於報告所在資料夾。
 * @property sounds 步驟期間被攔下的聲音播放要求。
 * @property error 使步驟中斷的錯誤與堆疊。沒有時為 null。
 * @property timings 步驟期間的量測值（耗時、次數與時刻），供分析等待花在哪裡；不影響步驟結果。沒有量測時為空。
 * @property replays 步驟中封存的牌譜指紋，供不同次執行逐場比對。沒有時為空。
 */
@Serializable
internal data class AutotestStepResult(
    val id: String,
    val status: AutotestStatus,
    val durationMillis: Long,
    val checks: List<AutotestCheck>,
    val screenshots: List<String>,
    val sounds: List<AutotestSoundRecord>,
    val error: String?,
    val timings: List<AutotestTiming>,
    val replays: List<AutotestReplayFingerprint>,
)

/**
 * 一組量測值（耗時、次數與時刻）。
 *
 * @property name 量測對象，例如某張牌桌或伺服器刻。
 * @property values 量測值，以名稱索引；單位寫在名稱結尾（`Ticks`、`Millis`、`Micros`、`Count`）。量不到的項目不出現，與 0 區分。
 */
@Serializable
internal data class AutotestTiming(val name: String, val values: Map<String, Long>)

/**
 * 一場封存牌譜的指紋：去掉每次執行都會不同的部分後的內容雜湊。
 *
 * @property rule 牌桌的規則識別碼。
 * @property matchIndex 這張牌桌的第幾場對局，從 0 起算。
 * @property normalization 去掉執行差異的規則版本；版本不同的指紋不能比較。
 * @property sha256 處理後內容的 SHA-256，十六進位小寫。
 * @property transactionCount 各局交易筆數的總和。
 * @property file 處理後內容的檔名，相對於報告所在資料夾。
 */
@Serializable
internal data class AutotestReplayFingerprint(
    val rule: String,
    val matchIndex: Int,
    val normalization: Int,
    val sha256: String,
    val transactionCount: Int,
    val file: String,
)

/**
 * 一項檢查。
 *
 * @property name 檢查內容。
 * @property passed 是否通過。
 * @property detail 補充說明，例如失敗的原因。沒有時為 null。
 */
@Serializable
internal data class AutotestCheck(val name: String, val passed: Boolean, val detail: String?)

/**
 * 報告中的一次聲音播放要求。
 *
 * @property soundId 聲音事件的識別碼。
 * @property atMillis 自動測試開始後多久發生（毫秒）。
 */
@Serializable
internal data class AutotestSoundRecord(val soundId: String, val atMillis: Long)
