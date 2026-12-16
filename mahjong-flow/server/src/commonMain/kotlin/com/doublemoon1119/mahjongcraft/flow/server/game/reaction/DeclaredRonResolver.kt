package com.doublemoon1119.mahjongcraft.flow.server.game.reaction

import com.doublemoon1119.mahjongcraft.flow.server.game.rulecall.RuleHookResultValidator
import com.doublemoon1119.mahjongcraft.logic.base.ExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.logic.config.MultiRonPolicy
import com.doublemoon1119.mahjongcraft.logic.config.RonResolution
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import kotlin.uuid.Uuid

/**
 * 依實際宣告榮和的玩家套用一炮多響設定。捨牌、搶槓與搶移出手牌的反應視窗共用。
 *
 * 開窗時每位能和的玩家都拿到榮和選項，選擇不和的玩家不算進人數。視窗結束時依宣告人數查 [MultiRonPolicy]：
 *
 * - 一人宣告：直接由他和牌。
 * - 兩人宣告：查 [MultiRonPolicy.doubleRonResolution]。
 * - 三人以上宣告：查 [MultiRonPolicy.tripleRonResolution]。
 */
internal object DeclaredRonResolver {
    /** 宣告榮和後的結果。 */
    sealed interface Decision {
        /**
         * 由這些玩家和牌。
         *
         * @property winnerIds 和牌的玩家，至少一人。
         */
        data class Win(val winnerIds: Set<Uuid>) : Decision

        /**
         * 依設定改為途中流局，沒有人和牌。
         *
         * @property reason 規則模組提供的流局原因。
         */
        data class AbortiveDraw(val reason: ExhaustiveDrawReason) : Decision
    }

    /**
     * 判定宣告榮和的結果。
     *
     * @param state 反應視窗結束時的桌況，用於判斷座次。
     * @param module 對局採用的規則模組。
     * @param sourcePlayerId 打出或宣告被和那張牌的玩家。頭跳從他的下家開始找。
     * @param declaredPlayerIds 宣告榮和的玩家，至少一人。
     * @return 和牌的玩家或途中流局。
     */
    fun resolve(
        state: TableState,
        module: MahjongRuleModule<*>,
        sourcePlayerId: Uuid,
        declaredPlayerIds: Set<Uuid>,
    ): Decision {
        require(declaredPlayerIds.isNotEmpty()) { "At least one player must declare ron" }
        val resolution = when (declaredPlayerIds.size) {
            1 -> return Decision.Win(declaredPlayerIds)
            2 -> state.config.multiRonPolicy.doubleRonResolution
            else -> state.config.multiRonPolicy.tripleRonResolution
        }
        return when (resolution) {
            RonResolution.ALL_WINNERS -> Decision.Win(declaredPlayerIds)
            RonResolution.NEAREST_WINNER -> Decision.Win(setOf(state.nearestPlayerInTurnOrder(sourcePlayerId, declaredPlayerIds)))
            RonResolution.ABORTIVE_DRAW -> Decision.AbortiveDraw(
                reason = RuleHookResultValidator.requireMultiRonAbortiveDrawReason(module, declaredPlayerIds.size),
            )
        }
    }
}
