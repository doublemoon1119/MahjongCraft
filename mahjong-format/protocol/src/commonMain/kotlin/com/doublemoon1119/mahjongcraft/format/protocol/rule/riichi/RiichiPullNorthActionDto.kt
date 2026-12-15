package com.doublemoon1119.mahjongcraft.format.protocol.rule.riichi

import com.doublemoon1119.mahjongcraft.format.protocol.rule.ExtensionGameActionDto
import kotlinx.serialization.Serializable

/** 三人日麻拔北動作的網路 DTO。 */
@Serializable
data object RiichiPullNorthActionDto : ExtensionGameActionDto
