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
 * `play` 步驟的證據：一場以固定種子開局、無人操作打到結束的一局戰。
 *
 * - [checkpoints] 依發生順序；名稱屬於 [AutotestPlayCheckpoint.NAMES]，`local-discard-` 後接從 1 起算的序號。
 * - 計數都是非負整數。
 *
 * @property fixture 固定開局的身分。
 * @property matchId 這一場的識別碼，只在同一輪內有意義。
 * @property checkpoints 具名檢查點。
 * @property replay 這一場整理後牌譜的指紋。
 * @property settlement 這一局的結算。
 * @property matchResult 整場的結果。
 * @property audit 開局持有期間的稽核。
 * @property inputs 開局放開之後被拒的本機玩家輸入。
 * @property discards 本機玩家打牌的來源。
 * @property ai AI 策略要求的結果。
 * @property sounds 本機玩家打牌落地的聲音提示。
 * @property lease 刻速租約；原速的一輪為 null。
 * @property phases 各階段的真實時間（毫秒），只供報告，不比對。
 */
@Serializable
internal data class AutotestPlayEvidence(
    val fixture: AutotestPlayFixture,
    val matchId: String,
    val checkpoints: List<AutotestPlayCheckpoint>,
    val replay: AutotestReplayFingerprint,
    val settlement: AutotestPlaySettlement,
    val matchResult: AutotestPlayMatchResult,
    val audit: AutotestPlayAudit,
    val inputs: AutotestPlayInputs,
    val discards: AutotestPlayDiscards,
    val ai: AutotestPlayAi,
    val sounds: AutotestPlaySounds,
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
 * 一個具名檢查點。
 *
 * @property name 名稱。
 * @property round 這一局的序號，從 0 起算；與局無關時為 null。
 * @property transaction 這一局內的交易序號，從 0 起算；不對應交易時為 null。
 */
@Serializable
internal data class AutotestPlayCheckpoint(val name: String, val round: Int?, val transaction: Int?) {
    companion object {
        /** 本機玩家第 N 次打牌的名稱前綴。 */
        const val LOCAL_DISCARD_PREFIX: String = "local-discard-"

        /** 固定的檢查點名稱（不含 [LOCAL_DISCARD_PREFIX] 的名稱）。 */
        val NAMES: Set<String> = setOf(
            "opening-held",
            "controls-accepted",
            "opening-released",
            "round-settled",
            "match-ended",
            "returned-to-room",
        )
    }
}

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
 * 開局持有期間的稽核。
 *
 * @property violations 持有期間這張牌桌未授權的採用次數。
 * @property authorizedRevision 授權的自動操作更新產生的修訂號；沒有發生時為 null。
 */
@Serializable
internal data class AutotestPlayAudit(val violations: Long, val authorizedRevision: Long?)

/**
 * 開局放開之後被拒的本機玩家輸入。
 *
 * @property rejectedActions 被拒的對局操作。
 * @property rejectedControlUpdates 被拒的自動操作更新。
 */
@Serializable
internal data class AutotestPlayInputs(val rejectedActions: Long, val rejectedControlUpdates: Long)

/**
 * 本機玩家打牌的來源。
 *
 * @property automatic 由自動摸切採用。
 * @property player 由玩家操作採用。
 * @property timeout 逾時代打。
 * @property offline 離線代打。
 */
@Serializable
internal data class AutotestPlayDiscards(val automatic: Long, val player: Long, val timeout: Long, val offline: Long)

/**
 * AI 策略要求的結果。每個策略要求恰好歸到一種結果；固定的機械動作另外計。
 *
 * @property requests 策略要求數。
 * @property adopted 策略回傳有效、未被修改的提交，而且主要嘗試被採用。
 * @property notAdopted 策略回傳了，但主要嘗試沒有被採用（被拒、過期或沒有寫入）。
 * @property substituted 提交無效被換成預設，或改用固定指令。
 * @property failed 策略失敗、逾時或前一個仍在執行。
 * @property superseded 被取代或取消。
 * @property fixedActions 不經策略的固定機械動作，例如一般的摸牌。
 */
@Serializable
internal data class AutotestPlayAi(
    val requests: Long,
    val adopted: Long,
    val notAdopted: Long,
    val substituted: Long,
    val failed: Long,
    val superseded: Long,
    val fixedActions: Long,
)

/**
 * 本機玩家打牌落地的聲音提示。預期的提示由本機玩家的打牌決定，每個恰好有一個來源的終點結果：[sent] 或其中一種沒有送出的結果。
 *
 * @property expected 預期的提示數。
 * @property sent 成功送到測試的連線。
 * @property scheduleFailed 排程失敗。
 * @property expired 等待期間過期。
 * @property entityRemoved 牌的實體在送出前被移除。
 * @property queueReplaced 等待送出的佇列被取代。
 * @property notDelivered 沒有送到測試的連線。
 * @property received 成功送出而且對到一個用戶端聲音要求。
 * @property missing 成功送出，但同一條連線之後的標記處理完時仍沒有對到用戶端聲音要求。
 */
@Serializable
internal data class AutotestPlaySounds(
    val expected: Long,
    val sent: Long,
    val scheduleFailed: Long,
    val expired: Long,
    val entityRemoved: Long,
    val queueReplaced: Long,
    val notDelivered: Long,
    val received: Long,
    val missing: Long,
)

/**
 * `play` 的刻速租約。
 *
 * @property baselineIntervalNanos 租約開始前的每刻間隔（奈秒）；閘門關著的段落使用它。
 * @property segments 每個公布的序號一段，依序號。
 * @property restore 改回的結果，例如 `restored`、`restore-failed`、`externally-superseded`。
 * @property hooksFired 每個必要的 hook 都觸發過。
 * @property interference 讓租約失效的干擾；沒有時為 null。
 */
@Serializable
internal data class AutotestPlayLease(
    val baselineIntervalNanos: Long,
    val segments: List<AutotestPlayLeaseSegment>,
    val restore: String,
    val hooksFired: Boolean,
    val interference: String?,
)

/**
 * 租約中一個序號的一段。只有閘門開著的段落有快刻；完成的刻數只算快刻中世界推進的刻。
 *
 * @property sequence 序號。
 * @property gateOpen 這一段閘門是否開著（加速間隔）；關著時是基準間隔。
 * @property intervalNanos 這一段公布的每刻間隔（奈秒）。
 * @property serverApplied 伺服器的套用 hook 收到這一段。
 * @property clientApplied 用戶端的套用 hook 收到這一段。
 * @property zeroProgress 兩邊都套用了這一段，但兩邊都沒有完成的刻（例如閘門很快又關上）。
 * @property serverFastArrivals 伺服器以這一段的快間隔排定而且閘門開著時抵達的刻數。
 * @property clientFastTicks 用戶端以這一段准入而且執行的快刻數。
 * @property truncated 用戶端被更新的序號截斷的快刻數。
 * @property serverCompleted 伺服器在這一段的合格刻中世界推進的刻數。
 * @property clientCompleted 用戶端在這一段的合格刻中世界推進的刻數。
 */
@Serializable
internal data class AutotestPlayLeaseSegment(
    val sequence: Long,
    val gateOpen: Boolean,
    val intervalNanos: Long,
    val serverApplied: Boolean,
    val clientApplied: Boolean,
    val zeroProgress: Boolean,
    val serverFastArrivals: Long,
    val clientFastTicks: Long,
    val truncated: Long,
    val serverCompleted: Long,
    val clientCompleted: Long,
)
