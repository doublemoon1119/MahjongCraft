package com.doublemoon1119.mahjongcraft.format.protocol.component.platform

import com.doublemoon1119.mahjongcraft.format.protocol.component.ComponentViewDto
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
/** 只隨已獲准的牌面傳送的透明牌特性。 */
@Serializable
@SerialName("mahjongcraft:tile_view/transparent")
@MahjongCraftPlatformApi
data object TransparentTileViewDto : ComponentViewDto
