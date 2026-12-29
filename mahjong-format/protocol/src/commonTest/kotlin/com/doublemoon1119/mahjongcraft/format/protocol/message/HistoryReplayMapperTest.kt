package com.doublemoon1119.mahjongcraft.format.protocol.message

import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryQueryScope
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryReplayDiscard
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryReplayFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryReplayIdentity
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryReplayMeld
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryReplayPlayerIdentity
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryReplayPlayerState
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryReplayTileArea
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryReplayTileRemoval
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryReplayTransaction
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryReplayWinningHand
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundEvents
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundOutcome
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundPosition
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundState
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundStepFrame
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundTileCatalog
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundTotalRow
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryTileReference
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryTransitionDirective
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryWinDetailField
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryWinDetailValue
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryWinnerDetails
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailEntry
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementQuantity
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.DefaultNetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.toDto
import com.doublemoon1119.mahjongcraft.format.protocol.model.RuleDecisionTimingDto
import com.doublemoon1119.mahjongcraft.format.protocol.model.toDto
import com.doublemoon1119.mahjongcraft.format.protocol.snapshot.toDto
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileFaceView
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.table.MatchRoundPosition
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.logic.table.SettlementPaymentReason
import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPlacement
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPosition
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** 重播事件與桌況在網路格式與重播資料之間的轉換。 */
class HistoryReplayMapperTest {
    private val registries = DefaultNetworkDtoRegistries()

    /** 事件與桌況請求的每個欄位都轉進查詢請求，局內位置兩個方向都能轉換。 */
    @Test
    fun `round requests map every field and positions convert both ways`() {
        val matchId = Uuid.random()
        val events = HistoryRoundEventsRequestDto("events", matchId.toString(), HistoryQueryScopeDto.STRESS_TEST, roundNumber = 3, startTransactionIndex = 7, limit = 20).toDomain()
        val state = HistoryRoundStateRequestDto(
            requestId = "state",
            matchId = matchId.toString(),
            scope = HistoryQueryScopeDto.OWN,
            roundNumber = 2,
            position = HistoryRoundPositionDto.AfterTransaction(5),
            count = 4,
            includeStepFrames = true,
        ).toDomain()

        assertEquals(listOf(matchId, HistoryQueryScope.ALL, 3, 7, 20), listOf(events.matchId, events.scope, events.roundNumber, events.startTransactionIndex, events.limit))
        assertEquals(listOf(matchId, HistoryQueryScope.OWN, 2, 4, true), listOf(state.matchId, state.scope, state.roundNumber, state.count, state.includeStepFrames))
        assertEquals(HistoryRoundPosition.AfterTransaction(5), state.position)
        listOf(HistoryRoundPosition.Initial, HistoryRoundPosition.AfterTransaction(0), HistoryRoundPosition.AfterTransaction(9))
            .forEach { assertEquals(it, it.toDto().toDomain()) }
        assertFailsWith<IllegalArgumentException> {
            HistoryRoundEventsRequestDto("events", "not-a-uuid", HistoryQueryScopeDto.OWN, roundNumber = 1, startTransactionIndex = 0, limit = 1).toDomain()
        }
    }

    /** 每種重播事實都轉成同種網路事實，牌只以局內牌目錄的索引傳送。 */
    @Test
    fun `every replay fact kind maps with tile indices`() {
        val outcome = HistoryRoundOutcome(reasonId = "test:draw", beneficiarySeats = emptyList(), scoresBySeat = mapOf(0 to 100))
        val facts = listOf(
            HistoryReplayFact.KnownAction("known", 0, "discard", tiles(1), tiles(2, 3), "test:action"),
            HistoryReplayFact.ActionScored("scored", 1, "kan", null, "test:kan_payment", mapOf(1 to 300, 2 to -300), potDeposit = 0),
            HistoryReplayFact.Reaction("reaction", "pon", resolvedActorSeat = 2),
            HistoryReplayFact.RuleDecision("decision", RuleDecisionTiming.ROUND_START, "test:step", 1, "test:next", actorSeat = 3, optionId = "test:option", passed = false),
            HistoryReplayFact.TileReplacementRound("replacement", RuleDecisionTiming.ROUND_START, round = 2, removals = listOf(HistoryReplayTileRemoval(seat = 1, tiles = tiles(4, 5)))),
            HistoryReplayFact.DiceRolled("dice", rollIndex = 1, actorSeat = 0, dice = listOf(3, 6)),
            HistoryReplayFact.Completion("completion", null),
            HistoryReplayFact.Completion("completion", outcome),
            HistoryReplayFact.WinContinuation("continuation", roundContinues = true, revealsWinnerHands = false),
            HistoryReplayFact.RuleEffect("effect", "test:effect", outcome),
            HistoryReplayFact.RuleEffect("effect", "test:effect", null),
            HistoryReplayFact.Opaque("opaque", actorSeat = null, directTiles = tiles(6), revealedTiles = tiles(7)),
        )
        val outcomeDto = HistoryRoundOutcomeDto(
            reasonId = "test:draw",
            beneficiarySeats = emptyList(),
            scoresBySeat = mapOf(0 to 100),
            classification = null,
            responsibleSeats = emptyList(),
            transitionDirective = null,
            nextDealerSeat = null,
            scoreChangesBySeat = emptyMap(),
            winnerDetails = emptyList(),
            earlierWinnerSeats = emptyList(),
            winningTile = null,
            settlementStatusIdsBySeat = emptyMap(),
            paymentReasonsBySeat = emptyMap(),
            roundTotal = emptyList(),
        )

        val dto = events(facts).toDto(registries)

        assertEquals(
            expected = listOf(
                HistoryReplayFactDto.KnownAction("known", 0, "discard", listOf(1), listOf(2, 3), "test:action"),
                HistoryReplayFactDto.ActionScored("scored", 1, "kan", null, "test:kan_payment", mapOf(1 to 300, 2 to -300), 0),
                HistoryReplayFactDto.Reaction("reaction", "pon", 2),
                HistoryReplayFactDto.RuleDecision("decision", RuleDecisionTimingDto.ROUND_START, "test:step", 1, "test:next", actorSeat = 3, optionId = "test:option", passed = false),
                HistoryReplayFactDto.TileReplacementRound(
                    typeKey = "replacement",
                    timing = RuleDecisionTimingDto.ROUND_START,
                    round = 2,
                    removals = listOf(HistoryReplayFactDto.TileReplacementRound.Removal(seat = 1, tiles = listOf(4, 5))),
                ),
                HistoryReplayFactDto.DiceRolled("dice", 1, 0, listOf(3, 6)),
                HistoryReplayFactDto.Completion("completion", null),
                HistoryReplayFactDto.Completion("completion", outcomeDto),
                HistoryReplayFactDto.WinContinuation("continuation", roundContinues = true, revealsWinnerHands = false),
                HistoryReplayFactDto.RuleEffect("effect", "test:effect", outcomeDto),
                HistoryReplayFactDto.RuleEffect("effect", "test:effect", null),
                HistoryReplayFactDto.Opaque("opaque", null, listOf(6), listOf(7)),
            ),
            actual = dto.transactions.single().facts,
        )
        assertEquals(HistoryReplayTransactionDto(index = 4, occurredAtEpochMillis = 50L, isOpening = true, declaredTileCountAfter = 2, facts = dto.transactions.single().facts), dto.transactions.single())
        assertEquals(listOf(2, 9, 12), listOf(dto.roundNumber, dto.nextTransactionIndex, dto.transactionCount))
        assertEquals(CATALOG.map { it.toDto(registries) }, dto.tileCatalog)
        assertEquals(
            expected = HistoryReplayIdentityDto(MATCH_ID.toString(), VENUE_ID.toString(), listOf(HistoryReplayPlayerIdentityDto(0, PLAYER_ID.toString(), "test:ai"))),
            actual = dto.identity,
        )
    }

    /** 結算的每個欄位都轉進網路格式，包括三種換莊方式、三種和牌明細與和牌手牌。 */
    @Test
    fun `round outcome maps every field, transition and win detail kind`() {
        val face = TileFaceView(Tile.Numeric(Tile.Suit.Bamboo, 5))
        val outcome = HistoryRoundOutcome(
            reasonId = "test:win",
            beneficiarySeats = listOf(1),
            scoresBySeat = mapOf(0 to 24000, 1 to 26000),
            classification = RoundCompletionClassification.WIN,
            responsibleSeats = listOf(0),
            transitionDirective = HistoryTransitionDirective.PassTo(nextDealerSeat = 2),
            scoreChangesBySeat = mapOf(0 to -1000, 1 to 1000),
            winnerDetails = listOf(
                HistoryWinnerDetails(
                    seatIndex = 1,
                    detailFields = listOf(
                        HistoryWinDetailField("test:points", HistoryWinDetailValue.Quantities(listOf(WinSettlementQuantity("test:fan", 3)))),
                        HistoryWinDetailField(
                            id = "test:patterns",
                            value = HistoryWinDetailValue.Entries(
                                entries = listOf(
                                    WinSettlementDetailEntry("test:all_simples", quantity = WinSettlementQuantity("test:fan", 1), appliesToSomePayersOnly = true),
                                    WinSettlementDetailEntry("test:bonus", nameQuantity = WinSettlementQuantity("test:count", 2)),
                                ),
                            ),
                        ),
                        HistoryWinDetailField("test:faces", HistoryWinDetailValue.TileFaces(listOf(face))),
                    ),
                    hand = HistoryReplayWinningHand(standingTiles = tiles(1, 2), winningTile = HistoryTileReference(3)),
                ),
                HistoryWinnerDetails(seatIndex = 2, detailFields = emptyList(), hand = HistoryReplayWinningHand(standingTiles = tiles(4), winningTile = null)),
            ),
            earlierWinnerSeats = listOf(3),
            winningTile = HistoryTileReference(3),
            settlementStatusIdsBySeat = mapOf(1 to "test:won"),
            paymentReasonsBySeat = mapOf(0 to listOf(SettlementPaymentReason("test:deal_in", -1000))),
            roundTotal = listOf(HistoryRoundTotalRow(seatIndex = 0, previousScore = 25000, currentScore = 24000, lines = listOf(SettlementPaymentReason("test:deal_in", -1000)))),
        )

        val dto = outcomeDto(outcome)

        assertEquals(
            expected = HistoryRoundOutcomeDto(
                reasonId = "test:win",
                beneficiarySeats = listOf(1),
                scoresBySeat = mapOf(0 to 24000, 1 to 26000),
                classification = "WIN",
                responsibleSeats = listOf(0),
                transitionDirective = HistoryTransitionDirective.PASS_TO_TYPE_ID,
                nextDealerSeat = 2,
                scoreChangesBySeat = mapOf(0 to -1000, 1 to 1000),
                winnerDetails = listOf(
                    HistoryWinnerDetailsDto(
                        seatIndex = 1,
                        detailFields = listOf(
                            HistoryWinDetailFieldDto("test:points", HistoryWinDetailValueDto.Quantities(listOf(HistoryWinDetailQuantityDto("test:fan", 3)))),
                            HistoryWinDetailFieldDto(
                                id = "test:patterns",
                                value = HistoryWinDetailValueDto.Entries(
                                    entries = listOf(
                                        HistoryWinDetailValueDto.Entries.EntryDto("test:all_simples", HistoryWinDetailQuantityDto("test:fan", 1), null, appliesToSomePayersOnly = true),
                                        HistoryWinDetailValueDto.Entries.EntryDto("test:bonus", null, HistoryWinDetailQuantityDto("test:count", 2), appliesToSomePayersOnly = false),
                                    ),
                                ),
                            ),
                            HistoryWinDetailFieldDto("test:faces", HistoryWinDetailValueDto.TileFaces(listOf(face.toDto(registries)))),
                        ),
                        hand = HistoryReplayWinningHandDto(standingTiles = listOf(1, 2), winningTile = 3),
                    ),
                    HistoryWinnerDetailsDto(seatIndex = 2, detailFields = emptyList(), hand = HistoryReplayWinningHandDto(standingTiles = listOf(4), winningTile = null)),
                ),
                earlierWinnerSeats = listOf(3),
                winningTile = 3,
                settlementStatusIdsBySeat = mapOf(1 to "test:won"),
                paymentReasonsBySeat = mapOf(0 to listOf(HistoryPaymentReasonDto("test:deal_in", -1000))),
                roundTotal = listOf(HistoryRoundTotalRowDto(seat = 0, previousScore = 25000, currentScore = 24000, lines = listOf(HistoryPaymentReasonDto("test:deal_in", -1000)))),
            ),
            actual = dto,
        )
        listOf(HistoryTransitionDirective.RepeatDealer, HistoryTransitionDirective.PassToNextSeat).forEach { directive ->
            val mapped = outcomeDto(outcome.copy(transitionDirective = directive))
            assertEquals(directive.typeId, mapped.transitionDirective)
            assertNull(mapped.nextDealerSeat)
        }
        assertNull(outcomeDto(outcome.copy(winnerDetails = listOf(HistoryWinnerDetails(1, emptyList())))).winnerDetails.single().hand)
    }

    /** 桌況的玩家、牌山、擺放、姿勢與每一步畫面都轉進網路格式；每步只送出和開局牌目錄不同的牌面。 */
    @Test
    fun `round state maps players, wall, poses and step frames`() {
        val player = HistoryReplayPlayerState(
            initialSeatIndex = 1,
            handTiles = tiles(0, 1),
            melds = listOf(
                HistoryReplayMeld(
                    type = MeldType.Pon,
                    tiles = tiles(2, 3, 4),
                    sourceTile = HistoryTileReference(4),
                    sourceDirection = RelativeDirection.Left,
                    faceDownTileIds = setOf(HistoryTileReference(2)),
                    publiclyRevealedTileIds = setOf(HistoryTileReference(3)),
                ),
                HistoryReplayMeld(MeldType.ClosedKan, tiles(5), sourceTile = null, sourceDirection = null, faceDownTileIds = emptySet(), publiclyRevealedTileIds = emptySet()),
            ),
            lastDrawn = HistoryTileReference(1),
            discards = listOf(HistoryReplayDiscard(HistoryTileReference(6), isTaken = true, markers = setOf("test:riichi"), isDiscardedFromDraw = true)),
            score = 25000,
            seatWind = Wind.SOUTH,
            tileAreas = listOf(HistoryReplayTileArea("test:flowers", tiles(7))),
        )
        val placement = TileWallPlacement(TileWallPosition(side = 0, stack = 1, layer = 0))
        val state = state(players = listOf(player)).copy(
            wallTiles = tiles(8),
            reservedTiles = tiles(9),
            finishedPlayerSeats = setOf(2),
            hasPendingReaction = true,
            outcome = HistoryRoundOutcome("test:draw", emptyList(), emptyMap()),
            wallPlacements = mapOf(HistoryTileReference(8) to placement),
            discardOrder = tiles(6),
            tilePoses = mapOf(HistoryTileReference(6) to TilePose.FACE_UP),
            presentationNotes = "notes",
        )
        val changedFace = TileFaceView(Tile.Numeric(Tile.Suit.Dot, 9))
        val frameState = state.copy(
            tileCatalog = HistoryRoundTileCatalog(listOf(CATALOG[0], changedFace) + CATALOG.drop(2)),
            players = listOf(player.copy(handTiles = tiles(1), lastDrawn = null)),
            wallTiles = emptyList(),
            currentPlayerSeat = 2,
            wallPlacements = null,
            tilePoses = emptyMap(),
            presentationNotes = null,
        )

        val dto = state.copy(stepFrames = listOf(HistoryRoundStepFrame(frameState, sortedSeats = setOf(1)))).toDto(registries)

        assertEquals(
            expected = HistoryReplayPlayerStateDto(
                initialSeatIndex = 1,
                handTiles = listOf(0, 1),
                melds = listOf(
                    HistoryReplayMeldDto(
                        type = MeldType.Pon.toDto(),
                        tiles = listOf(2, 3, 4),
                        sourceTile = 4,
                        sourceDirection = RelativeDirection.Left.toDto(),
                        faceDownTileIds = setOf(2),
                        publiclyRevealedTileIds = setOf(3),
                    ),
                    HistoryReplayMeldDto(MeldType.ClosedKan.toDto(), listOf(5), sourceTile = null, sourceDirection = null, faceDownTileIds = emptySet(), publiclyRevealedTileIds = emptySet()),
                ),
                lastDrawn = 1,
                discards = listOf(HistoryReplayDiscardDto(6, isTaken = true, markers = setOf("test:riichi"), isDiscardedFromDraw = true)),
                score = 25000,
                seatWind = Wind.SOUTH.toDto(),
                tileAreas = listOf(HistoryReplayTileAreaDto("test:flowers", listOf(7))),
            ),
            actual = dto.players.single(),
        )
        assertEquals(HistoryRoundPositionDto.AfterTransaction(3), dto.position)
        assertEquals(listOf(listOf(8), listOf(9), listOf(6)), listOf(dto.wallTiles, dto.reservedTiles, dto.discardOrder))
        assertEquals(mapOf(8 to placement.toDto()), dto.wallPlacements)
        assertEquals(mapOf(6 to TilePose.FACE_UP.toDto()), dto.tilePoses)
        assertEquals(listOf(1, 0, 1), listOf(dto.currentPlayerSeat, dto.dealerSeat, dto.comboCount))
        assertEquals(Wind.EAST.toDto(), dto.prevalentWind)
        assertEquals(ROUND_POSITION.toDto(), dto.roundPosition)
        assertEquals(setOf(2), dto.finishedPlayerSeats)
        assertEquals(listOf(true, false), listOf(dto.hasPendingReaction, dto.hasPendingRobbingReaction))
        assertEquals("test:draw", dto.outcome?.reasonId)
        assertEquals("notes", dto.presentationNotes)

        val frame = dto.stepFrames.single()
        assertEquals(listOf(1), frame.players.single().handTiles)
        assertNull(frame.players.single().lastDrawn)
        assertEquals(emptyList(), frame.wallTiles)
        assertEquals(listOf(9), frame.reservedTiles)
        assertEquals(2, frame.currentPlayerSeat)
        assertNull(frame.wallPlacements)
        assertEquals(emptyMap(), frame.tilePoses)
        assertNull(frame.presentationNotes)
        assertEquals(setOf(1), frame.sortedSeats)
        assertEquals(mapOf(1 to changedFace.toDto(registries)), frame.tileFaces)
    }

    private fun outcomeDto(outcome: HistoryRoundOutcome): HistoryRoundOutcomeDto = (events(listOf(HistoryReplayFact.Completion("completion", outcome))).toDto(registries).transactions.single().facts.single() as HistoryReplayFactDto.Completion).outcome!!

    private fun events(facts: List<HistoryReplayFact>) = HistoryRoundEvents(
        identity = IDENTITY,
        roundNumber = 2,
        transactions = listOf(HistoryReplayTransaction(index = 4, occurredAtEpochMillis = 50L, isOpening = true, facts = facts, declaredTileCountAfter = 2)),
        nextTransactionIndex = 9,
        transactionCount = 12,
        tileCatalog = HistoryRoundTileCatalog(CATALOG),
    )

    private fun state(players: List<HistoryReplayPlayerState>) = HistoryRoundState(
        identity = IDENTITY,
        roundNumber = 1,
        position = HistoryRoundPosition.AfterTransaction(3),
        tileCatalog = HistoryRoundTileCatalog(CATALOG),
        players = players,
        wallTiles = emptyList(),
        reservedTiles = emptyList(),
        currentPlayerSeat = 1,
        dealerSeat = 0,
        prevalentWind = Wind.EAST,
        roundPosition = ROUND_POSITION,
        comboCount = 1,
        finishedPlayerSeats = emptySet(),
        hasPendingReaction = false,
        hasPendingRobbingReaction = false,
        outcome = null,
        wallPlacements = null,
        discardOrder = emptyList(),
        tilePoses = emptyMap(),
        presentationNotes = null,
    )

    private fun tiles(vararg indices: Int) = indices.map(::HistoryTileReference)

    private companion object {
        /** 測試用的對局識別碼。 */
        val MATCH_ID: Uuid = Uuid.random()

        /** 測試用的牌桌識別碼。 */
        val VENUE_ID: Uuid = Uuid.random()

        /** 測試用的玩家識別碼。 */
        val PLAYER_ID: Uuid = Uuid.random()

        /** 測試用的重播身分。 */
        val IDENTITY = HistoryReplayIdentity(MATCH_ID, VENUE_ID, listOf(HistoryReplayPlayerIdentity(0, PLAYER_ID, "test:ai")))

        /** 測試用的局內位置。 */
        val ROUND_POSITION = MatchRoundPosition(sequenceIndex = 0, prevalentWind = Wind.EAST, localRoundNumber = 1)

        /** 測試用的局內牌目錄，索引 0 到 9。 */
        val CATALOG: List<TileFaceView> = (1..9).map { TileFaceView(Tile.Numeric(Tile.Suit.Character, it)) } + TileFaceView(Tile.Numeric(Tile.Suit.Dot, 1))
    }
}
