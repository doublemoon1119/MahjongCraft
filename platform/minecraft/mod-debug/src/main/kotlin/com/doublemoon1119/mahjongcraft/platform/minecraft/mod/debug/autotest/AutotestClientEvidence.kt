package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest

import kotlinx.serialization.Serializable

/**
 * 用戶端自動測試報告自己產生的證據，供比對原速與加速兩輪執行。這一輪的刻模式記在報告的執行身分（[AutotestReportIdentity.tickMode]）。
 *
 * @property schema 這個格式的版本，目前為 [SCHEMA]。
 * @property play `play` 步驟的證據；這一輪沒有執行 `play`，或 `play` 沒有產生證據時為 null。
 */
@Serializable
internal data class AutotestClientEvidence(val schema: Int, val play: AutotestPlayEvidence?) {
    companion object {
        /** 目前的格式版本。 */
        const val SCHEMA: Int = 1
    }
}

/**
 * `play` 步驟的證據：一場以固定種子開局、無人操作打到結束的一局戰。只在 `play` 每一項檢查都通過時產生。
 *
 * @property fixture 固定開局的身分。
 * @property matchId 這一場的識別碼，只在同一輪內有意義。
 * @property replay 這一場整理後牌譜的指紋。
 * @property settlement 這一局的結算。
 * @property matchResult 整場的結果。
 * @property discards 本機玩家打牌的來源。
 * @property lease 刻速租約；原速的一輪為 null。
 * @property phases 各階段的真實時間（毫秒），只供報告，不比對。
 */
@Serializable
internal data class AutotestPlayEvidence(
    val fixture: AutotestPlayFixture,
    val matchId: String,
    val replay: AutotestReplayFingerprint,
    val settlement: AutotestPlaySettlement,
    val matchResult: AutotestPlayMatchResult,
    val discards: AutotestPlayDiscards,
    val lease: AutotestPlayLease?,
    val phases: Map<String, Long>,
)

/**
 * 固定開局的身分。
 *
 * @property name 情境名稱，例如 `play-one-hand`。
 * @property version 情境版本。
 * @property rule 牌桌的規則識別碼。
 * @property seats 座位數。
 * @property seed 種子標籤。
 * @property strategies 三家 AI 的腳本策略鍵，依座位。
 */
@Serializable
internal data class AutotestPlayFixture(
    val name: String,
    val version: Int,
    val rule: String,
    val seats: Int,
    val seed: String,
    val strategies: List<String>,
)

/**
 * 這一局的結算。
 *
 * @property kind 結算的種類，例如 `exhaustive-draw`。
 * @property scores 結算後各座位的分數，依座位。
 */
@Serializable
internal data class AutotestPlaySettlement(val kind: String, val scores: List<Int>)

/**
 * 整場的結果。
 *
 * @property reason 結束的原因。
 * @property scores 最終分數，依座位。
 */
@Serializable
internal data class AutotestPlayMatchResult(val reason: String, val scores: List<Int>)

/**
 * 本機玩家打牌的來源：每張被採用的打牌依決定它的來源計一次。
 *
 * @property automatic 本機玩家啟用的自動操作。
 * @property player 玩家自己的操作。
 * @property serverAction 伺服器代為送出的動作。
 * @property forced 逾時、離線等強制代打。
 */
@Serializable
internal data class AutotestPlayDiscards(val automatic: Long, val player: Long, val serverAction: Long, val forced: Long)

/**
 * `play` 的刻速租約：開局之前取得，回到房間之後釋放；牌局推進時閘門改回基準間隔。
 *
 * @property baselineIntervalNanos 基準的每刻間隔（奈秒）。
 * @property intervalNanos 閘門開著時的加速間隔（奈秒）。
 * @property restore 改回的結果，例如 `restored`、`restore-failed`、`externally-superseded`。
 * @property interference 讓租約失效的干擾；沒有時為 null。
 * @property serverCompleted 伺服器以加速間隔完成的刻數。
 * @property clientCompleted 用戶端以加速間隔完成的刻數。
 */
@Serializable
internal data class AutotestPlayLease(
    val baselineIntervalNanos: Long,
    val intervalNanos: Long,
    val restore: String,
    val interference: String?,
    val serverCompleted: Long,
    val clientCompleted: Long,
)
