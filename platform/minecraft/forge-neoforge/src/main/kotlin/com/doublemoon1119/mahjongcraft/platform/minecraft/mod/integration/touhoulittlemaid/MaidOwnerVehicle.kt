package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.integration.touhoulittlemaid

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.MahjongRooms
import com.github.tartaricacid.touhoulittlemaid.entity.ai.brain.task.MaidFollowOwnerVehicleTask
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid
import net.minecraft.world.entity.Entity

/**
 * 跟隨模式的女僕會跟著附近的主人上下載具，打麻將時不跟。只在伺服器主執行緒使用。
 *
 * - 坐在麻將桌時：主人起身她也會起身，等待中就會退出房間。
 * - 對局中暫時離開席位時：坐上主人的載具就回不了席位，被載走時對局會中止。
 */
internal object MaidOwnerVehicle {
    /**
     * 女僕這次坐上載具，是不是在打麻將時跟著主人。
     *
     * @param entity 正要坐上載具的實體。
     * @param vehicle 要坐上的載具。
     * @return 不該坐上時為 true。
     */
    fun shouldNotBoard(entity: Entity, vehicle: Entity?): Boolean {
        if (entity !is EntityMaid || !isFollowingOwner(entity)) return false
        // 同一時間也可能正要坐回麻將桌的席位，只有主人的載具才不能坐。
        if (vehicle == null || entity.owner?.vehicle !== vehicle) return false
        return MaidSeatMarker.isSeated(entity) || MahjongRooms.findMembership(entity)?.seat != null
    }

    /**
     * 女僕這次起身，是不是坐在麻將桌時跟著主人。
     *
     * @param entity 正要離開載具的實體。
     * @return 該留在座位上時為 true。
     */
    fun shouldStaySeated(entity: Entity): Boolean = entity is EntityMaid && isFollowingOwner(entity) && MaidSeatMarker.isSeated(entity)

    /**
     * 車萬女僕是不是正在執行跟著主人上下載具的行為。其他原因的上下載具不受影響。
     *
     * @param maid 女僕。
     * @return 正在執行時為 true。在用戶端一律為 false。
     */
    @Suppress("DEPRECATION")
    private fun isFollowingOwner(maid: EntityMaid): Boolean = !maid.level().isClientSide && maid.brain.runningBehaviors.any { it is MaidFollowOwnerVehicleTask }
}
