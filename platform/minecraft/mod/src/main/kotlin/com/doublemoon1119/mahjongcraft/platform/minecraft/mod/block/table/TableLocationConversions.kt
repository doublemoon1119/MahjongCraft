package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.keyId
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.player.Player
import net.minecraft.world.level.Level

/** 玩家可以操作桌子的最大距離，從桌子控制方塊的中心算起，以格為單位。 */
internal const val TABLE_REACH_DISTANCE: Double = 8.0

/** 世界的維度識別碼，格式與 [TableLocation.dimensionId] 相同。 */
internal val Level.dimensionId: String
    get() = dimension().keyId.toString()

/**
 * 將 Minecraft 世界與方塊座標轉為版本無關的桌子位置。
 *
 * @param pos 要轉換的方塊座標。
 * @return 含維度 ID 與座標的桌子位置。
 */
fun ServerLevel.toTableLocation(pos: BlockPos): TableLocation = TableLocation(
    dimensionId = dimensionId,
    x = pos.x,
    y = pos.y,
    z = pos.z,
)

/** 桌子位置的方塊座標。 */
internal fun TableLocation.toBlockPos(): BlockPos = BlockPos(x, y, z)

/**
 * 玩家到桌子控制方塊中心的距離平方。
 *
 * @param location 桌子位置。
 * @return 距離平方。玩家在其他維度時為 null。
 */
internal fun Player.distanceToTableSqr(location: TableLocation): Double? = if (level().dimensionId == location.dimensionId) {
    distanceToSqr(location.x + 0.5, location.y + 0.5, location.z + 0.5)
} else {
    null
}

/**
 * 玩家是否與桌子在同一個維度，且距離不超過 [TABLE_REACH_DISTANCE]。
 *
 * @param location 桌子位置。
 * @return 夠近時為 true。
 */
internal fun Player.isNearTable(location: TableLocation): Boolean {
    val distanceSqr = distanceToTableSqr(location) ?: return false
    return distanceSqr <= TABLE_REACH_DISTANCE * TABLE_REACH_DISTANCE
}
