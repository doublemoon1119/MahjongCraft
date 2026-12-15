package com.doublemoon1119.mahjongcraft.format.persistence.component

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 只有存在與否、不附帶額外值的組件保存內容。 */
@Serializable
@SerialName("component_unit")
data object ComponentUnitPersistenceDto
