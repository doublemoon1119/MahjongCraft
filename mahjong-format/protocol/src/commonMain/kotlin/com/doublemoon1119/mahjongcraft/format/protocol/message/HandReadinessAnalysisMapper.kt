package com.doublemoon1119.mahjongcraft.format.protocol.message

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.HandReadinessSnapshot
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.SpectatorHandAnalysis
import com.doublemoon1119.mahjongcraft.format.protocol.model.toDomain
import com.doublemoon1119.mahjongcraft.logic.judgment.HandReadinessAnalysis
import com.doublemoon1119.mahjongcraft.logic.judgment.WaitingTileAvailability

/**
 * 收到的目前手牌分析轉回領域模型。
 *
 * @return 手牌分析與它所屬的規則模組。
 */
fun HandReadinessAnalysisDto.toDomain(): HandReadinessSnapshot = HandReadinessSnapshot(
    ruleModuleId = ruleModuleId,
    analysis = HandReadinessAnalysis(
        waitingTiles = waitingTiles.map { waiting ->
            WaitingTileAvailability(tile = waiting.tile.toDomain(), remainingCount = waiting.remainingCount, winAvailability = waiting.winAvailability)
        },
        statusIndicatorId = statusIndicatorId,
    ),
)

/**
 * 收到的各家聽牌與放銃牌轉回領域模型。
 *
 * @return 各家的手牌分析與會放銃的牌。
 */
fun SpectatorHandAnalysisDto.toDomain(): SpectatorHandAnalysis = SpectatorHandAnalysis(
    readiness = readiness.entries.associate { (playerId, analysis) -> parseCanonicalUuid(playerId) to analysis.toDomain() },
    dealInTileIds = dealInTileIds.mapTo(mutableSetOf(), ::parseCanonicalUuid),
)
