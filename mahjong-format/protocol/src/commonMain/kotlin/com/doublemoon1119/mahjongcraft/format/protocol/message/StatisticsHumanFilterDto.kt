package com.doublemoon1119.mahjongcraft.format.protocol.message

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 對局數據依真人玩家人數的篩選。 */
@Serializable
enum class StatisticsHumanFilterDto {
    /** 所有對局。 */
    @SerialName("all")
    ALL,

    /** 至少有兩位真人玩家的對局。 */
    @SerialName("with_other_players")
    WITH_OTHER_PLAYERS,

    /** 沒有 AI 玩家的對局。 */
    @SerialName("humans_only")
    HUMANS_ONLY,
}
