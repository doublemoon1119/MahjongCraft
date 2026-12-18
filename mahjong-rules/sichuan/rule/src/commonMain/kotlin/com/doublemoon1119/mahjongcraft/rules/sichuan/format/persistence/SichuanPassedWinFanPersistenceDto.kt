package com.doublemoon1119.mahjongcraft.rules.sichuan.format.persistence

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 放過和牌時記下的番數的 persistence DTO。
 *
 * @property fan 放過的最高番數。
 */
@Serializable
@SerialName("sichuan_passed_win_fan")
data class SichuanPassedWinFanPersistenceDto(val fan: Int)
