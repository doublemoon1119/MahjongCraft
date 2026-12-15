package com.doublemoon1119.mahjongcraft.platform.minecraft.decision

import kotlinx.serialization.Serializable

/**
 * 玩家右鍵受牌局管理的牌（例如自己回合直接點手牌捨牌）。
 *
 * 伺服器以實體、桌子、場次與牌核對被點的牌，並只在 [decisionKey] 仍是這位玩家目前的提示時派送；網路上晚到的舊點擊不套用到
 * 較新的決策。
 *
 * @property entityId 被點的牌實體 UUID 字串。
 * @property tableId 牌所屬麻將桌 UUID 字串。
 * @property matchId 牌所屬場次 UUID 字串。
 * @property tileId 牌的邏輯識別碼 UUID 字串。
 * @property decisionKey 點擊時客戶端這一桌的提示決策鍵。沒有提示時為空字串。
 */
@Serializable
data class ManagedTileClickDto(
    val entityId: String,
    val tableId: String,
    val matchId: String,
    val tileId: String,
    val decisionKey: String,
)
