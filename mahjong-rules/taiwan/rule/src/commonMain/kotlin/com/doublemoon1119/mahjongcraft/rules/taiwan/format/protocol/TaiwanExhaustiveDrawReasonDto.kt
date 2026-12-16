package com.doublemoon1119.mahjongcraft.rules.taiwan.format.protocol

import com.doublemoon1119.mahjongcraft.format.protocol.rule.ExhaustiveDrawReasonDto
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanExhaustiveDrawReason
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** [TaiwanExhaustiveDrawReason] 的網路 DTO。 */
@Serializable
@SerialName("taiwan_exhaustive_draw_reason")
sealed interface TaiwanExhaustiveDrawReasonDto : ExhaustiveDrawReasonDto {
    /** 牌牆摸盡且無人和牌的一般流局。 */
    @Serializable
    @SerialName("mahjongcraft:taiwan/exhaustive_draw_reason/normal")
    data object Normal : TaiwanExhaustiveDrawReasonDto

    /** 公開花牌後沒有合法補牌可取的流局。 */
    @Serializable
    @SerialName("mahjongcraft:taiwan/exhaustive_draw_reason/no_supplemental_tile")
    data object NoSupplementalTile : TaiwanExhaustiveDrawReasonDto

    /** 全桌合計完成四個槓後發生的四槓流局。 */
    @Serializable
    @SerialName("mahjongcraft:taiwan/exhaustive_draw_reason/four_kans")
    data object FourKans : TaiwanExhaustiveDrawReasonDto

    /** 第一巡四位玩家依序打出相同風牌的四風連打。 */
    @Serializable
    @SerialName("mahjongcraft:taiwan/exhaustive_draw_reason/four_winds")
    data object FourWinds : TaiwanExhaustiveDrawReasonDto
}
