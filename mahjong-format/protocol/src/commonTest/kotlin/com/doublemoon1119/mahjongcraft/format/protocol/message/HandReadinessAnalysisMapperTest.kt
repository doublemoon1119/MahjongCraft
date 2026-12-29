package com.doublemoon1119.mahjongcraft.format.protocol.message

import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.HandReadinessSnapshot
import com.doublemoon1119.mahjongcraft.format.protocol.model.SuitDto
import com.doublemoon1119.mahjongcraft.format.protocol.model.TileDto
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.judgment.HandReadinessAnalysis
import com.doublemoon1119.mahjongcraft.logic.judgment.WaitingTileAvailability
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/** 手牌分析 DTO 轉回領域模型時，每個欄位都照原值保留。 */
class HandReadinessAnalysisMapperTest {
    /** 規則模組、狀態標示與每張待牌的牌、剩餘張數與和牌資格都照原值轉換。 */
    @Test
    fun `every field maps to the domain snapshot`() {
        val dto = HandReadinessAnalysisDto(
            ruleModuleId = "mahjongcraft:riichi",
            waitingTiles = listOf(
                WaitingTileAvailabilityDto(tile = TileDto.Numeric(SuitDto.DOT, 3), remainingCount = 2, winAvailability = "example:win"),
                WaitingTileAvailabilityDto(tile = TileDto.Honor.East, remainingCount = 0, winAvailability = "example:no_yaku"),
            ),
            statusIndicatorId = "example:ready",
        )

        val expected = HandReadinessSnapshot(
            ruleModuleId = "mahjongcraft:riichi",
            analysis = HandReadinessAnalysis(
                waitingTiles = listOf(
                    WaitingTileAvailability(tile = Tile.Numeric(Tile.Suit.Dot, 3), remainingCount = 2, winAvailability = "example:win"),
                    WaitingTileAvailability(tile = Tile.Honor.East, remainingCount = 0, winAvailability = "example:no_yaku"),
                ),
                statusIndicatorId = "example:ready",
            ),
        )
        assertEquals(expected, dto.toDomain())
        assertEquals(null, dto.copy(statusIndicatorId = null).toDomain().analysis.statusIndicatorId)
    }

    /** 各家的分析依玩家轉換，會放銃的牌保留識別碼。 */
    @Test
    fun `spectator analysis maps players and tiles`() {
        val playerId = Uuid.random()
        val tileId = Uuid.random()
        val analysis = HandReadinessAnalysisDto(ruleModuleId = "mahjongcraft:riichi", waitingTiles = emptyList(), statusIndicatorId = "example:ready")

        val domain = SpectatorHandAnalysisDto(readiness = mapOf(playerId.toString() to analysis), dealInTileIds = listOf(tileId.toString())).toDomain()

        assertEquals(mapOf(playerId to analysis.toDomain()), domain.readiness)
        assertEquals(setOf(tileId), domain.dealInTileIds)
    }
}
