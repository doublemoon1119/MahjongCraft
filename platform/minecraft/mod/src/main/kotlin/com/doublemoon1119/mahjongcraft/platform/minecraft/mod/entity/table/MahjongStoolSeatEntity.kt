package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.MahjongStoolBlock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.MahjongEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.SyncedDataDefiner
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.hasTag
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readFloat
import net.minecraft.core.BlockPos
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.Tag
import net.minecraft.network.syncher.EntityDataAccessor
import net.minecraft.network.syncher.EntityDataSerializers
import net.minecraft.network.syncher.SynchedEntityData
import net.minecraft.world.damagesource.DamageSource
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.vehicle.DismountHelper
import net.minecraft.world.level.Level
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3

/**
 * 讓 entity 坐在麻將凳上的隱形座位，位置與高度見 [MahjongStoolSeatGeometry]。
 *
 * - 座位只認自己目前所在的方塊。
 * - 伺服器端每 tick 檢查。沒有乘客、所在方塊不再是麻將凳，或從存檔重新生成後發現同一張凳子已有其他座位時，
 *   讓乘客下來並移除自己。
 * - 保存乘客的坐姿高度。有玩家乘坐時原版不把座位存進區塊，而是隨玩家存檔保存，玩家回來時重新生成並坐回去。
 * - 轉頭不受限制。生物的身體固定朝向座位的方向，玩家的身體由玩家自己控制。
 *
 * @param type Minecraft entity 類型。
 * @param world 實體所屬世界。
 */
class MahjongStoolSeatEntity(
    type: EntityType<out MahjongStoolSeatEntity>,
    world: Level,
) : MahjongEntity(type, world) {
    /** 是否還需要確認同一張凳子沒有其他座位。坐下入口新建的座位在生成前已確認。 */
    private var needsOccupancyCheck = true

    /** 乘客坐姿的屁股底面相對腳底的高度，以方塊為單位。預設為玩家的高度。 */
    internal var passengerBottomHeight: Double
        get() = entityData[PASSENGER_BOTTOM_HEIGHT].toDouble()
        set(value) = entityData.set(PASSENGER_BOTTOM_HEIGHT, value.toFloat())

    init {
        isInvisible = true
        noPhysics = true
        setNoGravity(true)
    }

    /** @return 乘客腳底的世界座標 Y。 */
    internal fun passengerFeetY(): Double = MahjongStoolSeatGeometry.passengerFeetY(seatY = y, bottomHeight = passengerBottomHeight)

    /** 標記此座位在生成前已確認凳子上沒有其他座位。 */
    internal fun markOccupancyChecked() {
        needsOccupancyCheck = false
    }

    override fun tick() {
        super.tick()
        if (level().isClientSide) return
        val duplicated = needsOccupancyCheck && seatsAt(level(), blockPosition()).any { it !== this }
        needsOccupancyCheck = false
        if (!isVehicle || level().getBlockState(blockPosition()).block !is MahjongStoolBlock || duplicated) {
            ejectPassengers()
            discard()
        }
    }

    /**
     * 依 [passengerBottomHeight] 讓乘客的屁股底面貼齊凳面，並讓生物的身體朝向座位的方向。
     *
     * @param passenger 正坐在此座位上的乘客。
     * @param positionUpdater 套用乘客新位置的更新器。
     */
    override fun positionRider(passenger: Entity, positionUpdater: MoveFunction) {
        if (!hasPassenger(passenger)) return
        positionUpdater.accept(passenger, x, passengerFeetY(), z)
        // 生物靜止時身體會慢慢轉向頭看的方向，坐著時不能轉。
        if (passenger is Mob) passenger.yBodyRot = yRot
    }

    /**
     * 依 [MahjongStoolSeatGeometry.dismountDirections] 找第一個站得下的相鄰方塊。都不行時站到凳子上方。
     *
     * @param passenger 要離開座位的乘客。
     * @return 可供乘客站立的下座位置。
     */
    override fun getDismountLocationForPassenger(passenger: LivingEntity): Vec3 = MahjongStoolSeatGeometry
        .dismountDirections(passenger.direction)
        .firstNotNullOfOrNull { direction -> DismountHelper.findSafeDismountLocation(passenger.type, level(), blockPosition().relative(direction), false) }
        ?: super.getDismountLocationForPassenger(passenger)

    /**
     * 座位不會受到任何傷害。
     *
     * @param source 傷害來源。
     * @param amount 傷害量。此座位一律不受傷害。
     * @return 一律回傳 `false`，表示傷害未造成效果。
     */
    override fun takeDamage(source: DamageSource, amount: Float): Boolean = false

    override fun defineSyncedData(data: SyncedDataDefiner) = data.define(PASSENGER_BOTTOM_HEIGHT, MahjongStoolSeatGeometry.SEATED_BOTTOM_HEIGHT.toFloat())

    override fun readSavedData(nbt: CompoundTag) {
        if (!nbt.hasTag(NBT_KEY_PASSENGER_BOTTOM_HEIGHT, Tag.TAG_FLOAT)) return
        val height = nbt.readFloat(NBT_KEY_PASSENGER_BOTTOM_HEIGHT)
        // 存檔被改壞時沿用玩家的高度。
        if (height.isFinite() && height >= 0f) passengerBottomHeight = height.toDouble()
    }

    override fun writeSavedData(nbt: CompoundTag) = nbt.putFloat(NBT_KEY_PASSENGER_BOTTOM_HEIGHT, passengerBottomHeight.toFloat())

    /** 座位的查詢。 */
    companion object {
        /** 同步 [passengerBottomHeight]，用戶端也要計算乘客位置。 */
        private val PASSENGER_BOTTOM_HEIGHT: EntityDataAccessor<Float> = SynchedEntityData.defineId(MahjongStoolSeatEntity::class.java, EntityDataSerializers.FLOAT)

        /** 存檔中 [passengerBottomHeight] 的鍵。 */
        private const val NBT_KEY_PASSENGER_BOTTOM_HEIGHT = "PassengerBottomHeight"

        /**
         * [world] 中位於麻將凳 [stoolPos] 的座位。
         *
         * @param world 要查詢的世界。
         * @param stoolPos 麻將凳方塊位置。
         * @return 尚未移除且位於該方塊中的座位 entity。
         */
        fun seatsAt(world: Level, stoolPos: BlockPos): List<MahjongStoolSeatEntity> = world.getEntitiesOfClass(
            MahjongStoolSeatEntity::class.java,
            AABB(stoolPos),
        ) { seat -> !seat.isRemoved && seat.blockPosition() == stoolPos }
    }
}
