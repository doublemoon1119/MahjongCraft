package com.doublemoon1119.mahjongcraft.format.persistence.component

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 整數組件的保存資料，值域由正式組件定義驗證。
 *
 * @property value 完整整數值。
 */
@Serializable
@SerialName("component_int")
data class ComponentIntPersistenceDto(val value: Int)
