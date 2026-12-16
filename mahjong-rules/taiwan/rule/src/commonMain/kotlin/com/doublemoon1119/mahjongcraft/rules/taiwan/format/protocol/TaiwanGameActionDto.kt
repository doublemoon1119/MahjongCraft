package com.doublemoon1119.mahjongcraft.rules.taiwan.format.protocol

import com.doublemoon1119.mahjongcraft.format.protocol.rule.ExtensionGameActionDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 台灣麻將擴充動作的網路 DTO。 */
@Serializable
@SerialName("taiwan_game_action")
sealed interface TaiwanGameActionDto : ExtensionGameActionDto {
    /** 公開花牌並補牌。 */
    @Serializable
    @SerialName("mahjongcraft:taiwan/game_action/reveal_flower")
    data object RevealFlower : TaiwanGameActionDto

    /** 打出一張牌並宣告聽牌。 */
    @Serializable
    @SerialName("mahjongcraft:taiwan/game_action/declare_ready")
    data object DeclareReady : TaiwanGameActionDto
}
