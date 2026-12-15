package com.doublemoon1119.mahjongcraft.format.persistence.component.internal

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 組件的布林值保存格式。
 *
 * @property value 明確保存的值，不使用預設值補寫遺漏欄位。
 */
@Serializable
@SerialName("component_boolean")
data class ComponentBooleanPersistenceDto(val value: Boolean)
