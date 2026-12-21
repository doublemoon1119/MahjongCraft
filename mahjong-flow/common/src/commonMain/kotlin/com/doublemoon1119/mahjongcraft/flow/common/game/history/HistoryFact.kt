package com.doublemoon1119.mahjongcraft.flow.common.game.history

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.model.TileReplacementRound
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundDirective
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.OpeningDiceRoll
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionSummary
import com.doublemoon1119.mahjongcraft.logic.table.RoundTotal
import com.doublemoon1119.mahjongcraft.logic.table.SettlementPaymentReason
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import kotlin.uuid.Uuid

/** 一場對局中已提交的權威事實。不包含被拒絕的命令、通知或呈現事件。 */
sealed interface HistoryFact {
    /**
     * 保存完整開局桌況與流程設定，供後續事件解讀牌 UUID。
     *
     * @property tableState 開局時含完整牌牆與座位的伺服器桌況。
     * @property flowConfig 此場對局採用的流程設定。
     * @property aiPlayerStrategyKeys 開局時由 AI 操控的玩家 Uuid 對應到其 AI 策略 key，見 `Game.aiPlayerStrategyKeys`。
     */
    data class MatchStarted(
        val tableState: TableState,
        val flowConfig: GameFlowConfig,
        val aiPlayerStrategyKeys: Map<Uuid, String>,
    ) : HistoryFact

    /**
     * 保存換局後的新牌牆及起始桌況。
     *
     * @property tableState 新局開始時的完整伺服器桌況。
     */
    data class RoundStarted(val tableState: TableState) : HistoryFact

    /**
     * 開局程序完成的一輪擲骰結果。
     *
     * @property roll 本輪的順序、實際擲骰者與逐顆點數。
     */
    data class DiceRolled(val roll: OpeningDiceRoll) : HistoryFact

    /**
     * 建立一個規則提供的規則選擇步驟。
     *
     * @property timing 這個選擇視窗開啟的時間點。
     * @property stepId 規則提供的穩定步驟 ID。
     * @property stepIndex 此局內的步驟順序。
     */
    data class RuleDecisionStarted(
        val timing: RuleDecisionTiming,
        val stepId: String,
        val stepIndex: Int,
    ) : HistoryFact

    /**
     * 玩家提交規則選擇資料。桌況變化由同筆交易的結果事實保存。
     *
     * @property timing 這個選擇視窗開啟的時間點。
     * @property stepId 被提交的步驟 ID。
     * @property stepIndex 此局內的步驟順序。
     * @property submission 已接受的玩家選擇。
     * @property nextStepId 步驟完成後接續的步驟 ID。沒有後續步驟時為 null。
     * @property passed 玩家選的是否為步驟中代表跳過的選項，例如放棄特殊和牌。
     */
    data class RuleDecisionSubmitted(
        val timing: RuleDecisionTiming,
        val stepId: String,
        val stepIndex: Int,
        val submission: RuleDecisionSubmission,
        val nextStepId: String?,
        val passed: Boolean,
    ) : HistoryFact

    /**
     * 規則自動完成一個不需玩家輸入的規則選擇步驟。
     *
     * @property timing 這個選擇視窗開啟的時間點。
     * @property stepId 已完成的步驟 ID。
     * @property stepIndex 此局內的步驟順序。
     * @property nextStepId 接續的步驟 ID。選擇流程結束時為 null。
     */
    data class RuleDecisionAutomaticallyResolved(
        val timing: RuleDecisionTiming,
        val stepId: String,
        val stepIndex: Int,
        val nextStepId: String?,
    ) : HistoryFact

    /**
     * 規則選擇流程中完成的一輪公開換牌，例如補花時這一輪各玩家移出的花牌。補到的牌不公開，不記錄。
     *
     * @property timing 換牌所屬規則選擇視窗開啟的時間點。
     * @property round 這一輪的換牌結果。
     */
    data class TileReplacementRoundResolved(
        val timing: RuleDecisionTiming,
        val round: TileReplacementRound,
    ) : HistoryFact

    /**
     * 已接受的動作及其提交後結果。反應視窗的最終裁定另由 [ReactionResolved] 保存。
     *
     * @property action 已通過規則驗證的動作。
     * @property result 動作所在交易提交後的權威結果。
     */
    data class ActionAccepted(val action: GameAction, val result: HistoryActionResult) : HistoryFact

    /**
     * 動作成立當下的點數收付。執行動作的玩家記在事件的 actor。
     *
     * @property action 觸發收付的動作。
     * @property reasonId 收付原因的完整 namespaced ID。
     * @property scoreDeltas 各玩家的點數增減。
     * @property potDeposit 放進規則點數池的點數，正數為放入、負數為取出。
     */
    data class ActionScored(
        val action: GameAction,
        val reasonId: String,
        val scoreDeltas: Map<Uuid, Int>,
        val potDeposit: Int,
    ) : HistoryFact

    /**
     * 多人反應收斂後實際套用的結果。不等同於單一玩家提交的反應。
     *
     * @property resolvedAction 得標或胡牌的動作。全員過牌時為 null。
     * @property actorPlayerId 得標玩家。沒有單一得標者時為 null。
     */
    data class ReactionResolved(
        val resolvedAction: GameAction?,
        val actorPlayerId: Uuid?,
    ) : HistoryFact

    /**
     * 一局完成後的結算事實。
     *
     * @property summary 結算原因、受益者及已結算分數的權威摘要。
     */
    data class RoundCompleted(
        val summary: RoundCompletionSummary,
    ) : HistoryFact

    /**
     * 本局有多筆結算時，結束本局的那筆寫入算出的整局合計，與當下顯示的合計相同。
     *
     * @property outcomeId 結束本局的結果 ID。
     * @property total 整局合計。
     */
    data class RoundTotalSettled(
        val outcomeId: String,
        val total: RoundTotal,
    ) : HistoryFact

    /**
     * 胡牌結算交易內保存的規則詳情。本局稍後是否繼續不影響此事實。
     *
     * @property outcomeId 胡牌結算原因識別碼。
     * @property winDetails 各贏家的已解析公開詳情。
     * @property responsiblePlayerIds 放銃或其他責任玩家 UUID。自摸時為空清單。
     * @property winningTileId 這次胡牌的和牌張，不論是否攤牌都記下。一炮多響的贏家共用同一張。沒有和牌張時為 null。
     * @property paymentReasonsByPlayerId 需要逐項說明的玩家這次因各原因收付的分數，原因依結算順序排列，例如和牌、本場與供託。
     *   只有和牌一項的玩家不列出。
     */
    data class WinSettled(
        val outcomeId: String,
        val winDetails: List<HistoryWinDetails>,
        val responsiblePlayerIds: List<Uuid> = emptyList(),
        val winningTileId: Uuid? = null,
        val paymentReasonsByPlayerId: Map<Uuid, List<SettlementPaymentReason>> = emptyMap(),
    ) : HistoryFact

    /**
     * 整場結束時的原因、最終分數與名次。
     *
     * 名次在終局當下由規則算出並記下，之後的畫面與封存都使用這份結果，不因規則日後更新而改變。
     *
     * @property reasonId 完整的終局原因 ID。
     * @property finalScoresByPlayerId 以玩家 UUID 索引的最終分數。
     * @property finalRanksByPlayerId 以玩家 UUID 索引的最終名次，從 1 開始。
     */
    data class MatchCompleted(
        val reasonId: String,
        val finalScoresByPlayerId: Map<Uuid, Int>,
        val finalRanksByPlayerId: Map<Uuid, Int>,
    ) : HistoryFact

    /**
     * 尚未正常結束的對局被移除時提交的終止事實。不代表完成結算或可封存的完整對局。
     *
     * @property reasonId 呼叫端定義的終止原因 ID。流程層僅原樣轉交，不解釋原因內容。
     */
    data class MatchAborted(val reasonId: String) : HistoryFact

    /**
     * 胡牌結算後，規則決定本局繼續或結束的權威結果。
     *
     * @property directive 本局後續的規則決策。
     * @property revealsWinnerHands 這次胡牌是否倒下贏家的手牌，與當下的胡牌演出相同。規則選擇直接成立的和牌照該規則選擇的決定，
     *   其他和牌在本局繼續時照 [directive]，本局結束時一律倒牌。
     */
    data class WinContinuationResolved(
        val directive: WinRoundDirective,
        val revealsWinnerHands: Boolean,
    ) : HistoryFact

    /**
     * 其他規則中立的後續效果。桌況變化由同筆交易的結果事實保存。
     *
     * @property reasonId 識別這次規則效果的穩定 ID。
     * @property roundCompletion 效果直接完成本局時的結算摘要。否則為 null。
     * @property winDetails 效果產生的胡牌公開詳情。沒有可保存詳情時為空清單。
     */
    data class RuleEffectResolved(
        val reasonId: String,
        val roundCompletion: RoundCompletionSummary?,
        val winDetails: List<HistoryWinDetails> = emptyList(),
    ) : HistoryFact

    /**
     * 同一權威交易中所有語意事實後的唯一桌況結果。
     *
     * @property result 可重建的差異，或標示原因的完整檢查點。
     */
    data class TableChanged(
        val result: HistoryTableResult,
    ) : HistoryFact

    /**
     * 同一權威交易提交後，呈現結果有變化的牌。開局交易列出本局所有牌。
     *
     * @property presentations 依牌張識別碼索引的呈現結果。
     */
    data class TilePresentationChanged(
        val presentations: Map<Uuid, HistoryTilePresentation>,
    ) : HistoryFact

    /**
     * 同一權威交易中，呈現端依序經過的桌面，例如換牌時先放進走道、交給其他玩家、再收進手牌。
     *
     * - 只在交易分成兩段以上呈現，或最後一段與交易後桌況不同時記錄。
     * - 交易後的桌況照舊由 [TableChanged] 保存，跳步、搜尋與分數不依賴這筆事實。
     * - 開局交易不記錄。
     *
     * @property frames 依呈現順序排列的段落。
     */
    data class TableStepsPresented(
        val frames: List<HistoryStepFrame>,
    ) : HistoryFact

    /** 已結束的 Game 被移出權威狀態並返回 Room。 */
    data object ReturnedToRoom : HistoryFact
}
