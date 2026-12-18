package com.doublemoon1119.mahjongcraft.rules.sichuan.format.persistence

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 這一局槓錢紀錄的 persistence DTO。
 *
 * @property payments 依收付順序排列的槓錢。
 */
@Serializable
@SerialName("sichuan_kan_payments")
data class SichuanKanPaymentsPersistenceDto(val payments: List<SichuanKanPaymentPersistenceDto>)
