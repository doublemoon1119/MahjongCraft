package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout

import com.doublemoon1119.mahjongcraft.logic.table.TilePoseState
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSeatLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile
import kotlin.uuid.Uuid
/**
 * 計算整桌牌擺放所需的桌子位置與桌況。
 *
 * @property controllerX 控制方塊 X 座標。
 * @property controllerY 控制方塊 Y 座標。
 * @property controllerZ 控制方塊 Z 座標。
 * @property tableFacing 桌子在世界中的朝向。
 * @property seatLayout 座位與桌邊的對應。
 * @property table 要擺放的桌況。
 * @property tileLayout 該規則的桌面牌位配置。有實體牌牆時必須與 [wallProjection] 的配置相同。
 * @property handPoseStates 立牌與摸牌位的牌各自的姿態。沒有列出的牌直立。
 * @property wallProjection 牌牆格位投影到這張桌子的方式。沒有實體牌牆時為 null，牌牆的牌只有正面朝上的公開牌排在桌子中央。
 * @property wallClearance 牌牆在這一局剩下時間裡可能佔到的範圍，各座位的牌列依此讓開牌牆。沒有實體牌牆時為 null。
 * @property faceUpWallTileIds 牌牆與保留區中正面朝上的公開牌。
 * @property faceUpWallTileLimit 規則宣告一局最多同時翻開幾張牌山的牌，見
 * [com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule.maxFaceUpWallTileCount]。散放的牌河依此在桌子中央留位。
 * @property unsortedTileIds 直接補進立牌、還沒理過的牌，依補進的順序排列。
 * @property standingOrderPublic 立牌順序是否可以公開，例如牌譜回放。為 true 時直立的牌也照桌況中的立牌順序排列，[unsortedTileIds] 仍接在最右邊。
 * @property passingAreaIds 正在交給其他玩家的牌所在的玩家牌區。這些牌背面朝上、與牌牆同樣擺法放在牌牆內側、持有人面前的走道，不擺在副露後面。
 * @property settledOrderTileIds 沿用桌上已經擺出的順序的立牌，依那個順序排列，例如胡牌演出攤開後要蓋起來的手牌。
 */
data class TableTileArrangementInput(
    val controllerX: Int,
    val controllerY: Int,
    val controllerZ: Int,
    val tableFacing: MahjongTableFacing,
    val seatLayout: MahjongTableSeatLayout,
    val table: TableArrangementState,
    val tileLayout: TableTileLayoutProfile,
    val handPoseStates: List<TilePoseState>,
    val wallProjection: MahjongTileWallProjectionContext?,
    val wallClearance: MahjongTableWallClearance?,
    val faceUpWallTileIds: Set<Uuid>,
    val faceUpWallTileLimit: Int = 0,
    val unsortedTileIds: List<Uuid> = emptyList(),
    val standingOrderPublic: Boolean = false,
    val passingAreaIds: Set<String> = emptySet(),
    val settledOrderTileIds: List<Uuid> = emptyList(),
) {
    init {
        require(wallProjection == null || wallProjection.tileLayout == tileLayout) { "The wall and the player areas must use the same table tile layout" }
    }
}
