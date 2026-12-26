package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.wall

import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TileWall
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongPlayerTileAreaIds

/** 開槓與補花時，從牌牆尾端一墩一墩補牌，每墩先取上層再取下層。 */
object HongKongReplacementWall {
    /**
     * 從牌牆尾端取一張補牌。
     *
     * @param tableState 已亮出花牌或完成開槓，尚未補牌的桌況。
     * @param replacementsDue 包含本次在內，尚待補入的張數。
     * @return 補到的牌與剩下的牌牆。牌牆已空時補牌為 null。
     */
    fun draw(tableState: TableState, replacementsDue: Int = 1): TileWall.DrawResult {
        require(replacementsDue > 0) { "Replacements due must be positive" }
        return tableState.tileWall.drawReplacement(replacementsDrawn = replacementEventCount(tableState) - replacementsDue)
    }

    /**
     * 計算本局已亮出的花牌與已完成的槓，每次各補一張牌。
     *
     * @param tableState 目前桌況。
     * @return 需要補牌的次數，包含尚待補入的張數。
     */
    private fun replacementEventCount(tableState: TableState): Int = tableState.players.sumOf { player ->
        val flowerCount = player.tileAreas[HongKongPlayerTileAreaIds.FLOWERS]?.tiles?.size ?: 0
        flowerCount + player.hand.melds.count { it.type in KONG_TYPES }
    }

    /** 需要補牌的副露種類。 */
    private val KONG_TYPES: Set<MeldType> = setOf(MeldType.OpenKan, MeldType.ClosedKan, MeldType.AddedKan)
}
