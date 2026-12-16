package com.doublemoon1119.mahjongcraft.rules.riichi.format.protocol

import com.doublemoon1119.mahjongcraft.format.protocol.component.ComponentViewDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 只向已成立永久振聽的玩家本人交付的標記。 */
@Serializable
@SerialName("mahjongcraft:riichi/player_view/permanent_furiten")
data object RiichiPermanentFuritenViewDto : ComponentViewDto
