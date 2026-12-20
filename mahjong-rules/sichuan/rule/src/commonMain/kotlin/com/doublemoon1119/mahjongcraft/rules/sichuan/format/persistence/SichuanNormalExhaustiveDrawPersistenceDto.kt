package com.doublemoon1119.mahjongcraft.rules.sichuan.format.persistence

import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanExhaustiveDrawReason
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** [SichuanExhaustiveDrawReason.Normal] 的 persistence DTO。 */
@Serializable
@SerialName("sichuan_normal_exhaustive_draw")
data object SichuanNormalExhaustiveDrawPersistenceDto
