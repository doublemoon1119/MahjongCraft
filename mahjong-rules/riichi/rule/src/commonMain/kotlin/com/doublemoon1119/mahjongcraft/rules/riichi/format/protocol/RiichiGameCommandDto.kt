package com.doublemoon1119.mahjongcraft.rules.riichi.format.protocol

import com.doublemoon1119.mahjongcraft.format.protocol.rule.ExtensionGameCommandDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 日麻立直宣告命令的網路 DTO。
 *
 * @property tileId 宣告立直時打出的牌 ID。
 */
@Serializable
@SerialName("mahjongcraft:riichi/game_command/riichi")
data class RiichiGameCommandDto(
    val tileId: String,
) : ExtensionGameCommandDto
