package com.doublemoon1119.mahjongcraft.format.persistence.rule

import com.doublemoon1119.mahjongcraft.logic.rules.taiwan.TaiwanExhaustiveDrawReason
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * [TaiwanExhaustiveDrawReason] 的 persistence DTO。
 *
 * @property value 流局原因的穩定 persistence 值。
 */
@Serializable
@SerialName("taiwan_exhaustive_draw_reason")
data class TaiwanExhaustiveDrawReasonPersistenceDto(val value: TaiwanExhaustiveDrawReasonPersistenceValue)
