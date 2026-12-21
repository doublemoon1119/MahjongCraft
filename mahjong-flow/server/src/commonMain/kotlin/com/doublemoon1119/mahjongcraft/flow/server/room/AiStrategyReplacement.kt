package com.doublemoon1119.mahjongcraft.flow.server.room

import kotlin.uuid.Uuid

/**
 * 一位 AI 因房間的規則改變而改用規則的預設策略。
 *
 * @property playerId AI 玩家的識別碼。
 * @property previousKey 不適用新規則的原策略。
 * @property newKey 改用的策略。
 */
data class AiStrategyReplacement(
    val playerId: Uuid,
    val previousKey: String,
    val newKey: String,
)
