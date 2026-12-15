package com.doublemoon1119.mahjongcraft.format.persistence.rule

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 日麻立直動作的 persistence payload。 */
@Serializable
@SerialName("riichi_game_action")
data object RiichiGameActionPersistenceDto
