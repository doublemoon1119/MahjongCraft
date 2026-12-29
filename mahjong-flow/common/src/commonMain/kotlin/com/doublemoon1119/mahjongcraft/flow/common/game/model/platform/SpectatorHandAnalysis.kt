package com.doublemoon1119.mahjongcraft.flow.common.game.model.platform

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import kotlin.uuid.Uuid

/**
 * 旁觀者看得到各家手牌時，各家聽的牌與會放銃的牌。
 *
 * @property readiness 已經聽牌的各家目前的手牌分析，剩餘張數依那一家自己看得到的牌計算。沒有聽牌的玩家不包含在內。
 * @property dealInTileIds 各家手牌中，現在打出會讓別家和牌的牌。
 */
@MahjongCraftPlatformApi
data class SpectatorHandAnalysis(
    val readiness: Map<Uuid, HandReadinessSnapshot>,
    val dealInTileIds: Set<Uuid>,
)
