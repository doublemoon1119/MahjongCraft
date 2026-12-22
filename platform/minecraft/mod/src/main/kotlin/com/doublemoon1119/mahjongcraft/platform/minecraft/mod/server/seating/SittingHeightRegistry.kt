package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.seating

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.registration.v0.SittingHeightRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.seating.v0.SittingHeightDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongStoolSeatGeometry

/** 各種實體的坐姿高度。 */
internal class SittingHeightRegistry : SittingHeightRegistrar {
    /** 以實體類型的完整識別碼保存高度。 */
    private val heights = linkedMapOf<String, Double>()

    override val registrationKeys: Set<String> get() = heights.keys.toSet()

    override var isFrozen: Boolean = false
        private set

    override fun register(definition: SittingHeightDefinition) {
        check(!isFrozen) { "Sitting height registry is frozen" }
        require(definition.entityTypeId !in heights) { "Duplicate sitting height: ${definition.entityTypeId}" }
        heights[definition.entityTypeId] = definition.height
    }

    /**
     * 查詢坐姿高度。
     *
     * @param entityTypeId 實體類型的完整識別碼。
     * @return 登記的高度。沒有登記時為玩家的高度。
     */
    fun heightOf(entityTypeId: String): Double = heights[entityTypeId] ?: MahjongStoolSeatGeometry.SEATED_BOTTOM_HEIGHT

    /** 完成登記後拒絕寫入。 */
    fun freeze() {
        isFrozen = true
    }
}
