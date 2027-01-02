package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.seating

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.MahjongStoolBlock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongStoolSeatEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongStoolSeatGeometry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.SittingHeightRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.entity.ModEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity.EntitySpawnGateway
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.blockYLimit
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.isSolidObstacle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.lowestBlockY
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.placeAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.rideForced
import com.doublemoon1119.mahjongcraft.platform.minecraft.seating.SeatCollisionPolicy
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.phys.AABB

/**
 * 讓任何 entity 坐上麻將凳的伺服器端入口。玩家右鍵凳子與開局入座都透過這裡。
 *
 * 坐下只是 Minecraft 的乘坐，與房間、牌局或座位分配無關。
 *
 * @property spawnGateway 正式生成座位 entity 的入口。
 * @property sittingHeights 各種實體的坐姿高度。
 */
class MahjongStoolSeatService internal constructor(
    private val spawnGateway: EntitySpawnGateway,
    private val sittingHeights: SittingHeightRegistry,
) {
    /**
     * 讓 [entity] 坐上位於 [stoolPos] 的麻將凳，座位朝向設為 [entity] 目前的朝向。
     *
     * 該位置不是麻將凳、凳子已有乘客、[entity] 正在騎乘、不在 [world] 中，或坐下後會卡進上方方塊時不坐下。
     *
     * @param world 麻將凳所在的伺服器世界。
     * @param stoolPos 要坐上的凳子方塊座標。
     * @param entity 要乘坐凳子的實體。
     * @param seatYaw 入座後的水平面向。省略時沿用實體目前的面向。
     * @return 是否坐下。
     */
    fun sit(
        world: ServerLevel,
        stoolPos: BlockPos,
        entity: Entity,
        seatYaw: Float = entity.yRot,
    ): Boolean {
        if (!world.chunkSource.hasChunk(stoolPos.x shr 4, stoolPos.z shr 4)) return false
        val stool = world.getBlockState(stoolPos).block as? MahjongStoolBlock ?: return false
        if (!canSit(
                world = world,
                stoolPos = stoolPos,
                entity = entity,
            )
        ) {
            return false
        }
        if (!SeatSupportCleanup.clearEmpty(
                supports = MahjongStoolSeatEntity.seatsAt(world, stoolPos),
                hasPassengers = Entity::isVehicle,
                discard = Entity::discard,
            )
        ) {
            return false
        }

        val seatTopY = stoolPos.y + stool.design.seatHeight
        val seat = MahjongStoolSeatEntity(type = ModEntities.mahjongStoolSeat, world = world).apply {
            placeAt(
                x = stoolPos.x + HALF_BLOCK,
                y = MahjongStoolSeatGeometry.seatY(seatTopY),
                z = stoolPos.z + HALF_BLOCK,
                yRot = seatYaw,
                xRot = 0.0f,
            )
            passengerBottomHeight = bottomHeightOf(entity)
            markOccupancyChecked()
        }
        var seated = false
        return try {
            if (!hasRoomAbove(
                    world = world,
                    entity = entity,
                    seatX = seat.x,
                    seatY = seat.y,
                    seatZ = seat.z,
                    seatTopY = seatTopY,
                )
            ) {
                return false
            }
            if (!spawnGateway.spawn(
                    world = world,
                    entity = seat,
                    source = SPAWN_SOURCE,
                    tableId = null,
                )
            ) {
                return false
            }
            if (!entity.rideForced(seat)) return false
            seat.positionRider(entity)
            synchronizeSeatedFacing(entity, seatYaw)
            if (entity.vehicle !== seat) return false
            seated = true
            true
        } finally {
            if (!seated) discardFailedSeat(entity, seat)
        }
    }

    /**
     * 新入座後設定面向。玩家須透過連線同步視角，僅改伺服器實體角度不會更新本機相機。
     *
     * 保留既有乘坐關係與仰角，不使用會卸乘的跨世界傳送入口。
     *
     * @param entity 已完成乘坐定位的實體。
     * @param seatYaw 座位要求的水平面向。
     */
    private fun synchronizeSeatedFacing(entity: Entity, seatYaw: Float) {
        if (entity is ServerPlayer) {
            entity.connection.teleport(
                entity.x,
                entity.y,
                entity.z,
                seatYaw,
                entity.xRot,
            )
        } else {
            entity.placeAt(
                x = entity.x,
                y = entity.y,
                z = entity.z,
                yRot = seatYaw,
                xRot = entity.xRot,
            )
        }
    }

    /**
     * 檢查 [entity] 是否可以嘗試坐上指定的麻將凳。此方法不會建立座位或移動實體。
     *
     * @param world 麻將凳所在的伺服器世界。
     * @param stoolPos 要檢查的凳子方塊座標。
     * @param entity 要乘坐凳子的實體。
     * @return 凳子存在、未被占用且乘坐空間足夠時為 true。
     */
    fun canSit(
        world: ServerLevel,
        stoolPos: BlockPos,
        entity: Entity,
    ): Boolean {
        if (!world.chunkSource.hasChunk(stoolPos.x shr 4, stoolPos.z shr 4)) return false
        val stool = world.getBlockState(stoolPos).block as? MahjongStoolBlock ?: return false
        if (entity.level() !== world || entity.isPassenger) return false
        if (SeatSupportCleanup.isOccupied(MahjongStoolSeatEntity.seatsAt(world, stoolPos), Entity::isVehicle)) return false
        val seatTopY = stoolPos.y + stool.design.seatHeight
        val seatX = stoolPos.x + HALF_BLOCK
        val seatZ = stoolPos.z + HALF_BLOCK
        val seatY = MahjongStoolSeatGeometry.seatY(seatTopY)
        return hasRoomAbove(
            world = world,
            entity = entity,
            seatX = seatX,
            seatY = seatY,
            seatZ = seatZ,
            seatTopY = seatTopY,
        )
    }

    /**
     * [entity] 坐在座位上時腳底的 Y 座標。
     *
     * @param entity 要乘坐的實體。
     * @param seatY 座位 entity 的世界座標 Y。
     * @return 腳底的世界座標 Y。
     */
    internal fun passengerFeetY(entity: Entity, seatY: Double): Double = MahjongStoolSeatGeometry.passengerFeetY(seatY = seatY, bottomHeight = bottomHeightOf(entity))

    /**
     * 查詢實體的坐姿高度。
     *
     * @param entity 要乘坐的實體。
     * @return 坐姿的屁股底面相對腳底的高度。
     */
    private fun bottomHeightOf(entity: Entity): Double = sittingHeights.heightOf(BuiltInRegistries.ENTITY_TYPE.getKey(entity.type).toString())

    /**
     * 清理本次嘗試建立的座位，不觸碰其他座位或乘坐者原有的載具。
     *
     * @param entity 本次嘗試的乘坐者。
     * @param seat 本次嘗試建立的座位實體。
     */
    private fun discardFailedSeat(entity: Entity, seat: MahjongStoolSeatEntity) {
        if (entity.vehicle === seat) entity.stopRiding()
        seat.discard()
    }

    /**
     * 檢查 [entity] 坐上凳子後，凳面以上的身體範圍是否沒有方塊阻擋。
     *
     * @param world 凳子所在世界。
     * @param entity 要檢查碰撞空間的實體。
     * @param seatX 即將乘坐的座位 X 座標。
     * @param seatY 即將乘坐的座位 Y 座標。
     * @param seatZ 即將乘坐的座位 Z 座標。
     * @param seatTopY 凳面高度。
     * @return 乘坐者身體範圍沒有方塊阻擋時為 true。
     */
    private fun hasRoomAbove(
        world: ServerLevel,
        entity: Entity,
        seatX: Double,
        seatY: Double,
        seatZ: Double,
        seatTopY: Double,
    ): Boolean {
        val halfWidth = entity.bbWidth / 2.0
        val headY = passengerFeetY(entity, seatY) + entity.bbHeight
        val body = AABB(
            seatX - halfWidth,
            seatTopY,
            seatZ - halfWidth,
            seatX + halfWidth,
            headY,
            seatZ + halfWidth,
        )
        val minimum = BlockPos.containing(
            body.minX - COLLISION_MARGIN,
            body.minY,
            body.minZ - COLLISION_MARGIN,
        )
        val maximum = BlockPos.containing(
            body.maxX + COLLISION_MARGIN,
            body.maxY,
            body.maxZ + COLLISION_MARGIN,
        )
        if (minimum.y < world.lowestBlockY || maximum.y >= world.blockYLimit || !world.worldBorder.isWithinBounds(body)) return false
        for (chunkX in (minimum.x shr 4)..(maximum.x shr 4)) {
            for (chunkZ in (minimum.z shr 4)..(maximum.z shr 4)) {
                if (!world.chunkSource.hasChunk(chunkX, chunkZ)) return false
            }
        }
        return !world.getBlockCollisions(entity, body).iterator().hasNext() &&
            world.getEntities(entity, body) {
                SeatCollisionPolicy.blocks(
                    removed = it.isRemoved,
                    spectator = it.isSpectator,
                    physical = it is LivingEntity || it.isSolidObstacle,
                ) &&
                    !SeatCollisionScope.ignores(entity, it)
            }.isEmpty()
    }

    /** [MahjongStoolSeatService] 的常數。 */
    private companion object {
        /** 方塊中心相對方塊角落的偏移。 */
        const val HALF_BLOCK: Double = 0.5

        /** 碰撞查詢可能讀取相鄰方塊，先確認其區塊載入。 */
        const val COLLISION_MARGIN: Double = 1.0

        /** 生成入口診斷訊息中的來源名稱。 */
        const val SPAWN_SOURCE: String = "mahjong_stool_seat"
    }
}
