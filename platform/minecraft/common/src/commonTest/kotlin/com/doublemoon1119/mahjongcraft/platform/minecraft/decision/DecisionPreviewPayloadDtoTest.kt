package com.doublemoon1119.mahjongcraft.platform.minecraft.decision

import com.doublemoon1119.mahjongcraft.format.protocol.message.DiscardReadinessAnalysisDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.WaitingTileAvailabilityDto
import com.doublemoon1119.mahjongcraft.format.protocol.model.SuitDto
import com.doublemoon1119.mahjongcraft.format.protocol.model.TileDto
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** [DecisionPreviewPayloadDto] 與 [ObserverDecisionPayloadDto] 的 JSON 契約測試。 */
class DecisionPreviewPayloadDtoTest {
    /** 比照一般動作計時的規則選擇具有固定的網路列舉值。 */
    @Test
    fun `rule action phase keeps its wire value`() {
        assertEquals(
            expected = "\"RULE_ACTION\"",
            actual = Json.encodeToString(PlayerDecisionPhaseDto.serializer(), PlayerDecisionPhaseDto.RULE_ACTION),
        )
    }

    /** 驗證有效與停止的預覽，以及觀察者的決策元件都可完整來回。 */
    @Test
    fun `test active and stopped payloads round-trip`() {
        val previewId = Uuid.random().toString()
        val status = DecisionTimerStatusDto(
            phase = PlayerDecisionPhaseDto.OWN_TURN,
            baseRemaining = 4_000.milliseconds,
            reserveRemaining = 20_000.milliseconds,
            pace = 0.25,
            prompt = PlayerDecisionPromptDto(
                matchId = null,
                decisionKey = "game:player:own-turn:tile",
                actions = listOf(
                    PlayerDecisionActionDto(
                        token = "chi",
                        actionId = "mahjongcraft:chi",
                        referenceTileAssetKey = "m3",
                        previewTileAssetKeys = listOf("m1", "m2", "m3"),
                        claimedTileIndex = 2,
                        tileSelection = null,
                    ),
                    PlayerDecisionActionDto(
                        token = "riichi",
                        actionId = "mahjongcraft:riichi",
                        previewTileAssetKeys = listOf("m1"),
                        tileSelection = PlayerDecisionActionTileSelectionDto(
                            eligibleTileIds = listOf(Uuid.random().toString()),
                            minCount = 1,
                            maxCount = 1,
                            discardAnalyses = listOf(
                                element = DiscardReadinessAnalysisDto(
                                    discardTileId = Uuid.random().toString(),
                                    waitingTiles = listOf(
                                        element = WaitingTileAvailabilityDto(
                                            tile = TileDto.Numeric(SuitDto.DOT, 5),
                                            remainingCount = 2,
                                            winAvailability = "mahjongcraft:win_available",
                                        ),
                                    ),
                                    statusIndicatorId = null,
                                ),
                            ),
                        ),
                        referenceTileAssetKey = null,
                        claimedTileIndex = null,
                    ),
                ),
                triggerTileAssetKey = "m3",
                triggerPlayerId = Uuid.random().toString(),
                triggerPlayerName = "AI 1",
                triggerPlayerRelation = DecisionPlayerRelationDto.LEFT,
                triggerActionId = "mahjongcraft:discard",
                discardAnalyses = listOf(
                    element = DiscardReadinessAnalysisDto(
                        discardTileId = Uuid.random().toString(),
                        waitingTiles = listOf(
                            element = WaitingTileAvailabilityDto(
                                tile = TileDto.Honor.Red,
                                remainingCount = 3,
                                winAvailability = "mahjongcraft:win_tsumo_only",
                            ),
                        ),
                        statusIndicatorId = "mahjongcraft:discard_furiten",
                    ),
                ),
                ruleModuleId = null,
                ruleDecision = null,
                undiscardableTileIds = emptyList(),
            ),
        )
        val previews = listOf(DecisionPreviewPayloadDto(previewId, status), DecisionPreviewPayloadDto(previewId, null))
        val decisions = listOf(
            ObserverDecisionPayloadDto(venueId = previewId, epoch = 3L, decision = ObserverDecisionDto.Active(status)),
            ObserverDecisionPayloadDto(venueId = previewId, epoch = 4L, decision = ObserverDecisionDto.None),
        )

        previews.forEach { payload ->
            val encoded = Json.encodeToString(DecisionPreviewPayloadDto.serializer(), payload)
            assertEquals(payload, Json.decodeFromString(DecisionPreviewPayloadDto.serializer(), encoded))
        }
        decisions.forEach { payload ->
            val encoded = Json.encodeToString(ObserverDecisionPayloadDto.serializer(), payload)
            assertEquals(payload, Json.decodeFromString(ObserverDecisionPayloadDto.serializer(), encoded))
        }
    }

    /** 倒數速率為負數或不是有限數的內容不能建立，也不能解碼。 */
    @Test
    fun `a negative or non finite pace is rejected when decoding`() {
        listOf(-0.5, Double.NaN, Double.POSITIVE_INFINITY).forEach { pace ->
            assertFailsWith<IllegalArgumentException> { DecisionTimerStatusDto(PlayerDecisionPhaseDto.OWN_TURN, 1.seconds, 1.seconds, pace, prompt = null) }
        }
        val valid = Json.encodeToString(DecisionTimerStatusDto.serializer(), DecisionTimerStatusDto(PlayerDecisionPhaseDto.OWN_TURN, 1.seconds, 1.seconds, 1.0, prompt = null))
        assertFailsWith<IllegalArgumentException> { Json.decodeFromString(DecisionTimerStatusDto.serializer(), valid.replace("\"pace\":1.0", "\"pace\":-1.0")) }
    }

    /** 驗證封包寫出每個欄位，且欄位名稱與列舉值固定。 */
    @Test
    fun `test payload keeps its wire field names`() {
        val payload = DecisionPreviewPayloadDto(
            previewId = "game",
            status = DecisionTimerStatusDto(
                phase = PlayerDecisionPhaseDto.OWN_TURN,
                baseRemaining = 1_000.milliseconds,
                reserveRemaining = 2_000.milliseconds,
                pace = 1.0,
                prompt = PlayerDecisionPromptDto(
                    matchId = null,
                    decisionKey = "key",
                    actions = listOf(PlayerDecisionActionDto(token = "pass", actionId = "mahjongcraft:pass", referenceTileAssetKey = null, previewTileAssetKeys = emptyList(), claimedTileIndex = null, tileSelection = null)),
                    triggerPlayerRelation = DecisionPlayerRelationDto.ACROSS,
                    ruleModuleId = null,
                    triggerTileAssetKey = null,
                    triggerPlayerId = null,
                    triggerPlayerName = null,
                    triggerActionId = null,
                    ruleDecision = null,
                    discardAnalyses = emptyList(),
                    undiscardableTileIds = emptyList(),
                ),
            ),
        )

        assertEquals(
            expected = """{"previewId":"game","status":{"phase":"OWN_TURN","baseRemaining":"PT1S","reserveRemaining":"PT2S","pace":1.0,""" +
                """"prompt":{"decisionKey":"key","matchId":null,"ruleModuleId":null,""" +
                """"actions":[{"token":"pass","actionId":"mahjongcraft:pass","referenceTileAssetKey":null,"previewTileAssetKeys":[],""" +
                """"claimedTileIndex":null,"tileSelection":null}],""" +
                """"triggerTileAssetKey":null,"triggerPlayerId":null,"triggerPlayerName":null,"triggerPlayerRelation":"ACROSS",""" +
                """"triggerActionId":null,"ruleDecision":null,"discardAnalyses":[],"undiscardableTileIds":[]}}}""",
            actual = Json.encodeToString(DecisionPreviewPayloadDto.serializer(), payload),
        )
    }
}
