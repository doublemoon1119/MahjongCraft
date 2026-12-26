package com.doublemoon1119.mahjongcraft.rules.hongkong.format.protocol

import com.doublemoon1119.mahjongcraft.format.protocol.rule.ExhaustiveDrawReasonDto
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongExhaustiveDrawReason
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** [HongKongExhaustiveDrawReason] 的網路 DTO。 */
@Serializable
@SerialName("hongkong_exhaustive_draw_reason")
sealed interface HongKongExhaustiveDrawReasonDto : ExhaustiveDrawReasonDto {
    /** 牌牆摸完，沒有人食糊。 */
    @Serializable
    @SerialName("mahjongcraft:hongkong/exhaustive_draw_reason/normal")
    data object Normal : HongKongExhaustiveDrawReasonDto

    /** 亮出花牌後，牌牆已經沒有牌可以補。 */
    @Serializable
    @SerialName("mahjongcraft:hongkong/exhaustive_draw_reason/no_replacement_tile")
    data object NoReplacementTile : HongKongExhaustiveDrawReasonDto
}
