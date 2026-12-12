package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

/**
 * 一段報告自己產生的每場證據，供比對兩輪執行。只記這一段的紀錄，不從前一段帶過來。
 *
 * 場次紀錄以完整規則識別碼與從 0 起算的場次序號標示，`matchId` 只在同一輪內有意義。窗口以窗口識別碼標示，抵達紀錄以該識別碼
 * 連結所屬窗口。
 *
 * @property schema 這個格式的版本，目前為 [SCHEMA]。
 * @property outcomes 各場的終局。
 * @property aiSegments 各場在一段期間內有結果的 AI 決策次數。
 * @property windows 觀察「抵達的快刻」的等待。
 * @property arrivals 各場在一段等待中的「抵達的快刻」。
 * @property replays 各場封存的牌譜指紋。
 */
@Serializable
internal data class AutotestReportEvidence(
    val schema: Int,
    val outcomes: List<AutotestOutcomeEvidence>,
    val aiSegments: List<AutotestAiSegmentEvidence>,
    val windows: List<AutotestWindowEvidence>,
    val arrivals: List<AutotestArrivalEvidence>,
    val replays: List<AutotestReplayEvidence>,
) {
    companion object {
        /** 目前的格式版本。 */
        const val SCHEMA: Int = 1
    }
}

/**
 * 一場的終局。
 *
 * @property rule 規則識別碼。
 * @property ordinal 這張牌桌的第幾場，從 0 起算。
 * @property matchId 場次識別碼。
 * @property step 記下終局的步驟。
 * @property completion 完成方式，例如 `COMPLETED`、`ABORTED`。
 * @property reason 含命名空間的終局原因識別碼。
 * @property round 終局前最後一局的局數。結束事件沒有局況時為 null。
 * @property scores 依開局座位順序（[seatOrderedScores]）排列的最終分數。座位與名次清單的玩家不完全相同、或有重複時為 null。
 */
@Serializable
internal data class AutotestOutcomeEvidence(
    val rule: String,
    val ordinal: Int,
    val matchId: String,
    val step: String,
    val completion: String,
    val reason: String,
    val round: Int?,
    val scores: List<Int>?,
)

/**
 * 一場在一段期間內有結果的 AI 決策次數。期間內沒有任何決策時各項都是 0。
 *
 * @property rule 規則識別碼。
 * @property ordinal 這張牌桌的第幾場，從 0 起算。
 * @property matchId 場次識別碼。
 * @property step 這段期間所屬的步驟。
 * @property segment 這段期間是整場，還是關服重開前後的哪一段。
 * @property decided 策略算出結果的次數。
 * @property timedOut 等待逾時而改用固定命令的次數。
 * @property previousStillRunning 先前的策略呼叫仍未結束而改用固定命令的次數。
 * @property strategyFailed 策略失敗而改用固定命令的次數。
 */
@Serializable
internal data class AutotestAiSegmentEvidence(
    val rule: String,
    val ordinal: Int,
    val matchId: String,
    val step: String,
    val segment: AutotestAiSegment,
    val decided: Long,
    val timedOut: Long,
    val previousStillRunning: Long,
    val strategyFailed: Long,
)

/** AI 決策次數涵蓋的期間。 */
@Serializable
internal enum class AutotestAiSegment {
    /** 整場都在同一段執行，於那一段關服時結算。 */
    @SerialName("whole")
    WHOLE,

    /** 開局後到第一段關服前回報的決策結果，於第一段關服時結算。 */
    @SerialName("before-restart")
    BEFORE_RESTART,

    /** 第二段開服後回報的決策結果，於第二段關服時結算。 */
    @SerialName("after-restart")
    AFTER_RESTART,
}

/**
 * 一段觀察「抵達的快刻」的等待。
 *
 * @property windowId 這段等待的識別碼，在同一段報告內唯一。
 * @property step 開始等待的步驟。
 * @property mode 這段等待要求的刻模式。
 * @property state 等待的一方結束觀察，還是關服時中斷。
 * @property closeReason 結束觀察時其餘場次的關閉原因。
 * @property loopSamples 有場次在觀察中時收到的主迴圈通知數，只供診斷。
 * @property restore 加速結束後是否確認回到原速。
 */
@Serializable
internal data class AutotestWindowEvidence(
    val windowId: String,
    val step: String,
    val mode: AutotestTickMode,
    val state: AutotestWindowState,
    val closeReason: String,
    val loopSamples: Long,
    val restore: AutotestRestoreState,
)

/** 一段等待如何結束觀察。 */
@Serializable
internal enum class AutotestWindowState {
    /** 等待的一方結束觀察，包括等待失敗或被取消。 */
    @SerialName("completed")
    COMPLETED,

    /** 關服時仍在觀察，由關服中斷。 */
    @SerialName("interrupted")
    INTERRUPTED,
}

/** 一段等待結束後回到原速的確認。 */
@Serializable
internal enum class AutotestRestoreState {
    /** 加速的控制器改回原速成功，之後主迴圈以原速排程。 */
    @SerialName("sampled")
    SAMPLED,

    /** 等待因關服中斷。 */
    @SerialName("shutdown")
    SHUTDOWN,

    /** 要求加速，但沒有確認回到原速，例如加速沒有開始、改回失敗或關服前沒有原速排程的一輪。 */
    @SerialName("unconfirmed")
    UNCONFIRMED,

    /** 沒有要求加速。 */
    @SerialName("none")
    NONE,
    ;

    companion object {
        /**
         * 判定一段等待的確認結果。
         *
         * @param mode 這段等待要求的刻模式。
         * @param state 等待如何結束觀察。
         * @param controllerRestored 這段等待的加速控制器改回原速是否成功。
         * @param sampledNormal 控制器要求改回原速之後，主迴圈是否以原速排程過一輪。
         * @return 確認結果。
         */
        fun of(mode: AutotestTickMode, state: AutotestWindowState, controllerRestored: Boolean, sampledNormal: Boolean): AutotestRestoreState = when {
            mode != AutotestTickMode.ACCELERATED -> NONE
            state == AutotestWindowState.INTERRUPTED -> SHUTDOWN
            controllerRestored && sampledNormal -> SAMPLED
            else -> UNCONFIRMED
        }
    }
}

/**
 * 一場在一段等待中的「抵達的快刻」。
 *
 * @property rule 規則識別碼。
 * @property ordinal 這張牌桌的第幾場，從 0 起算。
 * @property matchId 場次識別碼。
 * @property windowId 所屬等待的識別碼。
 * @property samplesWhileOpen 這一場在觀察中時收到的主迴圈通知數。
 * @property fastArrivals 這一場在觀察中時，以加速刻速排程、而且在原速期限之前抵達並推進的刻數。
 * @property closeReason 這一場結束觀察的原因。
 */
@Serializable
internal data class AutotestArrivalEvidence(
    val rule: String,
    val ordinal: Int,
    val matchId: String,
    val windowId: String,
    val samplesWhileOpen: Long,
    val fastArrivals: Long,
    val closeReason: String,
)

/**
 * 一場封存的牌譜整理後的指紋。
 *
 * @property rule 規則識別碼。
 * @property ordinal 這張牌桌的第幾場，從 0 起算。
 * @property matchId 場次識別碼。
 * @property step 記下指紋的步驟。
 * @property normalization 整理格式的版本。
 * @property transactionCount 交易數。
 * @property sha256 整理後內容的 SHA-256。
 * @property file 整理後的檔案在報告資料夾內的相對路徑。
 */
@Serializable
internal data class AutotestReplayEvidence(
    val rule: String,
    val ordinal: Int,
    val matchId: String,
    val step: String,
    val normalization: Int,
    val transactionCount: Int,
    val sha256: String,
    val file: String,
)

/**
 * 依開局座位順序排列最終分數。
 *
 * @param seats 各玩家的開局座位順位與玩家，順序不拘。
 * @param scores 名次清單中各玩家的最終分數，順序不拘。
 * @return 依座位順位排列的分數。座位順位或玩家重複、名次清單有重複的玩家、或兩邊的玩家不完全相同時為 null。
 */
internal fun seatOrderedScores(seats: List<Pair<Int, Uuid>>, scores: List<Pair<Uuid, Int>>): List<Int>? {
    val players = seats.map { it.second }
    val scored = scores.map { it.first }
    val distinct = seats.map { it.first }.toSet().size == seats.size && players.toSet().size == seats.size && scored.toSet().size == scores.size
    if (!distinct || players.toSet() != scored.toSet()) return null
    val byPlayer = scores.toMap()
    return seats.sortedBy { it.first }.map { (_, player) -> byPlayer.getValue(player) }
}
