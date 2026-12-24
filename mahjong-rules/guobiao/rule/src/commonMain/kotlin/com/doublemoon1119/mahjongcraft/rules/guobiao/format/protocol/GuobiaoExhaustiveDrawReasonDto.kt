package com.doublemoon1119.mahjongcraft.rules.guobiao.format.protocol

import com.doublemoon1119.mahjongcraft.format.protocol.rule.ExhaustiveDrawReasonDto
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoExhaustiveDrawReason
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** [GuobiaoExhaustiveDrawReason] 的網路 DTO。 */
@Serializable
@SerialName("guobiao_exhaustive_draw_reason")
sealed interface GuobiaoExhaustiveDrawReasonDto : ExhaustiveDrawReasonDto {
    /** 牌牆摸完，沒有人和牌。 */
    @Serializable
    @SerialName("mahjongcraft:guobiao/exhaustive_draw_reason/normal")
    data object Normal : GuobiaoExhaustiveDrawReasonDto

    /** 補出花牌後，牌牆已經沒有牌可以補。 */
    @Serializable
    @SerialName("mahjongcraft:guobiao/exhaustive_draw_reason/no_replacement_tile")
    data object NoReplacementTile : GuobiaoExhaustiveDrawReasonDto
}
