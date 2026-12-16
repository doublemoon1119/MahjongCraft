package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.MahjongTableControllerState
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import net.minecraft.server.level.ServerLevel

/**
 * 已確認身分的桌子及其世界位置。
 *
 * @property world 桌子所在世界。
 * @property location 索引中記錄的桌子位置。
 * @property facing 桌子的水平朝向。
 * @property tableState 身分與請求識別碼相符的麻將桌狀態。
 */
data class ResolvedTableContext(
    val world: ServerLevel,
    val location: TableLocation,
    val facing: MahjongTableFacing,
    val tableState: MahjongTableControllerState,
)
