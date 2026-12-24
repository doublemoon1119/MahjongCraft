package com.doublemoon1119.mahjongcraft.flow.common.game.model

import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.applyTo
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInPlayerComponents
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.WinnerHand
import com.doublemoon1119.mahjongcraft.logic.table.WinnerHandAudience
import com.doublemoon1119.mahjongcraft.logic.table.WinnerHandPose
import kotlin.uuid.Uuid
/** 一次胡牌即時結算完成後，本局後續應採取的權威決策。 */
sealed interface WinRoundDirective {
    /** 結束本局，維持既有日麻／台麻流程（進莊/連莊判定照舊）。 */
    data object EndRound : WinRoundDirective

    /**
     * 將 [newlyFinishedPlayerIds] 標記為本局已完成，回合交給 [nextPlayerId] 繼續，本局不結束。
     *
     * @property newlyFinishedPlayerIds 這次新標記為已完成的玩家。必須屬於這場對局且尚未列在
     * [TableState.finishedPlayerIds]，見 [applyTo]。
     * @property nextPlayerId 套用後應輪到的玩家。必須仍是 active（不在套用後的 finished 集合內）。
     * @property settlementDetail 這次胡牌結算要提供的資訊範圍。
     * @property revealsWinnerHands 胡牌當下是否倒下贏家的手牌。自摸、榮和與搶槓都依此。規則選擇直接成立的和牌由該規則選擇
     *   自己決定（[RuleDecisionWinOutcome.revealsWinnerHands]），不看這一項。不倒下時也不播放大牌展示，以免從番種名稱推測出
     *   贏家還在用的手牌。
     * @property winnerHand 胡牌演出之後贏家手牌的擺法與公開範圍，套用時記在每位贏家身上（[BuiltInPlayerComponents.WINNER_HAND]）。
     */
    data class ContinueRound(
        val newlyFinishedPlayerIds: Set<Uuid>,
        val nextPlayerId: Uuid,
        val settlementDetail: ContinuingWinSettlementDetail,
        val revealsWinnerHands: Boolean = true,
        val winnerHand: WinnerHand = WinnerHand(WinnerHandPose.CONCEALED, WinnerHandAudience.EVERYONE),
    ) : WinRoundDirective
}
