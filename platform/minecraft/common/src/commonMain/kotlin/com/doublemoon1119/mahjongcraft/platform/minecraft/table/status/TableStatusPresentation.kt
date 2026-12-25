package com.doublemoon1119.mahjongcraft.platform.minecraft.table.status

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import kotlin.uuid.Uuid

/**
 * 已由伺服器決定的桌面局況面板資料。
 *
 * @property tableId 所屬麻將桌的穩定 UUID。
 * @property matchId 這份呈現所屬的場次。建立的 entity 記下它，只尋找、更新與清除這一場的 entity。
 * @property tableLocation 麻將桌 controller 的位置。
 * @property tableFacing 麻將桌 controller 的世界水平朝向。
 * @property content 面板的完整內容。
 */
data class TableStatusPresentation(
    val tableId: Uuid,
    val matchId: Uuid,
    val tableLocation: TableLocation,
    val tableFacing: MahjongTableFacing,
    val content: TableStatusContent,
)
