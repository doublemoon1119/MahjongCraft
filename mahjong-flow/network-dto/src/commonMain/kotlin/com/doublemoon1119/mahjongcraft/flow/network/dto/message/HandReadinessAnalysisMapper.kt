package com.doublemoon1119.mahjongcraft.flow.network.dto.message

import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.HandReadinessSnapshot
import com.doublemoon1119.mahjongcraft.flow.network.dto.model.toDomain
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
