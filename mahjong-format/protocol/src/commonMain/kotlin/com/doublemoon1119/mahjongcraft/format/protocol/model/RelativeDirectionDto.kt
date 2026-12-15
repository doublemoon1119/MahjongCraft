package com.doublemoon1119.mahjongcraft.format.protocol.model

import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** [RelativeDirection] 的網路 DTO。 */
@Serializable
@SerialName("relative_direction")
sealed interface RelativeDirectionDto {
    /** 位於自身左側的座位。 */
    @Serializable
    @SerialName("left")
    data object Left : RelativeDirectionDto

    /** 位於自身對面的座位。 */
    @Serializable
    @SerialName("across")
    data object Across : RelativeDirectionDto

    /** 位於自身右側的座位。 */
    @Serializable
    @SerialName("right")
    data object Right : RelativeDirectionDto

    /** 自身座位。 */
    @Serializable
    @SerialName("self")
    data object Self : RelativeDirectionDto
}
