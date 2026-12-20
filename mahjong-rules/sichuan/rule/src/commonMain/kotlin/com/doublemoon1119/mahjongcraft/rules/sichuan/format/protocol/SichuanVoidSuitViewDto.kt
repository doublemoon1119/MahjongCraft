package com.doublemoon1119.mahjongcraft.rules.sichuan.format.protocol

import com.doublemoon1119.mahjongcraft.format.protocol.component.ComponentViewDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 公開的定缺花色。
 *
 * @property suit 定缺的花色。
 */
@Serializable
@SerialName("mahjongcraft:sichuan/player_view/void_suit")
data class SichuanVoidSuitViewDto(
    val suit: SichuanSuitDto,
) : ComponentViewDto
