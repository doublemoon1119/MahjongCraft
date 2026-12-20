package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.wall

import com.doublemoon1119.mahjongcraft.logic.table.layout.PhysicalWallLayoutTransitionPhase
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongTileWallSideLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.TileWallSideStacks
import kotlin.uuid.Uuid
/**
 * 已由規則解析完成、等待在既有牌牆 entity 上播放的布局 transition。
 *
 * @property tableId 所屬麻將桌的穩定 UUID。
 * @property matchId 這份呈現所屬的場次。建立的 entity 記下它，只尋找、更新與清除這一場的 entity。
 * @property tableLocation 麻將桌 controller 的位置。
 * @property tableFacing 麻將桌 controller 的世界水平朝向。
 * @property sideLayout 規則指定並依本局莊家解析的牌牆面與桌邊對應。
 * @property tileLayout 該規則的桌面牌位配置，決定牌牆的位置。
 * @property sideStacks 牌牆每面的墩數。
 * @property phases 規則提供的來源、目的與先後階段。
 * @property startGameTime 第一個階段可開始播放的絕對 server game time。
 */
data class MahjongTileWallTransitionPresentation(
    val tableId: Uuid,
    val matchId: Uuid,
    val tableLocation: TableLocation,
    val tableFacing: MahjongTableFacing,
    val sideLayout: MahjongTileWallSideLayout,
    val tileLayout: TableTileLayoutProfile,
    val sideStacks: TileWallSideStacks,
    val phases: List<PhysicalWallLayoutTransitionPhase>,
    val startGameTime: Long,
)
