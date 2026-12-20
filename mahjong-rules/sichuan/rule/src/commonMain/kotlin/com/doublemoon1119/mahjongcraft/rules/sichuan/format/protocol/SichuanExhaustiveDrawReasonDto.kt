package com.doublemoon1119.mahjongcraft.rules.sichuan.format.protocol

import com.doublemoon1119.mahjongcraft.format.protocol.rule.ExhaustiveDrawReasonDto
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanExhaustiveDrawReason
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** [SichuanExhaustiveDrawReason] 的網路 DTO。 */
@Serializable
@SerialName("sichuan_exhaustive_draw_reason")
sealed interface SichuanExhaustiveDrawReasonDto : ExhaustiveDrawReasonDto {
    /** 牌牆摸完的一般流局。 */
    @Serializable
    @SerialName("mahjongcraft:sichuan/exhaustive_draw_reason/normal")
    data object Normal : SichuanExhaustiveDrawReasonDto
}
