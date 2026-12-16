package com.doublemoon1119.mahjongcraft.rules.riichi.format.protocol

import com.doublemoon1119.mahjongcraft.format.protocol.rule.GameLengthDto
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiGameLength
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** [RiichiGameLength] 的網路 DTO。 */
@Serializable
@SerialName("riichi_game_length")
sealed interface RiichiGameLengthDto : GameLengthDto {
    /** 一局，總計一局。 */
    @Serializable
    @SerialName("mahjongcraft:riichi/game_length/one_game")
    data object OneGame : RiichiGameLengthDto

    /** 東風戰，總計四局。 */
    @Serializable
    @SerialName("mahjongcraft:riichi/game_length/east")
    data object East : RiichiGameLengthDto

    /** 半莊（東南風），總計八局。 */
    @Serializable
    @SerialName("mahjongcraft:riichi/game_length/two_winds")
    data object TwoWinds : RiichiGameLengthDto
}
