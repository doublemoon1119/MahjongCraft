package com.doublemoon1119.mahjongcraft.rules.sichuan.format.persistence

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 下一局莊家的 persistence DTO。
 *
 * @property playerId 下一局莊家的標準 UUID 字串。
 */
@Serializable
@SerialName("sichuan_next_dealer")
data class SichuanNextDealerPersistenceDto(val playerId: String)
