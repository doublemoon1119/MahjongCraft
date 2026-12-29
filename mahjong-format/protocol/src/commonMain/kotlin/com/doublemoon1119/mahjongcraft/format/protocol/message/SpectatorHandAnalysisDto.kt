package com.doublemoon1119.mahjongcraft.format.protocol.message

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 只送給看得到各家手牌的旁觀者的各家聽牌與放銃牌。
 *
 * @property readiness 已經聽牌的各家目前的手牌分析，以玩家 UUID 字串為鍵。
 * @property dealInTileIds 現在打出會讓別家和牌的手牌的 UUID 字串。
 */
@Serializable
@SerialName("spectator_hand_analysis")
data class SpectatorHandAnalysisDto(
    val readiness: Map<String, HandReadinessAnalysisDto>,
    val dealInTileIds: List<String>,
)
