package com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft

import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.stick.v0.MahjongScoringStickDimensions
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.BuiltInTablePropKinds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TableLayoutConstants
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropContent
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropDescriber
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropTileFaces
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TableSeatAnchor
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TableSeatOffset
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileDimensions
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RIICHI_STICK_POINTS
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.riichiPotPoints
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiFamilyRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.declaration.riichiDeclaration

/**
 * 日麻桌上的點棒。
 *
 * - 立直中的玩家：在自己牌河靠桌子中心那一側、緊貼牌河放一根千點棒。
 * - 莊家角落：先疊本場棒（百點，支數等於連莊數），再接著疊流局延續下來、尚未被收下的供託（千點）。
 *
 * 場上的供託總數包含這局宣告中的立直棒，所以延續供託的支數是總數扣掉目前立直中的人數。
 *
 * 角落最多擺 [MAX_CORNER_STICKS] 根，先擺本場棒，剩下的位置再擺延續供託。超過的棒子不擺，實際的本場數與供託點數不受影響。
 */
object RiichiTableProps : TablePropDescriber {
    /** 本場棒的面額。 */
    private const val COMBO_STICK_VARIANT = "100"

    /** 立直棒與供託的面額。 */
    private const val STICK_POT_VARIANT = "1000"

    /** 立直棒與牌河之間留下的縫隙，讓兩者看得出是分開的（單位：方塊）。 */
    internal const val RIICHI_STICK_CLEARANCE_GAP: Double = 0.05

    /** 沒有實體牌牆時，立直棒貼近牌河，讓出桌子中央排放寶牌指示牌的空間（單位：方塊）。 */
    internal const val WALLLESS_RIICHI_STICK_GAP: Double = TableLayoutConstants.CENTER_PROP_GAP

    /** 角落一疊每排最多的根數，排滿往上疊一層。 */
    internal const val STICKS_PER_ROW: Int = 4

    /** 角落最多擺出的棒子數，共五層。 */
    internal const val MAX_CORNER_STICKS: Int = STICKS_PER_ROW * 5

    /** 角落一疊相鄰兩根沿排列方向的間距（單位：方塊）。 */
    private const val CORNER_STICK_STEP: Double = MahjongScoringStickDimensions.STICK_DEPTH + MahjongTileDimensions.TILE_SMALL_PADDING

    override fun describe(tableState: TableState, tileFaces: TablePropTileFaces): List<TablePropPlacement> {
        val comboSticks = tableState.comboCount.coerceAtMost(MAX_CORNER_STICKS)
        val pooledSticks = pooledStickCount(tableState).coerceAtMost(MAX_CORNER_STICKS - comboSticks)
        val dealerSeatIndex = tableState.dealerIndex
        return buildList {
            val stickGap = if ((tableState.config as? RiichiFamilyRuleConfig)?.buildsWall == false) WALLLESS_RIICHI_STICK_GAP else RIICHI_STICK_CLEARANCE_GAP
            riichiSeatIndices(tableState).mapTo(this) { seat -> riichiStick(seat, stickGap) }
            repeat(comboSticks) { stackIndex -> add(cornerStick(dealerSeatIndex, stackIndex, COMBO_STICK_VARIANT)) }
            repeat(pooledSticks) { poolIndex -> add(cornerStick(dealerSeatIndex, comboSticks + poolIndex, STICK_POT_VARIANT)) }
        }
    }

    /**
     * 只有莊家角落有棒子（積棒加延續供託）。每排最多 [STICKS_PER_ROW] 根，排滿往上疊一層不加寬，所以寬度只隨
     * 支數成長到一整排為止。
     */
    override fun cornerWidth(tableState: TableState, seatIndex: Int): Double {
        if (seatIndex != tableState.dealerIndex) return 0.0
        // 兩者各自先限制再相加，極大的本場數或供託也不會讓加總繞回。
        val cornerStickCount = tableState.comboCount.coerceAtMost(STICKS_PER_ROW) + pooledStickCount(tableState).coerceAtMost(STICKS_PER_ROW)
        return cornerStickCount.coerceAtMost(STICKS_PER_ROW) * CORNER_STICK_STEP
    }

    /** 目前立直中的座位。 */
    private fun riichiSeatIndices(tableState: TableState): List<Int> = tableState.players.withIndex()
        .filter { (_, player) -> player.riichiDeclaration != null }
        .map { (seatIndex, _) -> seatIndex }

    /** 延續自前局、尚未被收下的供託支數：場上總供託扣掉這局宣告中的立直棒。 */
    private fun pooledStickCount(tableState: TableState): Int {
        val stickPotCount = tableState.riichiPotPoints() / RIICHI_STICK_POINTS
        return (stickPotCount - riichiSeatIndices(tableState).size).coerceAtLeast(0)
    }

    /** 立直棒：從牌河內緣再往桌子中心退半根棒子厚度與 [gap]，沿排列方向置中。 */
    private fun riichiStick(seatIndex: Int, gap: Double) = TablePropPlacement(
        id = "mahjongcraft:riichi/sticks/seat/$seatIndex",
        kind = BuiltInTablePropKinds.SCORING_STICK,
        content = TablePropContent.CustomVariant(STICK_POT_VARIANT),
        location = TablePropLocation.Seat(
            seatIndex = seatIndex,
            anchor = TableSeatAnchor.DISCARD_INNER_EDGE,
            offset = TableSeatOffset(z = -(MahjongScoringStickDimensions.STICK_DEPTH / 2.0 + gap)),
        ),
    )

    /**
     * 角落那一疊的第 [stackIndex] 根：從副露角落往手牌方向排，每排最多 [STICKS_PER_ROW] 根，排滿往上疊一層。
     * 棒子橫放，長邊朝桌子中心。
     */
    private fun cornerStick(seatIndex: Int, stackIndex: Int, variant: String): TablePropPlacement {
        val column = stackIndex % STICKS_PER_ROW
        val layer = stackIndex / STICKS_PER_ROW
        val layerHeight = MahjongScoringStickDimensions.STICK_HEIGHT + MahjongTileDimensions.TILE_SMALL_PADDING
        return TablePropPlacement(
            id = "mahjongcraft:riichi/sticks/corner/$seatIndex/$stackIndex",
            kind = BuiltInTablePropKinds.SCORING_STICK,
            content = TablePropContent.CustomVariant(variant),
            location = TablePropLocation.Seat(
                seatIndex = seatIndex,
                anchor = TableSeatAnchor.MELD_CORNER,
                offset = TableSeatOffset(
                    x = -(column + 0.5) * CORNER_STICK_STEP,
                    y = layer * layerHeight,
                    z = -MahjongScoringStickDimensions.STICK_WIDTH / 2.0,
                ),
                yawOffset = TableLayoutConstants.SIDEWAYS_YAW_OFFSET,
            ),
        )
    }
}
