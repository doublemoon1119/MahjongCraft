package com.doublemoon1119.mahjongcraft.rules.guobiao.format.protocol

import com.doublemoon1119.mahjongcraft.format.protocol.rule.ExtensionGameCommandDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 國標麻將補花命令的網路 DTO。 */
@Serializable
@SerialName("mahjongcraft:guobiao/game_command/reveal_flower")
data object GuobiaoRevealFlowerCommandDto : ExtensionGameCommandDto
