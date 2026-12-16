package com.doublemoon1119.mahjongcraft.rules.riichi.format.protocol

import com.doublemoon1119.mahjongcraft.format.protocol.component.ComponentViewDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 只隨已獲准的牌面傳送的赤寶牌特性。 */
@Serializable
@SerialName("mahjongcraft:riichi/tile_view/red_dora")
data object RiichiRedDoraViewDto : ComponentViewDto
