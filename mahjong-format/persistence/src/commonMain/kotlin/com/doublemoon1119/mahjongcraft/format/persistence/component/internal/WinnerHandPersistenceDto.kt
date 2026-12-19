package com.doublemoon1119.mahjongcraft.format.persistence.component.internal

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 贏家手牌擺法與公開範圍的保存格式。
 *
 * @property pose 擺法名稱。
 * @property audience 公開範圍名稱。
 */
@Serializable
@SerialName("winner_hand")
data class WinnerHandPersistenceDto(val pose: String, val audience: String)
