package com.doublemoon1119.mahjongcraft.rules.riichi.format.persistence

import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiExhaustiveDrawReason
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * [RiichiExhaustiveDrawReason] 的 persistence DTO。
 *
 * @property value 流局原因的穩定 persistence 值。
 */
@Serializable
@SerialName("riichi_exhaustive_draw_reason")
data class RiichiExhaustiveDrawReasonPersistenceDto(val value: RiichiExhaustiveDrawReasonPersistenceValue)
