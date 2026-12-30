package com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import kotlin.uuid.Uuid

/**
 * 開局時在座位上的玩家。
 *
 * @property playerId 玩家 UUID。
 * @property isAi 開局時是否由 AI 操控。真人玩家中途改由 AI 代打時不改變。
 */
@MahjongCraftPlatformApi
data class StatisticsParticipant(val playerId: Uuid, val isAi: Boolean)
