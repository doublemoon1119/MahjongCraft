package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.integration.touhoulittlemaid

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.seating.v0.SeatGeometry
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.seating.v0.SeatIdentity
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.seating.v0.SeatProvider
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.seating.v0.SeatRequest
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.seating.v0.SeatState
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.seating.v0.SeatTarget
import com.github.tartaricacid.touhoulittlemaid.entity.item.EntityChair
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.Entity
import net.minecraft.world.phys.AABB

/** 把放在麻將桌席位上的女僕坐墊當成座位，玩家與女僕都能坐。坐墊必須面向桌子。 */
internal object MaidChairSeatProvider : SeatProvider<ServerLevel, Entity> {
    /** 查詢坐墊的水平距離。實際的位置誤差由入座流程檢查。 */
    private const val HORIZONTAL_RANGE = 0.5

    /** 查詢坐墊的垂直距離。 */
    private const val VERTICAL_RANGE = 1.0

    override fun resolve(world: ServerLevel, request: SeatRequest): List<SeatTarget<ServerLevel, Entity>> {
        if (request.dimensionId != world.dimension().location().toString()) return emptyList()
        val seat = request.seat
        val area = AABB(
            seat.x - HORIZONTAL_RANGE,
            seat.y - VERTICAL_RANGE,
            seat.z - HORIZONTAL_RANGE,
            seat.x + HORIZONTAL_RANGE,
            seat.y + VERTICAL_RANGE,
            seat.z + HORIZONTAL_RANGE,
        )
        return TouhouLittleMaidIntegration.calls.call(emptyList()) { world.getEntitiesOfClass(EntityChair::class.java, area).map(::MaidChairSeatTarget) }
    }
}

/**
 * 一張女僕坐墊。
 *
 * @property chair 坐墊實體。
 */
private class MaidChairSeatTarget(private val chair: EntityChair) : SeatTarget<ServerLevel, Entity> {
    override val identity: SeatIdentity = SeatIdentity(
        dimensionId = chair.level().dimension().location().toString(),
        kind = "minecraft:entity",
        key = chair.stringUUID,
    )

    override fun geometry(world: ServerLevel, rider: Entity): SeatGeometry = if (rider.vehicle === chair) {
        SeatGeometry(x = rider.x, y = rider.y, z = rider.z, yaw = chair.yRot)
    } else {
        SeatGeometry(x = chair.x, y = chair.y + chair.mountedHeight, z = chair.z, yaw = chair.yRot)
    }

    override fun inspect(world: ServerLevel, rider: Entity): SeatState = when {
        !chair.isAlive || chair.level() !== world || rider.level() !== world -> SeatState.INVALID
        rider.vehicle === chair -> SeatState.SEATED
        chair.isVehicle -> SeatState.OCCUPIED
        rider.isPassenger -> SeatState.UNSUPPORTED
        else -> SeatState.AVAILABLE
    }

    override fun trySit(world: ServerLevel, rider: Entity): SeatState {
        val current = inspect(world, rider)
        if (current != SeatState.AVAILABLE) return current
        if (!rider.startRiding(chair)) return SeatState.FAILED
        chair.positionRider(rider)
        return SeatState.SEATED
    }
}
