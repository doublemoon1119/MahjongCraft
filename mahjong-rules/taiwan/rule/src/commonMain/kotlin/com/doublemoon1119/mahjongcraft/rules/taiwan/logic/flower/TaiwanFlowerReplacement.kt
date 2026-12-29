package com.doublemoon1119.mahjongcraft.rules.taiwan.logic.flower

import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.drawFromReservedWall
import com.doublemoon1119.mahjongcraft.logic.table.drawReplacementTile
import com.doublemoon1119.mahjongcraft.logic.table.layout.policy.PhysicalWallLayoutTransitionContext
import com.doublemoon1119.mahjongcraft.logic.table.layout.policy.PhysicalWallLayoutTransitionDecision
import com.doublemoon1119.mahjongcraft.logic.table.revealTileToArea
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanPlayerTileAreaIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.layout.TaiwanPhysicalWallLayoutPolicy
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.tile.TaiwanTileTypes
import kotlin.uuid.Uuid

/** 台灣麻將公開花牌與從保留區補牌的純狀態操作。 */
object TaiwanFlowerReplacement {
    /**
     * 一次只取得補牌、不再公開花牌的結果。
     *
     * @property tableState 補牌已加入指定玩家手牌的桌況。
     * @property replacementTile 本次從保留區取得的補牌。
     */
    data class Supplemented(
        val tableState: TableState,
        val replacementTile: IdentifiedTile,
    )

    /**
     * 公開指定玩家持有的花牌，但尚不補牌。
     *
     * @param tableState 公開前的桌況。
     * @param playerId 持有花牌的玩家。
     * @param flower 要公開的花牌。
     * @return 更新後桌況。牌不在該玩家手中或不是花牌時為 null。
     */
    @Suppress("DEPRECATION") // 台灣麻將在 0.5.0 改用 FlowerTiles 之前仍使用這些花牌。
    fun reveal(
        tableState: TableState,
        playerId: Uuid,
        flower: IdentifiedTile,
    ): TableState? {
        if (!TaiwanTileTypes.isFlower(flower.tile)) return null
        return tableState.revealTileToArea(playerId, flower, TaiwanPlayerTileAreaIds.FLOWERS, TAIWAN_REVEAL_FLOWER_ACTION)
    }

    /**
     * 從保留區缺口側補一張牌，活牌尾端同時補入保留區。
     *
     * @param tableState 補牌前的桌況。
     * @param playerId 接收補牌的玩家。
     * @param replacementsRemaining 包含本次在內，這位玩家本輪尚待補入的張數。
     * @return 補牌結果。已無合法補牌或玩家不存在時為 null。
     */
    fun supplement(
        tableState: TableState,
        playerId: Uuid,
        replacementsRemaining: Int,
    ): Supplemented? {
        require(replacementsRemaining > 0) { "Remaining replacement count must be positive" }
        val supplement = drawFromReservedWall(tableState) ?: return null
        if (tableState.players.none { it.id == playerId }) return null
        val replacement = supplement.drawnTiles.single()
        var result = tableState.drawReplacementTile(
            playerId = playerId,
            tile = replacement,
            tileWall = supplement.tileWall,
            reservedWallTiles = supplement.reservedWallTiles,
        ).tableState
        val currentLayout = tableState.physicalWallLayout
        if (currentLayout != null) {
            val config = tableState.config as? TaiwanRuleConfig
                ?: error("Taiwan flower replacement requires Taiwan rule config")
            val decision = TaiwanPhysicalWallLayoutPolicy(config).resolveSupplementalTransition(
                context = PhysicalWallLayoutTransitionContext(
                    tableStateBeforeAction = tableState,
                    tableStateAfterAction = result.copy(physicalWallLayout = null),
                    currentLayout = currentLayout,
                    actorPlayerId = playerId,
                    action = TAIWAN_REVEAL_FLOWER_ACTION,
                ),
                drawNumber = TaiwanPhysicalWallLayoutPolicy.completedSupplementalDrawCount(result) - replacementsRemaining + 1,
            )
            result = when (decision) {
                is PhysicalWallLayoutTransitionDecision.Completed -> result.copy(physicalWallLayout = decision.layout)
                is PhysicalWallLayoutTransitionDecision.Rejected -> error(
                    "Taiwan reserved wall layout rejected flower replacement: ${decision.reasonId}",
                )
                PhysicalWallLayoutTransitionDecision.Unchanged -> error(
                    "Taiwan reserved wall layout did not apply flower replacement",
                )
            }
        }
        return Supplemented(result, replacement)
    }
}
