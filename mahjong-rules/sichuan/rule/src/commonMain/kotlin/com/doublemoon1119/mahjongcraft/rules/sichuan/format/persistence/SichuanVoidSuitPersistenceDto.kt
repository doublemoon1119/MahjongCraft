package com.doublemoon1119.mahjongcraft.rules.sichuan.format.persistence

import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.SuitPersistenceDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 定缺花色的 persistence DTO。
 *
 * @property suit 定缺的花色。
 */
@Serializable
@SerialName("sichuan_void_suit")
data class SichuanVoidSuitPersistenceDto(val suit: SuitPersistenceDto)
