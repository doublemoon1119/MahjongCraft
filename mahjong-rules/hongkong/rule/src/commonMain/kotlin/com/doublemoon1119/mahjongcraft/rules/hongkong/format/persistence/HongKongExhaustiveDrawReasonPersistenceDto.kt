package com.doublemoon1119.mahjongcraft.rules.hongkong.format.persistence

import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongExhaustiveDrawReason
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** [HongKongExhaustiveDrawReason] 的 persistence DTO。 */
@Serializable
@SerialName("hongkong_exhaustive_draw_reason")
sealed interface HongKongExhaustiveDrawReasonPersistenceDto {
    /** 牌牆摸完，沒有人食糊。 */
    @Serializable
    @SerialName("normal")
    data object Normal : HongKongExhaustiveDrawReasonPersistenceDto

    /** 亮出花牌後，牌牆已經沒有牌可以補。 */
    @Serializable
    @SerialName("no_replacement_tile")
    data object NoReplacementTile : HongKongExhaustiveDrawReasonPersistenceDto
}
