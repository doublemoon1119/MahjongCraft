package com.doublemoon1119.mahjongcraft.rules.taiwan.format.protocol

import com.doublemoon1119.mahjongcraft.format.protocol.rule.ExtensionGameCommandDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 台灣麻將宣告聽牌命令的網路 DTO。
 *
 * @property tileId 宣告時打出的牌 ID。
 */
@Serializable
@SerialName("mahjongcraft:taiwan/game_command/declare_ready")
data class TaiwanDeclareReadyCommandDto(
    val tileId: String,
) : ExtensionGameCommandDto
