package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.seating

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.seating.v0.SeatGeometry
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.seating.v0.SeatRequest
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongStoolSeatEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.blockYLimit
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.isSolidObstacle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.lowestBlockY
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.placeAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.sendTo
import com.doublemoon1119.mahjongcraft.platform.minecraft.seating.SeatCollisionPolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.seating.SeatEnvironment
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.phys.AABB

/**
 * 原生乘坐者的位置與載具快照，僅在單次入座嘗試內使用。
 *
 * @property world 原本世界。
 * @property x 原本 X 座標。
 * @property y 原本腳底高度。
 * @property z 原本 Z 座標。
 * @property yaw 原本朝向。
 * @property pitch 原本仰角。
 * @property vehicle 原本載具，不用於強制卸乘。
 */
internal data class VehicleSeatSnapshot(
    val world: ServerLevel,
    val x: Double,
    val y: Double,
    val z: Double,
    val yaw: Float,
    val pitch: Float,
    val vehicle: Entity?,
)

/** 原生站立檢查與違約回復。不強制載入區塊，只在局間換位時讓玩家離開本桌的座位，不卸除其他載具。 */
internal class VehicleSeatEnvironment : SeatEnvironment<ServerLevel, Entity, VehicleSeatSnapshot> {
    /** 複製乘坐者目前的世界、位置與載具，不保留可變的位置物件。 */
    override fun snapshot(rider: Entity): VehicleSeatSnapshot = VehicleSeatSnapshot(
        world = rider.level() as ServerLevel,
        x = rider.x,
        y = rider.y,
        z = rider.z,
        yaw = rider.yRot,
        pitch = rider.xRot,
        vehicle = rider.vehicle,
    )

    /** 確認只讀查詢或失敗嘗試未改動原狀態。 */
    override fun unchanged(rider: Entity, snapshot: VehicleSeatSnapshot): Boolean = rider.level() === snapshot.world &&
        rider.x == snapshot.x &&
        rider.y == snapshot.y &&
        rider.z == snapshot.z &&
        rider.yRot == snapshot.yaw &&
        rider.xRot == snapshot.pitch &&
        rider.vehicle === snapshot.vehicle

    /** 判斷是否已有不能由自動入座強制卸除的載具。 */
    override fun hasVehicle(rider: Entity): Boolean = rider.isPassenger

    /** 重用站立入口的身體、支撐及區塊檢查，不移動乘坐者。 */
    override fun canStand(
        world: ServerLevel,
        rider: Entity,
        request: SeatRequest,
    ): Boolean = !rider.isPassenger && safeStanding(world, rider, request.seat.x, request.seat.y, request.seat.z)

    /** 固定站立點安全且乘坐者沒有載具時才移動。 */
    override fun stand(
        world: ServerLevel,
        rider: Entity,
        request: SeatRequest,
    ): Boolean {
        val seat = request.seat
        if (rider.isPassenger || !safeStanding(world, rider, seat.x, seat.y, seat.z)) return false
        return move(world, rider, seat.x, seat.y, seat.z, seat.yaw, 0f)
    }

    /** 驗證提供者已立即完成腳底定位，不要求已入座本人重新轉向。 */
    override fun positioned(
        world: ServerLevel,
        rider: Entity,
        geometry: SeatGeometry,
    ): Boolean = rider.level() === world && rider.distanceToSqr(geometry.x, geometry.y, geometry.z) <= POSITION_EPSILON

    /** 從本桌的座位上起身。乘坐者已確認坐在本桌某個座位上。 */
    override fun leaveSeat(rider: Entity) {
        val vehicle = rider.vehicle
        rider.stopRiding()
        if (vehicle is MahjongStoolSeatEntity && !vehicle.isVehicle) vehicle.discard()
    }

    /** 不干預載具。僅在目前位置不安全且原位置仍安全時嘗試回復。 */
    override fun recover(rider: Entity, snapshot: VehicleSeatSnapshot) {
        if (unchanged(rider, snapshot) || rider.isPassenger || snapshot.vehicle != null) return
        val currentWorld = rider.level() as? ServerLevel ?: return
        if (safeStanding(currentWorld, rider, rider.x, rider.y, rider.z)) return
        if (safeStanding(snapshot.world, rider, snapshot.x, snapshot.y, snapshot.z)) {
            move(snapshot.world, rider, snapshot.x, snapshot.y, snapshot.z, snapshot.yaw, snapshot.pitch)
        }
    }

    /**
     * 執行已驗證的移動。非玩家實體只支援同世界，跨世界代理交由其生命週期處理。
     *
     * @param world 目標世界。
     * @param rider 乘坐者。
     * @param x 目標 X。
     * @param y 目標 Y。
     * @param z 目標 Z。
     * @param yaw 水平角度。
     * @param pitch 仰角。
     * @return 已執行移動時為 true。
     */
    private fun move(
        world: ServerLevel,
        rider: Entity,
        x: Double,
        y: Double,
        z: Double,
        yaw: Float,
        pitch: Float,
    ): Boolean {
        if (rider is ServerPlayer) {
            rider.sendTo(world, x, y, z, yaw, pitch)
        } else if (rider.level() === world) {
            rider.placeAt(x, y, z, yaw, pitch)
        } else {
            return false
        }
        return true
    }

    /** 站立位置的安全檢查，以及它的小量與容許誤差。 */
    companion object {
        /**
         * 檢查已載入區域內的腳下支撐、方塊與實體，不把玩家傳入堵塞位置。
         *
         * @param world 目標世界。
         * @param rider 乘坐者。
         * @param x 目標 X。
         * @param y 腳底高度。
         * @param z 目標 Z。
         * @return 可安全站立時為 true。
         */
        fun safeStanding(
            world: ServerLevel,
            rider: Entity,
            x: Double,
            y: Double,
            z: Double,
        ): Boolean {
            val halfWidth = rider.bbWidth / 2.0
            val body = AABB(x - halfWidth, y, z - halfWidth, x + halfWidth, y + rider.bbHeight, z + halfWidth)
            val minimum = BlockPos.containing(body.minX - CHUNK_MARGIN, y - SUPPORT_DEPTH, body.minZ - CHUNK_MARGIN)
            val maximum = BlockPos.containing(body.maxX + CHUNK_MARGIN, body.maxY, body.maxZ + CHUNK_MARGIN)
            if (minimum.y < world.lowestBlockY || maximum.y >= world.blockYLimit || !world.worldBorder.isWithinBounds(body)) return false
            for (chunkX in (minimum.x shr 4)..(maximum.x shr 4)) {
                for (chunkZ in (minimum.z shr 4)..(maximum.z shr 4)) {
                    if (!world.chunkSource.hasChunk(chunkX, chunkZ)) return false
                }
            }
            if (world.getBlockCollisions(rider, body).iterator().hasNext()) return false
            if (world.getEntities(rider, body) {
                    SeatCollisionPolicy.blocks(
                        removed = it.isRemoved,
                        spectator = it.isSpectator,
                        physical = it is LivingEntity || it.isSolidObstacle,
                    ) &&
                        !SeatCollisionScope.ignores(rider, it)
                }.isNotEmpty()
            ) {
                return false
            }
            if (!world.getFluidState(BlockPos.containing(x, y, z)).isEmpty) return false
            return world.getBlockCollisions(rider, body.move(0.0, -SUPPORT_DEPTH, 0.0)).iterator().hasNext()
        }

        /** 腳底支撐查詢深度。 */
        private const val SUPPORT_DEPTH = 0.05

        /** 碰撞查詢可能讀取相鄰方塊，先確認其區塊載入。 */
        private const val CHUNK_MARGIN = 1.0

        /** 成功定位的平方距離誤差。 */
        private const val POSITION_EPSILON = 0.0001
    }
}
