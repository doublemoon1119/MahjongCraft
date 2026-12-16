package com.doublemoon1119.mahjongcraft.rules.taiwan.format.persistence

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 台灣麻將擴充動作的 persistence payload。 */
@Serializable
@SerialName("taiwan_game_action")
sealed interface TaiwanGameActionPersistenceDto {
    /** 公開花牌並補牌。 */
    @Serializable
    @SerialName("reveal_flower")
    data object RevealFlower : TaiwanGameActionPersistenceDto

    /** 打出一張牌並宣告聽牌。 */
    @Serializable
    @SerialName("declare_ready")
    data object DeclareReady : TaiwanGameActionPersistenceDto
}
