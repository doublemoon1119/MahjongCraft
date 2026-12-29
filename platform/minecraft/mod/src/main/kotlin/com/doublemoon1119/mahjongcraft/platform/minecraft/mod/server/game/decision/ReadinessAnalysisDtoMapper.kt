package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.decision

import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.SpectatorHandAnalysis
import com.doublemoon1119.mahjongcraft.format.protocol.message.DiscardReadinessAnalysisDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HandReadinessAnalysisDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.SpectatorHandAnalysisDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.WaitingTileAvailabilityDto
import com.doublemoon1119.mahjongcraft.format.protocol.model.toDto
import com.doublemoon1119.mahjongcraft.logic.judgment.DiscardReadinessAnalysis
import com.doublemoon1119.mahjongcraft.logic.judgment.HandReadinessAnalysis
import com.doublemoon1119.mahjongcraft.logic.judgment.WaitingTileAvailability
import kotlin.uuid.Uuid

/** 將規則中立的手牌分析轉為私人同步資料。 */
class ReadinessAnalysisDtoMapper {
    /**
     * 轉換一份假想捨牌後的分析。
     *
     * @param analysis 捨牌後的等待牌分析。
     * @return 可傳送給該玩家的分析 DTO。
     */
    fun toDto(analysis: DiscardReadinessAnalysis): DiscardReadinessAnalysisDto = DiscardReadinessAnalysisDto(
        discardTileId = analysis.discardTileId.toString(),
        waitingTiles = analysis.waitingTiles.map(::toDto),
        statusIndicatorId = analysis.statusIndicatorId,
    )

    /**
     * 轉換一份目前手牌分析。
     *
     * @param ruleModuleId 對局採用的規則模組識別碼。
     * @param analysis 目前手牌的等待牌分析。
     * @return 可傳送給該玩家的分析 DTO。
     */
    fun toDto(ruleModuleId: String, analysis: HandReadinessAnalysis): HandReadinessAnalysisDto = HandReadinessAnalysisDto(
        ruleModuleId = ruleModuleId,
        waitingTiles = analysis.waitingTiles.map(::toDto),
        statusIndicatorId = analysis.statusIndicatorId,
    )

    /**
     * 轉換旁觀者可以看到的各家聽牌與放銃牌。
     *
     * @param analysis 各家的分析。
     * @return 可傳送給旁觀者的分析 DTO。
     */
    fun toDto(analysis: SpectatorHandAnalysis): SpectatorHandAnalysisDto = SpectatorHandAnalysisDto(
        readiness = analysis.readiness.entries.associate { (playerId, readiness) -> playerId.toString() to toDto(readiness.ruleModuleId, readiness.analysis) },
        dealInTileIds = analysis.dealInTileIds.map(Uuid::toString),
    )

    /**
     * 將一種等待牌的可用狀態轉為同步 DTO。
     *
     * @param availability 一種等待牌及其可用張數、胡牌狀態。
     * @return 網路同步用的等待牌 DTO。
     */
    private fun toDto(availability: WaitingTileAvailability): WaitingTileAvailabilityDto = WaitingTileAvailabilityDto(
        tile = availability.tile.toDto(),
        remainingCount = availability.remainingCount,
        winAvailability = availability.winAvailability,
    )
}
