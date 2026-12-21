package com.doublemoon1119.mahjongcraft.storage.history.sqlite

/**
 * 一場待寫事件的序號彙總，不包含 payload。
 *
 * @property count 事件數。
 * @property first 最小序號。
 * @property last 最大序號。
 */
internal data class PendingSequenceSummary(val count: Long, val first: Long, val last: Long) {
    /** 序號是否正好是從 1 起連續的 1..[last]。 */
    val contiguousFromStart: Boolean get() = first == 1L && count == last
}

/**
 * 封存時由完整權威事件建立、與 Replay 一起提交的對局摘要。
 *
 * @property matchId 對局 ID。
 * @property tableId 牌桌 ID。
 * @property ruleId 開局規則模組 ID。
 * @property dimensionId 可證實的牌桌維度。位置登記已不存在時為 null。
 * @property startedAtEpochMillis 開局時間。
 * @property endedAtEpochMillis 終局時間。
 * @property participants 開局座位、玩家 ID 與 AI 策略 key。
 * @property rounds 各局起訖時間。
 * @property replayPayload 已完成並驗證的精簡 Replay JSON。
 * @property participantResults 可取得的最終分數與名次。無法取得時保持空集合。
 */
internal data class HistoryArchiveRecord(
    val matchId: String,
    val tableId: String,
    val ruleId: String,
    val dimensionId: String?,
    val startedAtEpochMillis: Long,
    val endedAtEpochMillis: Long,
    val participants: List<HistoryParticipantRecord>,
    val rounds: List<HistoryRoundRecord>,
    val replayPayload: String,
    val participantResults: List<HistoryParticipantResultRecord> = emptyList(),
)

/**
 * 單一參與者的封存結果投影。
 *
 * @property seatIndex 參與者的開局座位。
 * @property finalScore 最終分數。規則未提供時為 null。
 * @property finalRank 最終名次。無法依規則比較時為 null。
 */
internal data class HistoryParticipantResultRecord(
    val seatIndex: Int,
    val finalScore: Int?,
    val finalRank: Int?,
)

/**
 * 對局開始時的參與者摘要。
 *
 * @property seatIndex 開局座位。
 * @property playerId 玩家 ID。
 * @property aiStrategyId AI 策略 key。真人玩家為 null。
 * @property characterAppearance 當場固定的角色保存描述。沒有角色時為 null。
 */
internal data class HistoryParticipantRecord(
    val seatIndex: Int,
    val playerId: String,
    val aiStrategyId: String?,
    val characterAppearance: String? = null,
)

/**
 * 每局的起訖時間摘要。
 *
 * @property roundNumber 整場實際開局的連續序號，從 1 開始。連莊亦各占一個序號，不等同規則局號。
 * @property startedAtEpochMillis 開局時間。
 * @property endedAtEpochMillis 結束時間。未正常結束時為 null。
 */
internal data class HistoryRoundRecord(val roundNumber: Int, val startedAtEpochMillis: Long, val endedAtEpochMillis: Long?)

/** 以保留的事件重建損壞牌譜的結果。 */
internal enum class ReplayRepairOutcome {
    /** 牌譜已換成重建的內容，事件已移除。 */
    REPAIRED,

    /** 牌譜或事件在檢查之後有變動，或場次已清理、已停止記錄或有缺口，沒有修改任何內容。 */
    CHANGED,

    /** 已保存的對局摘要不存在，或與事件推出的摘要不同，沒有修改任何內容。 */
    SUMMARY_DIFFERS,
}

/** 受大小限制的 Replay 讀取結果。 */
sealed interface HistoryReplayPayloadRead {
    /** 查無已完成 Replay。 */
    data object Missing : HistoryReplayPayloadRead

    /** Replay 的存放大小或解壓後大小超過允許上限。 */
    data object TooLarge : HistoryReplayPayloadRead

    /**
     * 存放內容無法還原成文字：不是完整的 gzip 資料、CRC 不符，或解壓後不是有效 UTF-8。
     *
     * @property cause 還原失敗的原因，只供診斷記錄。
     */
    data class Unreadable(val cause: Exception) : HistoryReplayPayloadRead

    /**
     * 存放版本不是這個版本的程式讀得懂的版本，例如較新的 MahjongCraft 寫出的牌譜。資料列保留不動。
     *
     * @property formatVersion 資料列記錄的存放版本。
     */
    data class Unsupported(val formatVersion: Int) : HistoryReplayPayloadRead

    /**
     * 已解壓且尚未解析的 Replay JSON。
     *
     * @property payload 通過大小限制的 Replay JSON 文字。
     */
    data class Found(val payload: String) : HistoryReplayPayloadRead
}

/**
 * 權威狀態移除對局時寫入的終端摘要，不以載入時缺少對局推測中止。
 *
 * @property matchId 已結束對局的穩定識別碼。
 * @property tableId 原本所屬牌桌的識別碼。
 * @property endedAtEpochMillis 權威移除交易的 UTC 毫秒時間。
 * @property completed 移除時整場是否已正常結束。不單獨證明 Replay 完整。
 */
internal data class HistoryTerminalRecord(
    val matchId: String,
    val tableId: String,
    val endedAtEpochMillis: Long,
    val completed: Boolean,
)

/**
 * 讀取時接受的單一角色外觀最大位元組數；超過時視為沒有外觀，不載入。
 *
 * 外觀文字由承載平台編碼，這個上限必須容納平台允許的最長外觀，例如 Minecraft 的角色快照最多 131,072 個字元，
 * 以 UTF-8 計最多 393,216 位元組。
 */
const val MAX_CHARACTER_APPEARANCE_BYTES: Int = 393_216
