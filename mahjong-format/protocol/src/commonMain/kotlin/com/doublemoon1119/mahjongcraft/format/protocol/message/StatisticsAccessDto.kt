package com.doublemoon1119.mahjongcraft.format.protocol.message

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 查看一位玩家的對局數據的理由。 */
@Serializable
enum class StatisticsAccessDto {
    /** 自己的對局數據。 */
    @SerialName("own")
    OWN,

    /** 這位玩家的對局數據公開。 */
    @SerialName("public")
    PUBLIC,

    /** 這位玩家正在分享對局數據。 */
    @SerialName("shared")
    SHARED,

    /** 沒有公開，以管理員權限查看。 */
    @SerialName("admin")
    ADMIN,
}
