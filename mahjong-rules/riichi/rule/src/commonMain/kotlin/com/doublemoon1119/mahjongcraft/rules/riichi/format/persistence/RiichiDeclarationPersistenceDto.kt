package com.doublemoon1119.mahjongcraft.rules.riichi.format.persistence

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 立直宣告的保存資料。
 *
 * @property kind 立直種類名稱。
 * @property discardTileId 宣告捨牌的識別碼。
 * @property isIppatsu 是否仍在一發期限內。
 */
@Serializable
@SerialName("riichi_declaration")
data class RiichiDeclarationPersistenceDto(
    val kind: String,
    val discardTileId: String,
    val isIppatsu: Boolean,
)
