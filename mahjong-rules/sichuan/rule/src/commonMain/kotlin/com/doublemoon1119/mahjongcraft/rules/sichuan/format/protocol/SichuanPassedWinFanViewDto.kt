package com.doublemoon1119.mahjongcraft.rules.sichuan.format.protocol

import com.doublemoon1119.mahjongcraft.format.protocol.component.ComponentViewDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 只交付本人的過水番數：放過和牌後、到下次摸牌前，放過的最高番數。
 *
 * @property fan 放過的最高番數。
 */
@Serializable
@SerialName("mahjongcraft:sichuan/player_view/passed_win_fan")
data class SichuanPassedWinFanViewDto(
    val fan: Int,
) : ComponentViewDto
