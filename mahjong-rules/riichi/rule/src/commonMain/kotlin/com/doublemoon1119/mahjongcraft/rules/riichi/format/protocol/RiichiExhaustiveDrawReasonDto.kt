package com.doublemoon1119.mahjongcraft.rules.riichi.format.protocol

import com.doublemoon1119.mahjongcraft.format.protocol.rule.ExhaustiveDrawReasonDto
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiExhaustiveDrawReason
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** [RiichiExhaustiveDrawReason] 的網路 DTO。 */
@Serializable
@SerialName("riichi_exhaustive_draw_reason")
sealed interface RiichiExhaustiveDrawReasonDto : ExhaustiveDrawReasonDto {
    /** 牌山摸盡且無勝負的一般流局。 */
    @Serializable
    @SerialName("mahjongcraft:riichi/exhaustive_draw_reason/normal")
    data object Normal : RiichiExhaustiveDrawReasonDto

    /** 第一巡摸牌後，手牌有九種以上么九牌時可宣告的九種九牌。 */
    @Serializable
    @SerialName("mahjongcraft:riichi/exhaustive_draw_reason/kyuushu_kyuuhai")
    data object KyuushuKyuuhai : RiichiExhaustiveDrawReasonDto

    /** 第一巡中四位玩家依序打出相同風牌的四風連打。 */
    @Serializable
    @SerialName("mahjongcraft:riichi/exhaustive_draw_reason/suufon_renda")
    data object SuufonRenda : RiichiExhaustiveDrawReasonDto

    /** 全場累計四次槓牌，且並非由同一玩家全數完成時發生的四槓散了。 */
    @Serializable
    @SerialName("mahjongcraft:riichi/exhaustive_draw_reason/suukan_nagare")
    data object SuukanNagare : RiichiExhaustiveDrawReasonDto

    /** 四位玩家都已宣告立直的四家立直。 */
    @Serializable
    @SerialName("mahjongcraft:riichi/exhaustive_draw_reason/suucha_riichi")
    data object SuuchaRiichi : RiichiExhaustiveDrawReasonDto

    /** 三家宣告榮和且多響政策指定以流局處理的三家和了原因。 */
    @Serializable
    @SerialName("mahjongcraft:riichi/exhaustive_draw_reason/sancha_hou")
    data object SanchaHou : RiichiExhaustiveDrawReasonDto

    /** 兩家宣告榮和且多響政策指定以流局處理的雙響流局原因。 */
    @Serializable
    @SerialName("mahjongcraft:riichi/exhaustive_draw_reason/double_ron_abort")
    data object DoubleRonAbort : RiichiExhaustiveDrawReasonDto
}
