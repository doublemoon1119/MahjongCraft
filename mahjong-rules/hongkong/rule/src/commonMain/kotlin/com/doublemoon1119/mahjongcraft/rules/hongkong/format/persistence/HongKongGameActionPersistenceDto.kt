package com.doublemoon1119.mahjongcraft.rules.hongkong.format.persistence

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 香港麻將擴充動作的 persistence DTO。 */
@Serializable
@SerialName("hongkong_game_action")
sealed interface HongKongGameActionPersistenceDto {
    /** 亮出花牌並補牌。 */
    @Serializable
    @SerialName("reveal_flower")
    data object RevealFlower : HongKongGameActionPersistenceDto
}
