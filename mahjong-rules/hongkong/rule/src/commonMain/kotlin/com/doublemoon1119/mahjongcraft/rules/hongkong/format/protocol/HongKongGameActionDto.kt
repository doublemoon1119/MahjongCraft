package com.doublemoon1119.mahjongcraft.rules.hongkong.format.protocol

import com.doublemoon1119.mahjongcraft.format.protocol.rule.ExtensionGameActionDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 香港麻將擴充動作的網路 DTO。 */
@Serializable
@SerialName("hongkong_game_action")
sealed interface HongKongGameActionDto : ExtensionGameActionDto {
    /** 亮出花牌並補牌。 */
    @Serializable
    @SerialName("mahjongcraft:hongkong/game_action/reveal_flower")
    data object RevealFlower : HongKongGameActionDto
}
