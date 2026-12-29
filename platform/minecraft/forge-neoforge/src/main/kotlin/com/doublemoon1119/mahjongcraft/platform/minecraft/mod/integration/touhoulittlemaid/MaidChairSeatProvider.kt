package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.integration.touhoulittlemaid

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.seating.v0.SeatGeometry
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.seating.v0.SeatIdentity
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.seating.v0.SeatProvider
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.seating.v0.SeatRequest
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.seating.v0.SeatState
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.seating.v0.SeatTarget
import com.github.tartaricacid.touhoulittlemaid.entity.item.EntityChair
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.Entity
import net.minecraft.world.phys.AABB

/**
 * 把放在麻將桌席位上的車萬女僕的椅子當成座位，玩家與女僕都能坐。椅子必須面向桌子。
 *
 * 整合停用後椅子不能再坐，但仍占著席位，已經坐著的實體也照常算坐著。
 */
internal object MaidChairSeatProvider : SeatProvider<ServerLevel, Entity> {
    /** 椅子的實體類型。以類型尋找，整合停用後才不需要車萬女僕的類別。 */
    private const val CHAIR_ID = "touhou_little_maid:chair"

    /** 查詢椅子的水平距離。實際的位置誤差由入座流程檢查。 */
    private const val HORIZONTAL_RANGE = 0.5

    /** 查詢椅子的垂直距離。 */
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
        return world.getEntitiesOfClass(Entity::class.java, area) { BuiltInRegistries.ENTITY_TYPE.getKey(it.type).toString() == CHAIR_ID }.map { chair ->
            val mountedHeight = TouhouLittleMaidIntegration.calls.call(null) { (chair as? EntityChair)?.mountedHeight }
            MaidChairSeatTarget(chair = chair, emptyFeetY = mountedHeight?.let { chair.y + it } ?: seat.y)
        }
    }
}

/**
 * 一張車萬女僕的椅子。
 *
 * @property chair 椅子實體。
 * @property emptyFeetY 沒有乘客時，坐下後腳底的世界座標 Y。整合停用後查不到，以席位的高度代替。
 */
private class MaidChairSeatTarget(private val chair: Entity, private val emptyFeetY: Double) : SeatTarget<ServerLevel, Entity> {
    override val identity: SeatIdentity = SeatIdentity(
        dimensionId = chair.level().dimension().location().toString(),
        kind = "minecraft:entity",
        key = chair.stringUUID,
    )

    override fun geometry(world: ServerLevel, rider: Entity): SeatGeometry = if (rider.vehicle === chair) {
        SeatGeometry(x = rider.x, y = rider.y, z = rider.z, yaw = chair.yRot)
    } else {
        SeatGeometry(x = chair.x, y = emptyFeetY, z = chair.z, yaw = chair.yRot)
    }

    override fun inspect(world: ServerLevel, rider: Entity): SeatState = when {
        !chair.isAlive || chair.level() !== world || rider.level() !== world -> SeatState.INVALID
        rider.vehicle === chair -> SeatState.SEATED
        chair.isVehicle -> SeatState.OCCUPIED
        rider.isPassenger || TouhouLittleMaidIntegration.calls.isDisabled -> SeatState.UNSUPPORTED
        else -> SeatState.AVAILABLE
    }

    override fun trySit(world: ServerLevel, rider: Entity): SeatState {
        val current = inspect(world, rider)
        if (current != SeatState.AVAILABLE) return current
        // 玩家起身後的 3 秒內原版不讓他再騎乘，剛起身就開局或換位時會坐不下，因此略過這項限制。能不能坐已在上面檢查過。
        val seated = TouhouLittleMaidIntegration.calls.call(false) {
            rider.startRiding(chair, true).also { if (it) chair.positionRider(rider) }
        }
        if (seated) return SeatState.SEATED
        // 坐上後才出錯時要下來，不留下只完成一半的入座。
        if (rider.vehicle === chair) TouhouLittleMaidIntegration.calls.cleanUp { rider.stopRiding() }
        return SeatState.FAILED
    }
}
