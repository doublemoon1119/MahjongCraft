package com.doublemoon1119.mahjongcraft.logic.table.layout.policy

import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.layout.InitialPhysicalWallLayoutContext
import com.doublemoon1119.mahjongcraft.logic.table.layout.PhysicalWallLayoutTransitionPhase
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPhysicalLayout
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPlacement
import com.doublemoon1119.mahjongcraft.logic.table.layout.policy.platform.requirePhysicalWallReasonId
/**
 * 規則提供的抽象實體牌牆布局能力。
 *
 * 規則只描述正規化位置與移動階段。具體座標、碰撞安全路徑及移動方式由使用此結果的外層自行決定。
 */
interface PhysicalWallLayoutPolicy {
    /** 建立一局牌牆的初始實體布局。 */
    fun createInitialLayout(context: InitialPhysicalWallLayoutContext): InitialPhysicalWallLayoutDecision

    /** 根據已完成的遊戲動作與牌牆變化解析新的實體布局。 */
    fun resolveTransition(context: PhysicalWallLayoutTransitionContext): PhysicalWallLayoutTransitionDecision

    /**
     * 牌牆的牌在這一局剩下的時間裡可能佔到的所有位置，包含目前的位置。
     *
     * 桌面其他牌區依這份位置讓開牌牆，所以同一局之內，後面的桌況回報的位置不可以超出前面回報的範圍。
     * 牌只會離開、不會移動的規則回報目前位置即可。
     *
     * @param tableState 目前桌況。沒有實體牌牆布局時回報空集合。
     * @return 目前與之後可能佔到的位置。
     */
    fun roundReach(tableState: TableState): Set<TileWallPlacement>
}

/** 建立初始實體牌牆布局的強型別結果。 */
sealed interface InitialPhysicalWallLayoutDecision {
    /**
     * 初始布局已成功建立。
     *
     * @property layout 全部初始牌牆牌張的抽象實體位置。
     */
    data class Completed(val layout: TileWallPhysicalLayout) : InitialPhysicalWallLayoutDecision

    /**
     * 規則拒絕建立初始布局。
     *
     * @property reasonId 完整 namespaced 拒絕原因 ID。
     */
    data class Rejected(val reasonId: String) : InitialPhysicalWallLayoutDecision {
        init {
            requirePhysicalWallReasonId(reasonId)
        }
    }
}

/** 動作完成後的實體牌牆布局決策。 */
sealed interface PhysicalWallLayoutTransitionDecision {
    /** 牌牆成員與位置皆未改變。 */
    data object Unchanged : PhysicalWallLayoutTransitionDecision

    /**
     * 新布局與其宣告式移動階段已成功解析。
     *
     * @property layout 所有移動階段完成後的唯一權威最終布局。
     * @property phases 依序播放的移動階段。只移除牌牆成員而沒有位置移動時可以為空。
     */
    data class Completed(
        val layout: TileWallPhysicalLayout,
        val phases: List<PhysicalWallLayoutTransitionPhase>,
    ) : PhysicalWallLayoutTransitionDecision

    /**
     * 規則拒絕此次布局演進。
     *
     * @property reasonId 完整 namespaced 拒絕原因 ID。
     */
    data class Rejected(val reasonId: String) : PhysicalWallLayoutTransitionDecision {
        init {
            requirePhysicalWallReasonId(reasonId)
        }
    }
}
