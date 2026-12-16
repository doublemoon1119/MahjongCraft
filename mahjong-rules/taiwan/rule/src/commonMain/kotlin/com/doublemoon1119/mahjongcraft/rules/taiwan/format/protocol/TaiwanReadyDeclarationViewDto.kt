package com.doublemoon1119.mahjongcraft.rules.taiwan.format.protocol

import com.doublemoon1119.mahjongcraft.format.protocol.component.ComponentViewDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 公開的宣告聽牌。
 *
 * @property kind 宣告種類名稱。
 */
@Serializable
@SerialName("mahjongcraft:taiwan/player_view/ready_declaration")
data class TaiwanReadyDeclarationViewDto(
    val kind: String,
) : ComponentViewDto
