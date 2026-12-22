package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.registration.v0

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.seating.v0.SittingHeightDefinition

/** 初始化期間的坐姿高度登記入口。由框架提供，擴充不自行實作。 */
interface SittingHeightRegistrar {
    /** 已登記實體類型的獨立快照。 */
    val registrationKeys: Set<String>

    /** 是否已結束登記。 */
    val isFrozen: Boolean

    /**
     * 登記一種實體的坐姿高度。同一種實體只能登記一次。
     *
     * @param definition 實體類型與高度。
     */
    fun register(definition: SittingHeightDefinition)
}
