package com.doublemoon1119.mahjongcraft.platform.minecraft.table.space

import kotlin.uuid.Uuid

/**
 * 一張桌子的一份桌中央預約，供開局擲骰期間不在桌中央擺放規則桌面物件。
 *
 * @property tableId 麻將桌 UUID。
 * @property matchId 預約所屬的場次。只有屬於場地目前場次的預約影響擺放。
 * @property reservationId 預約識別碼，在一個伺服器 session 內唯一，不同場次與開局不會重複。
 */
data class CenterReservation(val tableId: Uuid, val matchId: Uuid, val reservationId: Long)
