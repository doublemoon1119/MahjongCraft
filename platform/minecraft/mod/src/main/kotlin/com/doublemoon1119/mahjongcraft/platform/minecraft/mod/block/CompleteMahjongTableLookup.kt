package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.LocatedMahjongTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.MahjongTableLookup
import net.minecraft.core.BlockPos
import net.minecraft.world.level.LevelAccessor
import kotlin.uuid.Uuid

/**
 * 查詢指定位置 UUID 相符、結構完整的麻將桌控制點。內建桌另外確認整個結構完整；其他控制點只確認控制點本身。
 *
 * @param world 查詢的世界。
 * @param controllerPos 控制方塊位置。
 * @param expectedTableId 預期的桌子 ID。
 * @return 位置上是 UUID 相符且結構完整的桌子時回傳桌子，否則為 null。
 */
internal fun MahjongTableLookup.findComplete(
    world: LevelAccessor,
    controllerPos: BlockPos,
    expectedTableId: Uuid,
): LocatedMahjongTable? {
    val table = find(world, controllerPos, expectedTableId) ?: return null
    val controllerState = table.blockEntity.blockState
    val builtInBlock = controllerState.block as? MahjongTableBlock ?: return table
    return table.takeIf { builtInBlock.isComplete(world, table.pos, controllerState) }
}
