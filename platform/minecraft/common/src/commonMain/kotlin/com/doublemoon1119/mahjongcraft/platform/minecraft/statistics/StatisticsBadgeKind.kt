package com.doublemoon1119.mahjongcraft.platform.minecraft.statistics

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 徽章的種類，依排列的先後順序。一般類的進度不顯示為徽章。 */
@Serializable
enum class StatisticsBadgeKind {
    /** 挑戰。 */
    @SerialName("challenge")
    CHALLENGE,

    /** 目標。 */
    @SerialName("goal")
    GOAL,
}
