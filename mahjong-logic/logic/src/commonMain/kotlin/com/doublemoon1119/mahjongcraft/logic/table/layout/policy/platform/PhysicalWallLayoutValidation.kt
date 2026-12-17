package com.doublemoon1119.mahjongcraft.logic.table.layout.policy.platform

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.logic.id.NamespacedId
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.layout.InitialPhysicalWallLayoutContext
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallLayoutResult
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPhysicalLayout
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPlacement
import com.doublemoon1119.mahjongcraft.logic.table.layout.internal.PhysicalWallLayoutReasonIds
import com.doublemoon1119.mahjongcraft.logic.table.layout.policy.InitialPhysicalWallLayoutDecision
import com.doublemoon1119.mahjongcraft.logic.table.layout.policy.PhysicalWallLayoutPolicy
import com.doublemoon1119.mahjongcraft.logic.table.layout.policy.PhysicalWallLayoutTransitionContext
import com.doublemoon1119.mahjongcraft.logic.table.layout.policy.PhysicalWallLayoutTransitionDecision
import kotlin.uuid.Uuid

/**
 * 保持 [TileWallLayoutResult.structure] 基本格位、不建立特殊分界或移位的預設 policy。
 *
 * 動作後只移除已離開牌牆的牌，不自行移動仍留在牌牆中的牌。
 */
@MahjongCraftPlatformApi
object ContinuousPhysicalWallLayoutPolicy : PhysicalWallLayoutPolicy {
    /** 將既有拓樸格位直接轉成零位移 placement。 */
    override fun createInitialLayout(context: InitialPhysicalWallLayoutContext): InitialPhysicalWallLayoutDecision = InitialPhysicalWallLayoutDecision.Completed(
        layout = TileWallPhysicalLayout(
            placements = context.wallLayout.structure.mapValues { (_, position) -> TileWallPlacement(position) },
        ),
    )

    /** 保留仍位於牌牆中的 placement，並移除已被摸走的牌張。 */
    override fun resolveTransition(context: PhysicalWallLayoutTransitionContext): PhysicalWallLayoutTransitionDecision {
        val expectedTileIds = context.tableStateAfterAction.physicalWallTileIds()
        if (!context.currentLayout.placements.keys.containsAll(expectedTileIds)) {
            return PhysicalWallLayoutTransitionDecision.Rejected(PhysicalWallLayoutReasonIds.INVALID_RESULT)
        }
        if (context.currentLayout.placements.keys == expectedTileIds) {
            return PhysicalWallLayoutTransitionDecision.Unchanged
        }
        return PhysicalWallLayoutTransitionDecision.Completed(
            layout = TileWallPhysicalLayout(context.currentLayout.placements.filterKeys { it in expectedTileIds }),
            phases = emptyList(),
        )
    }

    /** 牌只會被摸走、不會移動，回報目前位置。 */
    override fun roundReach(tableState: TableState): Set<TileWallPlacement> = tableState.physicalWallLayout?.placements?.values?.toSet().orEmpty()
}

/**
 * 建立並驗證初始實體牌牆布局。
 *
 * @param context 建立布局所需的牌牆、開門與占位牌資料。
 * @return policy 的原始決策。若完成布局未涵蓋完整初始牌牆，回傳無效結果拒絕決策。
 */
@MahjongCraftPlatformApi
fun PhysicalWallLayoutPolicy.createInitialLayoutValidated(
    context: InitialPhysicalWallLayoutContext,
): InitialPhysicalWallLayoutDecision {
    val decision = createInitialLayout(context)
    if (decision !is InitialPhysicalWallLayoutDecision.Completed) return decision
    return if (decision.layout.placements.keys == context.wallLayout.structure.keys) {
        decision
    } else {
        InitialPhysicalWallLayoutDecision.Rejected(PhysicalWallLayoutReasonIds.INVALID_RESULT)
    }
}

/**
 * 解析並驗證動作完成後的實體牌牆布局演進。
 *
 * @param context 動作前後桌況與目前布局。
 * @return policy 的決策。若結果未通過成員、位置或移動階段驗證，回傳無效結果拒絕決策。
 */
@MahjongCraftPlatformApi
fun PhysicalWallLayoutPolicy.resolveTransitionValidated(
    context: PhysicalWallLayoutTransitionContext,
): PhysicalWallLayoutTransitionDecision {
    val decision = resolveTransition(context)
    val expectedTileIds = context.tableStateAfterAction.physicalWallTileIds()
    return when (decision) {
        PhysicalWallLayoutTransitionDecision.Unchanged -> {
            if (context.currentLayout.placements.keys == expectedTileIds) {
                decision
            } else {
                PhysicalWallLayoutTransitionDecision.Rejected(PhysicalWallLayoutReasonIds.INVALID_RESULT)
            }
        }

        is PhysicalWallLayoutTransitionDecision.Rejected -> decision
        is PhysicalWallLayoutTransitionDecision.Completed -> decision.takeIf {
            it.isValidFor(context.currentLayout, expectedTileIds)
        } ?: PhysicalWallLayoutTransitionDecision.Rejected(PhysicalWallLayoutReasonIds.INVALID_RESULT)
    }
}

/**
 * 此完成結果是否完整描述 [expectedTileIds] 的最終位置及所有實際位置變化。
 *
 * @param currentLayout 動作前的牌張位置。
 * @param expectedTileIds 動作後仍應位於牌牆中的牌張 ID。
 * @return 完成布局及移動階段完全符合成員與位置驗證時為 true。
 */
private fun PhysicalWallLayoutTransitionDecision.Completed.isValidFor(
    currentLayout: TileWallPhysicalLayout,
    expectedTileIds: Set<Uuid>,
): Boolean {
    if (layout.placements.keys != expectedTileIds) return false
    val workingPlacements = currentLayout.placements
        .filterKeys { it in expectedTileIds }
        .toMutableMap()
    if (workingPlacements.keys != expectedTileIds) return false
    phases.forEach { phase ->
        if (phase.moves.any { move ->
                move.tileId !in expectedTileIds || workingPlacements[move.tileId] != move.source
            }
        ) {
            return false
        }
        val movedTileIds = phase.moves.mapTo(mutableSetOf()) { it.tileId }
        val unchangedDestinations = workingPlacements
            .filterKeys { it !in movedTileIds }
            .values
        val phaseDestinations = phase.moves.map { it.destination }
        if ((unchangedDestinations + phaseDestinations).distinct().size != expectedTileIds.size) return false
        phase.moves.forEach { move -> workingPlacements[move.tileId] = move.destination }
    }
    return workingPlacements == layout.placements
}

/**
 * 目前桌況中仍應具有實體牌牆 placement 的所有牌張 Uuid。
 *
 * @return 活牌區與規則保留區中的牌張 ID 集合。
 */
private fun TableState.physicalWallTileIds(): Set<Uuid> = (tileWall.getAllTiles() + reservedWallTiles).mapTo(mutableSetOf()) { it.id }

/**
 * 驗證實體牌牆拒絕原因使用完整 namespaced ID。
 *
 * @param reasonId policy 提供的拒絕原因 ID。
 * @throws IllegalArgumentException 當 ID 不是合法的 namespaced ID 時拋出。
 */
internal fun requirePhysicalWallReasonId(reasonId: String) {
    NamespacedId.requireValid(reasonId) {
        "Physical wall layout rejection must use a namespaced id: $reasonId"
    }
}
