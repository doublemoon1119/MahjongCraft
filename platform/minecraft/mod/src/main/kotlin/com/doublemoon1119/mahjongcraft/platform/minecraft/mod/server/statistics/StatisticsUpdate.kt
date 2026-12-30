package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.statistics

import kotlin.uuid.Uuid

/**
 * 一個規則的對局數據加入了打完的對局。
 *
 * @property matchId 加入的場次。由牌譜補算過去的對局時為 null。
 * @property ruleModuleId 規則模組 ID。
 * @property playerIds 有新對局的真人玩家。
 */
class StatisticsUpdate(
    val matchId: Uuid?,
    val ruleModuleId: String,
    val playerIds: Set<Uuid>,
)
