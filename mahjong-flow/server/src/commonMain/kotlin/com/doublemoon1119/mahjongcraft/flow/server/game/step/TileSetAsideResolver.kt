package com.doublemoon1119.mahjongcraft.flow.server.game.step

import com.doublemoon1119.mahjongcraft.flow.server.game.rulecall.RuleHookResultValidator
import com.doublemoon1119.mahjongcraft.flow.server.id.IdSource
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistry
import com.doublemoon1119.mahjongcraft.logic.table.PendingFollowUpDraw
import com.doublemoon1119.mahjongcraft.logic.table.PendingRobbingReaction
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import kotlin.uuid.Uuid

/**
 * 決定一次移出手牌動作的去向：開啟搶和視窗，或直接套用並補牌。
 *
 * 玩家自行宣告與摸牌後的自動處理共用這個判定。宣告的合法性由呼叫端先檢查。
 */
internal object TileSetAsideResolver {
    /** 一次移出手牌動作的去向。 */
    sealed interface Resolution {
        /** 這次要移出手牌的牌。 */
        val setAsideTile: IdentifiedTile

        /**
         * 其他玩家可以用移出的牌榮和，已開啟搶和視窗。動作暫緩套用。
         *
         * @property tableState 開啟搶和視窗後的權威桌況。
         * @property setAsideTile 這次要移出手牌的牌。
         * @property declaredState 牌已移出、尚未補牌的候選桌況，只供呈現使用。
         */
        data class RobbingWindowOpened(
            val tableState: TableState,
            override val setAsideTile: IdentifiedTile,
            val declaredState: TableState?,
        ) : Resolution

        /**
         * 沒有人可以搶，動作與補牌已套用。
         *
         * @property applied 套用與補牌的結果。
         * @property setAsideTile 這次移出手牌的牌。
         */
        data class Applied(
            val applied: SelfDeclarationApplier.Result.Applied,
            override val setAsideTile: IdentifiedTile,
        ) : Resolution

        /**
         * 規則拒絕補牌或回傳無法套用的結果。權威桌況不變。
         *
         * @property reasonId 完整 namespaced 原因 ID。
         * @property setAsideTile 這次要移出手牌的牌。
         */
        data class Rejected(
            val reasonId: String,
            override val setAsideTile: IdentifiedTile,
        ) : Resolution
    }

    /**
     * 判定並套用一次移出手牌動作。
     *
     * @param state 尚未套用這次動作的權威桌況。
     * @param playerId 執行動作的玩家。
     * @param action 移出手牌的擴充動作。
     * @param setAsideTile 規則指定要移出的牌。
     * @param module 對局採用的規則模組。
     * @param pendingFollowUpDraws 摸牌後自動處理還沒詢問過規則的牌與來源。開啟搶和視窗時保存在視窗中，放過後繼續詢問。
     * @param componentRegistry 正式組件定義與純效果來源。
     * @param ids 搶和視窗識別碼的來源。
     * @return 這次動作的去向。
     */
    fun resolve(
        state: TableState,
        playerId: Uuid,
        action: GameAction.Extension,
        setAsideTile: IdentifiedTile,
        module: MahjongRuleModule<*>,
        pendingFollowUpDraws: List<PendingFollowUpDraw> = emptyList(),
        componentRegistry: ComponentRegistry,
        ids: IdSource,
    ): Resolution {
        RuleHookResultValidator.requireHeldSetAsideTile(state, playerId, action, setAsideTile)
        val ronEligiblePlayerIds = RobbingEligibility.ronEligiblePlayerIds(
            tableState = state,
            declarerId = playerId,
            declaredAction = action,
            robbedTile = setAsideTile,
            module = module,
        )
        if (ronEligiblePlayerIds.isNotEmpty()) {
            return Resolution.RobbingWindowOpened(
                tableState = state.copy(
                    turnPhase = TurnPhase.AwaitingRobbingReaction(
                        reaction = PendingRobbingReaction(
                            declarerId = playerId,
                            declaredAction = action,
                            robbedTile = setAsideTile,
                            eligiblePlayerIds = ronEligiblePlayerIds,
                            id = ids.next(),
                            pendingFollowUpDraws = pendingFollowUpDraws,
                        ),
                    ),
                    publicTileEvidenceIds = state.publicTileEvidenceIds + setAsideTile.id,
                ),
                setAsideTile = setAsideTile,
                declaredState = SelfDeclarationApplier.declaredState(state, playerId, action, setAsideTile, module, componentRegistry, ids),
            )
        }
        return when (val applied = SelfDeclarationApplier.applyTileSetAside(state, playerId, action, module, componentRegistry = componentRegistry)) {
            is SelfDeclarationApplier.Result.Applied -> Resolution.Applied(applied, setAsideTile)
            is SelfDeclarationApplier.Result.Rejected -> Resolution.Rejected(applied.reasonId, setAsideTile)
        }
    }
}
