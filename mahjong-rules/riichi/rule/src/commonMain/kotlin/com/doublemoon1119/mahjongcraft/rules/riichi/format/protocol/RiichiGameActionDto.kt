package com.doublemoon1119.mahjongcraft.rules.riichi.format.protocol

import com.doublemoon1119.mahjongcraft.format.protocol.rule.ExtensionGameActionDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 日麻立直動作的網路 DTO。 */
@Serializable
@SerialName("mahjongcraft:riichi/game_action/riichi")
data object RiichiGameActionDto : ExtensionGameActionDto
