package com.doublemoon1119.mahjongcraft.rules.riichi.format.protocol

import com.doublemoon1119.mahjongcraft.format.protocol.rule.ExtensionGameCommandDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 三人日麻拔北命令的網路 DTO。 */
@Serializable
@SerialName("mahjongcraft:riichi/game_command/pull_north")
data object RiichiPullNorthCommandDto : ExtensionGameCommandDto
