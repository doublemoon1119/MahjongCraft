package com.doublemoon1119.mahjongcraft.rules.guobiao.format.protocol

import com.doublemoon1119.mahjongcraft.format.protocol.rule.ExtensionGameActionDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 國標麻將擴充動作的網路 DTO。 */
@Serializable
@SerialName("guobiao_game_action")
sealed interface GuobiaoGameActionDto : ExtensionGameActionDto {
    /** 亮出花牌並補牌。 */
    @Serializable
    @SerialName("mahjongcraft:guobiao/game_action/reveal_flower")
    data object RevealFlower : GuobiaoGameActionDto
}
