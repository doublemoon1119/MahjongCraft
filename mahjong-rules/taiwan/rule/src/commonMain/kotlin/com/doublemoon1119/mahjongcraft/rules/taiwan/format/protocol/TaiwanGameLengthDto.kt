package com.doublemoon1119.mahjongcraft.rules.taiwan.format.protocol

import com.doublemoon1119.mahjongcraft.format.protocol.rule.GameLengthDto
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanGameLength
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** [TaiwanGameLength] 的網路 DTO。 */
@Serializable
@SerialName("taiwan_game_length")
sealed interface TaiwanGameLengthDto : GameLengthDto {
    /** 一局，總計一局。 */
    @Serializable
    @SerialName("mahjongcraft:taiwan/game_length/one_game")
    data object OneGame : TaiwanGameLengthDto

    /** 東風戰，總計四局。 */
    @Serializable
    @SerialName("mahjongcraft:taiwan/game_length/east")
    data object East : TaiwanGameLengthDto

    /** 東南風，總計八局。 */
    @Serializable
    @SerialName("mahjongcraft:taiwan/game_length/two_winds")
    data object TwoWinds : TaiwanGameLengthDto

    /** 東南西北風，總計十六局。 */
    @Serializable
    @SerialName("mahjongcraft:taiwan/game_length/four_winds")
    data object FourWinds : TaiwanGameLengthDto
}
