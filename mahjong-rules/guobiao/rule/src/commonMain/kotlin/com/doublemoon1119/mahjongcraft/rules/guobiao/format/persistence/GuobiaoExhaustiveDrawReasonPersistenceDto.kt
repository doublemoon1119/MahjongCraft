package com.doublemoon1119.mahjongcraft.rules.guobiao.format.persistence

import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoExhaustiveDrawReason
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** [GuobiaoExhaustiveDrawReason] 的 persistence DTO。 */
@Serializable
@SerialName("guobiao_exhaustive_draw_reason")
sealed interface GuobiaoExhaustiveDrawReasonPersistenceDto {
    /** 牌牆摸完，沒有人和牌。 */
    @Serializable
    @SerialName("normal")
    data object Normal : GuobiaoExhaustiveDrawReasonPersistenceDto

    /** 補出花牌後，牌牆已經沒有牌可以補。 */
    @Serializable
    @SerialName("no_replacement_tile")
    data object NoReplacementTile : GuobiaoExhaustiveDrawReasonPersistenceDto
}
