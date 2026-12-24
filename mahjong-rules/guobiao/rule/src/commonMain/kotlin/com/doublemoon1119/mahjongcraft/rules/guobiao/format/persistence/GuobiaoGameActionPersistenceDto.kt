package com.doublemoon1119.mahjongcraft.rules.guobiao.format.persistence

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 國標麻將擴充動作的 persistence DTO。 */
@Serializable
@SerialName("guobiao_game_action")
sealed interface GuobiaoGameActionPersistenceDto {
    /** 亮出花牌並補牌。 */
    @Serializable
    @SerialName("reveal_flower")
    data object RevealFlower : GuobiaoGameActionPersistenceDto
}
