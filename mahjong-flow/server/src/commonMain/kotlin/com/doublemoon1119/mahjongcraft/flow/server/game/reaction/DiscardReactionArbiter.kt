package com.doublemoon1119.mahjongcraft.flow.server.game.reaction

import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import kotlin.uuid.Uuid

/**
 * 從依優先順序排好的捨牌反應中，決定由榮和還是其他鳴牌成立。
 *
 * - 排在最前面的不是榮和時，由那一位鳴牌。
 * - 排在最前面的是榮和時，先依宣告榮和的玩家套用一炮多響設定，見 [DeclaredRonResolver]。
 * - 設定只讓部分宣告者和牌時（例如頭跳），以實際和牌者中排序最前的一位和排序最前的其他鳴牌比較，
 *   被排除的榮和宣告不影響結果。其他鳴牌排在前面時，由那一位鳴牌，沒有人和牌。
 */
internal object DiscardReactionArbiter {
    /** 捨牌反應的裁定結果。 */
    sealed interface Result {
        /**
         * 由榮和決定，可能是和牌或途中流局。
         *
         * @property decision 一炮多響設定套用後的結果。
         */
        data class Ron(val decision: DeclaredRonResolver.Decision) : Result

        /**
         * 由這位玩家的鳴牌成立。
         *
         * @property playerId 鳴牌的玩家。
         */
        data class Claim(val playerId: Uuid) : Result

        /** 所有人都過牌。 */
        data object None : Result
    }

    /**
     * 裁定捨牌反應。
     *
     * @param state 反應視窗結束時的桌況，用於判斷座次。
     * @param module 對局採用的規則模組。
     * @param sourcePlayerId 打出這張牌的玩家。
     * @param rankedResponderIds 過牌以外的回應者，依反應的優先順序排列。
     * @param ronDeclarerIds 其中宣告榮和的玩家。
     * @return 成立的榮和、鳴牌，或沒有。
     */
    fun arbitrate(
        state: TableState,
        module: MahjongRuleModule<*>,
        sourcePlayerId: Uuid,
        rankedResponderIds: List<Uuid>,
        ronDeclarerIds: Set<Uuid>,
    ): Result {
        val top = rankedResponderIds.firstOrNull() ?: return Result.None
        if (top !in ronDeclarerIds) return Result.Claim(top)
        val decision = DeclaredRonResolver.resolve(state, module, sourcePlayerId, ronDeclarerIds)
        val firstClaim = rankedResponderIds.firstOrNull { it !in ronDeclarerIds }
        if (decision is DeclaredRonResolver.Decision.Win && firstClaim != null) {
            val winnerRank = rankedResponderIds.indexOfFirst { it in decision.winnerIds }
            if (rankedResponderIds.indexOf(firstClaim) < winnerRank) return Result.Claim(firstClaim)
        }
        return Result.Ron(decision)
    }
}
