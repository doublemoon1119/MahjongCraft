package com.doublemoon1119.mahjongcraft.flow.server.game.history.replay

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryActionResult
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryTableResult
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryTileAudience
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryTilePresentation
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryWinDetails
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryFactTypeKeys
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryOutboxEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryQueryLimits
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryActionTypeKeys
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryReplayFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundEvents
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundPosition
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundState
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundTotalRow
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryWinDetailValue
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.model.TileReplacementRemoval
import com.doublemoon1119.mahjongcraft.flow.common.game.model.TileReplacementRound
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundDirective
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailEntry
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailField
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailValue
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementQuantity
import com.doublemoon1119.mahjongcraft.format.persistence.history.HistoryRecordingPersistenceMapper
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.CompactReplayCodec
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.CompactReplayDictionary
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.CompactReplayRoundReader
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayPresentationNotes
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayReadDiagnostics
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayReadError
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayReadLimits
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayReadResult
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileFaceView
import com.doublemoon1119.mahjongcraft.logic.base.TileTypeId
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.component.ComponentViewSet
import com.doublemoon1119.mahjongcraft.logic.table.DiscardPile.DiscardEntry
import com.doublemoon1119.mahjongcraft.logic.table.MatchRoundPosition
import com.doublemoon1119.mahjongcraft.logic.table.PlayerTileAreas
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionSummary
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.logic.table.RoundTotal
import com.doublemoon1119.mahjongcraft.logic.table.RoundTotalPlayer
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionDirective
import com.doublemoon1119.mahjongcraft.logic.table.SettlementPaymentReason
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.logic.table.setup.platform.GameInitializer
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDiscardComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDiscardPile
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiHistoryDiscardMarkerIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiPlayerTileAreaIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.threeplayer.ThreePlayerRiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.tile.RiichiTileComponentViews
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.tile.RiichiTileValues
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.riichiDeclarationComponents
import com.doublemoon1119.mahjongcraft.rules.testing.bundledPersistenceRegistries
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeMeldFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.testRoundRandomness
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證精簡 Replay 讀取器以正式編碼器產生的文件重建局內資料。 */
class CompactReplayRoundReaderGenuineTest {
    /** 保存時間可倒退或相同，但不允許整數溢位或行為者數量失配。 */
    @Test
    fun `reader validates transaction actors and safe timestamp arithmetic`() = runTest {
        val fixture = fixture()
        val content = CompactReplayDictionary.decode(fixture.document.getValue("payload").jsonObject).jsonObject
        val rounds = content.getValue("rounds").jsonArray
        val round = rounds.first().jsonObject
        val transactions = round.getValue("transactions").jsonArray

        /**
         * 替換一筆交易欄位，保留正式格式其餘內容。
         *
         * @param index 交易索引。
         * @param fields 替換欄位。
         * @return 故意變更的文件。
         */
        fun changed(index: Int, fields: Map<String, JsonElement>): JsonObject {
            val values = transactions.toMutableList()
            values[index] = JsonObject(values[index].jsonObject + fields)
            val replaced = JsonObject(round + ("transactions" to JsonArray(values)))
            return JsonObject(fixture.document + ("payload" to CompactReplayDictionary.encode(JsonObject(content + ("rounds" to JsonArray(listOf(replaced)))))))
        }
        val negative = assertIs<ReplayReadResult.Success<HistoryRoundEvents>>(reader().readEvents(changed(1, mapOf("dt" to JsonPrimitive(-5))), fixture.matchId, 1, 1, 1)).value
        assertEquals(-5L, negative.transactions.single().occurredAtEpochMillis)
        val same = assertIs<ReplayReadResult.Success<HistoryRoundEvents>>(reader().readEvents(changed(1, mapOf("dt" to JsonPrimitive(0))), fixture.matchId, 1, 1, 1)).value
        assertEquals(0L, same.transactions.single().occurredAtEpochMillis)
        assertEquals(ReplayReadError.INVALID_DOCUMENT, assertIs<ReplayReadResult.Failure>(reader().readEvents(changed(1, mapOf("a" to JsonArray(listOf(JsonPrimitive(0))))), fixture.matchId, 1, 1, 1)).error)
        assertEquals(ReplayReadError.INVALID_DOCUMENT, assertIs<ReplayReadResult.Failure>(reader().readEvents(changed(1, mapOf("a" to JsonPrimitive(999))), fixture.matchId, 1, 1, 1)).error)
        assertEquals(ReplayReadError.INVALID_DOCUMENT, assertIs<ReplayReadResult.Failure>(reader().readEvents(changed(1, mapOf("dt" to JsonPrimitive(Long.MAX_VALUE))), fixture.matchId, 1, 0, 20)).error)
    }

    /** 驗證放在玩家拔北牌區的北，經正式編碼後投影為該玩家移出手牌的牌。 */
    @Test
    fun `reader projects pulled norths into their tile area`() = runTest {
        val north = FakeIdentifiedTileFactory.create(Tile.Honor.North)
        val kept = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 1))
        val base = FakeRiichiTableStateFactory.create(
            players = listOf(
                FakeMahjongPlayerFactory.create(
                    hand = Hand(tiles = listOf(kept, north)),
                    discardPile = RiichiDiscardPile(),
                    components = riichiDeclarationComponents(),
                ),
                FakeMahjongPlayerFactory.create(discardPile = RiichiDiscardPile(), components = riichiDeclarationComponents()),
            ),
            config = ThreePlayerRiichiRuleConfig(),
        )
        val pulled = base.copy(
            players = base.players.mapIndexed { index, player ->
                if (index == 0) player.copy(hand = player.hand.copy(tiles = listOf(kept)), components = riichiDeclarationComponents(), tileAreas = PlayerTileAreas.EMPTY.withArea(RiichiPlayerTileAreaIds.NORTH, listOf(north))) else player
            },
        )
        val matchId = Uuid.random()
        val events = listOf(
            event(matchId, base.id, 1, 0L, HistoryFact.MatchStarted(base, GameFlowConfig(), emptyMap())),
            event(matchId, base.id, 2, 50L, HistoryFact.TableChanged(HistoryTableResult.Checkpoint("test:pull_north", pulled))),
            event(
                matchId = matchId,
                venueId = base.id,
                sequence = 3,
                time = 100L,
                fact = HistoryFact.RoundCompleted(
                    summary = RoundCompletionSummary(
                        outcomeId = "test:round_completed",
                        classification = RoundCompletionClassification.EXHAUSTIVE_DRAW,
                        beneficiaryPlayerIds = emptySet(),
                        transitionDirective = RoundTransitionDirective.PassToNextSeat,
                        settledScoresByPlayerId = pulled.players.associate { it.id to it.score },
                        nextComboCountOverride = null,
                    ),
                ),
            ),
            event(matchId, base.id, 4, 100L, HistoryFact.MatchCompleted("test:completed", pulled.players.associate { it.id to it.score }, emptyMap())).copy(transactionFirstSequence = 3),
        )
        val registries = bundledPersistenceRegistries()
        val document = CompactReplayCodec.encodeCompact(events, HistoryRecordingPersistenceMapper(registries), registries, ReplayPresentationNotes.NONE)

        val initial = assertIs<ReplayReadResult.Success<HistoryRoundState>>(reader().readState(document, matchId, 1, HistoryRoundPosition.Initial)).value
        val after = assertIs<ReplayReadResult.Success<HistoryRoundState>>(reader().readState(document, matchId, 1, HistoryRoundPosition.AfterTransaction(1))).value

        assertTrue(initial.players.all { player -> player.tileAreas.all { it.tiles.isEmpty() } })
        val puller = after.players.single { it.initialSeatIndex == 0 }
        assertEquals(listOf(RiichiPlayerTileAreaIds.NORTH), puller.tileAreas.filter { it.tiles.isNotEmpty() }.map { it.areaId })
        assertEquals(listOf<Tile>(Tile.Honor.North), puller.tileAreas.flatMap { it.tiles }.map { after.tileCatalog.tiles[it.tileIndex].tile })
        assertEquals(listOf<Tile>(Tile.Numeric(Tile.Suit.Dot, 1)), puller.handTiles.map { after.tileCatalog.tiles[it.tileIndex].tile })
    }

    /** 換牌輪次與玩家的單選提交經過壓縮格式後，保留各玩家座位、移出的牌與選擇的選項。 */
    @Test
    fun `reader maps replacement rounds and chosen rule decision options`() = runTest {
        val firstRemoved = listOf(FakeIdentifiedTileFactory.create(Tile.Honor.East), FakeIdentifiedTileFactory.create(Tile.Honor.South))
        val secondRemoved = listOf(FakeIdentifiedTileFactory.create(Tile.Honor.West))
        val base = FakeRiichiTableStateFactory.create(
            players = listOf(
                FakeMahjongPlayerFactory.create(hand = Hand(firstRemoved), discardPile = RiichiDiscardPile(), components = riichiDeclarationComponents()),
                FakeMahjongPlayerFactory.create(hand = Hand(secondRemoved), discardPile = RiichiDiscardPile(), components = riichiDeclarationComponents()),
            ),
            config = RiichiRuleConfig(),
        )
        val first = base.players[0]
        val second = base.players[1]
        val matchId = Uuid.random()
        val events = listOf(
            event(matchId, base.id, 1, 0L, HistoryFact.MatchStarted(base, GameFlowConfig(), emptyMap())),
            event(
                matchId = matchId,
                venueId = base.id,
                sequence = 2,
                time = 50L,
                fact = HistoryFact.TileReplacementRoundResolved(
                    timing = RuleDecisionTiming.ROUND_START,
                    round = TileReplacementRound(
                        round = 1,
                        removals = listOf(
                            TileReplacementRemoval(first.id, firstRemoved.map { it.id }),
                            TileReplacementRemoval(second.id, secondRemoved.map { it.id }),
                        ),
                    ),
                ),
            ),
            HistoryOutboxEvent(
                matchId = matchId,
                venueId = base.id,
                roundNumber = 1,
                sequence = 3,
                transactionFirstSequence = 3,
                occurredAtEpochMillis = 100L,
                actorPlayerId = second.id,
                fact = HistoryFact.RuleDecisionSubmitted(
                    timing = RuleDecisionTiming.ROUND_START,
                    stepId = "test:step",
                    stepIndex = 0,
                    submission = RuleDecisionSubmission.Choice("test:option"),
                    nextStepId = null,
                    passed = true,
                ),
            ),
            event(
                matchId = matchId,
                venueId = base.id,
                sequence = 4,
                time = 150L,
                fact = HistoryFact.RoundCompleted(
                    summary = RoundCompletionSummary(
                        outcomeId = "test:round_completed",
                        classification = RoundCompletionClassification.EXHAUSTIVE_DRAW,
                        beneficiaryPlayerIds = emptySet(),
                        transitionDirective = RoundTransitionDirective.PassToNextSeat,
                        settledScoresByPlayerId = base.players.associate { it.id to it.score },
                        nextComboCountOverride = null,
                    ),
                ),
            ),
            event(matchId, base.id, 5, 150L, HistoryFact.MatchCompleted("test:completed", base.players.associate { it.id to it.score }, emptyMap())).copy(transactionFirstSequence = 4),
        )
        val registries = bundledPersistenceRegistries()
        val document = CompactReplayCodec.encodeCompact(events, HistoryRecordingPersistenceMapper(registries), registries, ReplayPresentationNotes.NONE)

        val read = assertIs<ReplayReadResult.Success<HistoryRoundEvents>>(reader().readEvents(document, matchId, 1, 0, 20)).value
        val facts = read.transactions.flatMap { it.facts }
        val round = facts.filterIsInstance<HistoryReplayFact.TileReplacementRound>().single()
        assertEquals(RuleDecisionTiming.ROUND_START, round.timing)
        assertEquals(1, round.round)
        assertEquals(listOf(first.initialSeatIndex, second.initialSeatIndex), round.removals.map { it.seat })
        assertEquals(
            expected = listOf(firstRemoved.map { it.tile }, secondRemoved.map { it.tile }),
            actual = round.removals.map { removal -> removal.tiles.map { read.tileCatalog.tiles[it.tileIndex].tile } },
        )
        val choice = facts.filterIsInstance<HistoryReplayFact.RuleDecision>().single()
        assertEquals(second.initialSeatIndex, choice.actorSeat)
        assertEquals("test:option", choice.optionId)
        assertTrue(choice.passed)
    }

    /**
     * 建立測試讀取器。
     *
     * @param limits 本次使用的資源上限。
     * @return 測試讀取器。
     */
    private fun reader(limits: ReplayReadLimits = ReplayReadLimits()): CompactReplayRoundReader = CompactReplayRoundReader(bundledPersistenceRegistries().componentViews, limits)

    /** 保存的牌張呈現經正式編碼後，牌目錄帶當時外觀與特徵，副露朝下依保存的姿態，不讀副露欄位。 */
    @Test
    fun `reader applies recorded tile presentation to the catalog and melds`() = runTest {
        val redFive = FakeIdentifiedTileFactory.create(RiichiTileValues.redFive(Tile.Suit.Dot))
        val kanTiles = List(4) { FakeIdentifiedTileFactory.create(Tile.Honor.White) }
        val closedKan = FakeMeldFactory.create(type = MeldType.ClosedKan, tiles = kanTiles)
        val base = FakeRiichiTableStateFactory.create(
            players = listOf(
                FakeMahjongPlayerFactory.create(hand = Hand(tiles = listOf(redFive), melds = listOf(closedKan)), discardPile = RiichiDiscardPile()),
                FakeMahjongPlayerFactory.create(discardPile = RiichiDiscardPile()),
            ),
            config = RiichiRuleConfig(),
        )
        val owner = base.players.first().id
        val redPresentation = HistoryTilePresentation(
            appearanceId = RiichiTileValues.RED_FIVE_APPEARANCE_ID,
            views = ComponentViewSet.EMPTY.with(RiichiTileComponentViews.RED_DORA, Unit),
            pose = TilePose.UPRIGHT,
            audience = HistoryTileAudience.Players(setOf(owner)),
        )
        val opening = mapOf(redFive.id to redPresentation) + kanTiles.mapIndexed { index, tile ->
            tile.id to HistoryTilePresentation(null, ComponentViewSet.EMPTY, if (index == 1) TilePose.FACE_DOWN else TilePose.FACE_UP, HistoryTileAudience.Public)
        }
        val scores = base.players.associate { it.id to it.score }
        val matchId = Uuid.random()
        val events = listOf(
            event(matchId, base.id, 1, 0L, HistoryFact.MatchStarted(base, GameFlowConfig(), emptyMap())),
            event(matchId, base.id, 2, 0L, HistoryFact.TilePresentationChanged(opening)).copy(transactionFirstSequence = 1),
            event(matchId, base.id, 3, 250L, HistoryFact.RoundCompleted(RoundCompletionSummary("test:round_completed", RoundCompletionClassification.EXHAUSTIVE_DRAW, emptySet(), transitionDirective = RoundTransitionDirective.PassToNextSeat, settledScoresByPlayerId = scores, nextComboCountOverride = null))),
            event(matchId, base.id, 4, 250L, HistoryFact.MatchCompleted("test:completed", scores, emptyMap())).copy(transactionFirstSequence = 3),
            event(matchId, base.id, 5, 250L, HistoryFact.TilePresentationChanged(mapOf(redFive.id to redPresentation.copy(audience = HistoryTileAudience.Public)))).copy(transactionFirstSequence = 3),
        )
        val registries = bundledPersistenceRegistries()
        val document = CompactReplayCodec.encodeCompact(events, HistoryRecordingPersistenceMapper(registries), registries, ReplayPresentationNotes.NONE)

        val state = assertIs<ReplayReadResult.Success<HistoryRoundState>>(
            value = reader().readState(document, matchId, 1, HistoryRoundPosition.Initial),
        ).value

        val holder = state.players.single { it.initialSeatIndex == base.players.first().initialSeatIndex }
        val redFace = state.tileCatalog.tiles[holder.handTiles.single().tileIndex]
        assertEquals(TileFaceView(redFive.tile, redPresentation.views, RiichiTileValues.RED_FIVE_APPEARANCE_ID), redFace)
        val meld = holder.melds.single()
        assertEquals(setOf(meld.tiles[1]), meld.faceDownTileIds)
    }

    /** 加槓沿用同一組副露身分。前面多出一組新副露、位置改變後，牌譜中原本那組仍保留相同的副露代碼。 */
    @Test
    fun `replay keeps a meld identity across an added kan when its position shifts`() = runTest {
        val ponTiles = List(4) { FakeIdentifiedTileFactory.create(Tile.Honor.White) }
        val pon = FakeMeldFactory.create(type = MeldType.Pon, tiles = ponTiles.take(3), sourceTile = ponTiles.first(), sourceDirection = RelativeDirection.Left)
        val chi = FakeMeldFactory.create(
            type = MeldType.Chi,
            tiles = (1..3).map { FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, it)) },
            sourceDirection = RelativeDirection.Left,
        )
        val base = FakeRiichiTableStateFactory.create(
            players = listOf(
                FakeMahjongPlayerFactory.create(hand = Hand(tiles = listOf(ponTiles.last()) + chi.tiles, melds = listOf(pon)), discardPile = RiichiDiscardPile()),
                FakeMahjongPlayerFactory.create(discardPile = RiichiDiscardPile()),
            ),
            config = RiichiRuleConfig(),
        )
        val upgradedHand = base.players.first().hand.upgradeToAddedKan(ponTiles.last(), 0)
        val changed = base.copy(
            players = base.players.mapIndexed { index, player ->
                if (index == 0) player.copy(hand = upgradedHand.copy(tiles = emptyList(), melds = listOf(chi) + upgradedHand.melds)) else player
            },
        )
        val scores = base.players.associate { it.id to it.score }
        val matchId = Uuid.random()
        val events = listOf(
            event(matchId, base.id, 1, 0L, HistoryFact.MatchStarted(base, GameFlowConfig(), emptyMap())),
            event(matchId, base.id, 2, 50L, HistoryFact.TableChanged(HistoryTableResult.Checkpoint("test:melds", changed))),
            event(matchId, base.id, 3, 250L, HistoryFact.RoundCompleted(RoundCompletionSummary("test:round_completed", RoundCompletionClassification.EXHAUSTIVE_DRAW, emptySet(), transitionDirective = RoundTransitionDirective.PassToNextSeat, settledScoresByPlayerId = scores, nextComboCountOverride = null))),
            event(matchId, base.id, 4, 250L, HistoryFact.MatchCompleted("test:completed", scores, emptyMap())).copy(transactionFirstSequence = 3),
        )
        val registries = bundledPersistenceRegistries()
        val transactions = CompactReplayCodec.decodeCompact(CompactReplayCodec.encodeCompact(events, HistoryRecordingPersistenceMapper(registries), registries, ReplayPresentationNotes.NONE)).single()

        val before = transactions.first().projection.melds()
        val after = transactions[1].projection.melds()
        val ponId = before.single().getValue("id")
        val upgraded = after.single { it.getValue("tiles").jsonArray.size == 4 }
        val added = after.single { it.getValue("tiles").jsonArray.size == 3 }
        assertEquals(ponId, upgraded.getValue("id"))
        assertNotEquals(ponId, added.getValue("id"))
    }

    /**
     * 找出投影中所有副露。
     *
     * @return 帶有來源方向與牌張清單的物件。
     */
    private fun JsonElement.melds(): List<JsonObject> = when (this) {
        is JsonObject -> (if ("sourceDirection" in this && "tiles" in this) listOf(this) else emptyList()) + values.flatMap { it.melds() }
        is JsonArray -> flatMap { it.melds() }
        else -> emptyList()
    }

    /** 驗證正式編碼器保存對局識別資料與初始座位。 */
    @Test
    fun `reader preserves genuine replay identity and seat mapping`() = runTest {
        val fixture = fixture()
        val events = assertIs<ReplayReadResult.Success<HistoryRoundEvents>>(reader().readEvents(fixture.document, fixture.matchId, 1, 0, 20)).value
        assertEquals(fixture.matchId, events.identity.matchId)
        assertEquals(fixture.table.id, events.identity.venueId)
        val seats = fixture.table.players.sortedBy { it.initialSeatIndex }
        assertEquals(seats.map { it.id }, events.identity.players.map { it.playerId })
        assertEquals(seats.map { it.initialSeatIndex }, events.identity.players.map { it.initialSeatIndex })
    }

    /** 驗證交易分頁、重建後的時間戳記與局內交易索引。 */
    @Test
    fun `reader paginates genuine encoded transactions`() = runTest {
        val fixture = fixture()
        val events = assertIs<ReplayReadResult.Success<HistoryRoundEvents>>(reader().readEvents(fixture.document, fixture.matchId, 1, 1, 1)).value
        assertEquals(listOf(1), events.transactions.map { it.index })
        assertEquals(125L, events.transactions.single().occurredAtEpochMillis)
        assertEquals(2, events.nextTransactionIndex)
    }

    /** 沒有實體牌牆的正式開局仍可編碼並重建手牌、活牌及保留牌。 */
    @Test
    fun `reader restores a wallless riichi round`() = runTest {
        val config = RiichiRuleConfig(transparentTiles = true, buildsWall = false, redDoraCount = 0)
        val module = RiichiRuleModule("mahjongcraft:riichi", config)
        val table = GameInitializer.initialize(Uuid.random(), List(4) { Uuid.random() }, module, randomness = testRoundRandomness()).tableState
        val draw = table.tileWall.draw()
        val changed = table.copy(
            players = table.players.map { player ->
                if (player.id == table.currentPlayer.id) player.copy(hand = player.hand.copy(lastDrawn = draw.tile)) else player
            },
            tileWall = draw.wall,
            turnPhase = TurnPhase.AwaitingAction,
        )
        val matchId = Uuid.random()
        val events = listOf(
            event(matchId, table.id, 1, 0L, HistoryFact.MatchStarted(table, GameFlowConfig(), emptyMap())),
            event(matchId, table.id, 2, 125L, HistoryFact.TableChanged(HistoryTableResult.Checkpoint("test:draw", changed))),
            event(matchId, table.id, 3, 250L, HistoryFact.MatchCompleted("test:completed", changed.players.associate { it.id to it.score }, emptyMap())),
        )
        val registries = bundledPersistenceRegistries()
        val document = CompactReplayCodec.encodeCompact(events, HistoryRecordingPersistenceMapper(registries), registries, ReplayPresentationNotes.NONE)
        val initial = assertIs<ReplayReadResult.Success<HistoryRoundState>>(reader().readState(document, matchId, 1, HistoryRoundPosition.Initial)).value
        val after = assertIs<ReplayReadResult.Success<HistoryRoundState>>(reader().readState(document, matchId, 1, HistoryRoundPosition.AfterTransaction(1))).value

        assertEquals(table.tileWall.remainingCount, initial.wallTiles.size)
        assertEquals(table.reservedWallTiles.map { it.tile }, initial.reservedTiles.map { initial.tileCatalog.tiles[it.tileIndex].tile })
        assertEquals(table.players.map { it.hand.tiles.size }, initial.players.map { it.handTiles.size })
        val drawn = after.players.single { it.initialSeatIndex == after.currentPlayerSeat }.lastDrawn
        assertEquals(draw.tile?.tile, drawn?.let { after.tileCatalog.tiles[it.tileIndex].tile })
        assertEquals(initial.wallTiles.size - 1, after.wallTiles.size)
        assertNull(initial.wallPlacements)
    }

    /** 有實體牌牆的局保存牌牆格位、打牌順序與外層附註，讀回後與對局中的桌況一致。 */
    @Test
    fun `reader restores wall placements and discard order`() = runTest {
        val module = RiichiRuleModule("mahjongcraft:riichi", RiichiRuleConfig())
        val table = GameInitializer.initialize(Uuid.random(), List(4) { Uuid.random() }, module, randomness = testRoundRandomness()).tableState
        val layout = assertNotNull(table.physicalWallLayout)
        val discarder = table.currentPlayer
        val discarded = discarder.hand.tiles.first()
        val changed = table.copy(
            players = table.players.map { player ->
                if (player.id != discarder.id) {
                    player
                } else {
                    player.copy(hand = player.hand.copy(tiles = player.hand.tiles - discarded), discardPile = player.discardPile.discardTile(discarded))
                }
            },
            discardOrder = listOf(discarded.id),
        )
        val matchId = Uuid.random()
        val events = listOf(
            event(matchId, table.id, 1, 0L, HistoryFact.MatchStarted(table, GameFlowConfig(), emptyMap())),
            event(matchId, table.id, 2, 125L, HistoryFact.TableChanged(HistoryTableResult.Checkpoint("test:discard", changed))),
            event(matchId, table.id, 3, 250L, HistoryFact.MatchCompleted("test:completed", changed.players.associate { it.id to it.score }, emptyMap())),
        )
        val registries = bundledPersistenceRegistries()
        val document = CompactReplayCodec.encodeCompact(events, HistoryRecordingPersistenceMapper(registries), registries, ReplayPresentationNotes { state -> JsonObject(mapOf("discards" to JsonPrimitive(state.discardOrder.size))) })
        val initial = assertIs<ReplayReadResult.Success<HistoryRoundState>>(reader().readState(document, matchId, 1, HistoryRoundPosition.Initial)).value
        val after = assertIs<ReplayReadResult.Success<HistoryRoundState>>(reader().readState(document, matchId, 1, HistoryRoundPosition.AfterTransaction(1))).value

        val placements = assertNotNull(initial.wallPlacements)
        assertEquals(layout.placements.size, placements.size)
        assertEquals(layout.placements.values.toSet(), placements.values.toSet())
        assertEquals(emptyList(), initial.discardOrder)
        val discardEntry = after.players.single { it.initialSeatIndex == discarder.initialSeatIndex }.discards.single()
        assertEquals(listOf(discardEntry.tile), after.discardOrder)
        assertEquals(discarded.tile, after.tileCatalog.tiles[discardEntry.tile.tileIndex].tile)
        assertEquals("""{"discards":0}""", initial.presentationNotes)
        assertEquals("""{"discards":1}""", after.presentationNotes)
    }

    /** 摸進後直接打出的牌標成摸切；從手牌打出的牌，以及和牌後本局繼續時移進牌河的牌不標。 */
    @Test
    fun `reader marks tiles discarded right after being drawn`() = runTest {
        val module = RiichiRuleModule("mahjongcraft:riichi", RiichiRuleConfig(buildsWall = false))
        val table = GameInitializer.initialize(Uuid.random(), List(4) { Uuid.random() }, module, randomness = testRoundRandomness()).tableState
        val states = mutableListOf(table)

        /** 目前玩家摸一張牌，再打出指定的牌。 */
        fun drawAndDiscard(select: (Hand) -> IdentifiedTile) {
            val before = states.last()
            val player = before.currentPlayer
            val draw = before.tileWall.draw()
            val drawn = before.copy(players = before.players.map { if (it.id == player.id) it.copy(hand = it.hand.copy(lastDrawn = draw.tile)) else it }, tileWall = draw.wall, turnPhase = TurnPhase.AwaitingAction)
            val hand = drawn.currentPlayer.hand
            val discarded = select(hand)
            states += drawn
            states += drawn.copy(
                players = drawn.players.map {
                    if (it.id == player.id) {
                        it.copy(hand = hand.copy(tiles = hand.tiles + listOfNotNull(hand.lastDrawn) - discarded, lastDrawn = null), discardPile = it.discardPile.discardTile(discarded))
                    } else {
                        it
                    }
                },
                discardOrder = drawn.discardOrder + discarded.id,
                turnPhase = table.turnPhase,
            )
        }
        drawAndDiscard { assertNotNull(it.lastDrawn) }
        drawAndDiscard { it.tiles.first() }
        drawAndDiscard { assertNotNull(it.lastDrawn) }
        val matchId = Uuid.random()
        val changes = states.drop(1).mapIndexed { index, state ->
            val sequence = index + 2L
            event(matchId, table.id, sequence, sequence * 100, HistoryFact.TableChanged(HistoryTableResult.Checkpoint("test:step", state)))
        }
        val last = changes.last()
        val events = listOf(event(matchId, table.id, 1, 0L, HistoryFact.MatchStarted(table, GameFlowConfig(), emptyMap()))) +
            changes.dropLast(1) +
            last.copy(fact = HistoryFact.WinContinuationResolved(WinRoundDirective.EndRound, revealsWinnerHands = true)) +
            last.copy(sequence = last.sequence + 1) +
            event(matchId, table.id, last.sequence + 2, 1_000L, HistoryFact.MatchCompleted("test:completed", table.players.associate { it.id to it.score }, emptyMap()))
        val registries = bundledPersistenceRegistries()
        val document = CompactReplayCodec.encodeCompact(events, HistoryRecordingPersistenceMapper(registries), registries, ReplayPresentationNotes.NONE)

        val read = assertIs<ReplayReadResult.Success<List<HistoryRoundState>>>(reader().readStates(document, matchId, 1, HistoryRoundPosition.Initial, 8)).value
        val marks = read.map { state -> state.players.single { it.initialSeatIndex == table.currentPlayer.initialSeatIndex }.discards.map { it.isDiscardedFromDraw } }

        assertEquals(
            expected = listOf(emptyList(), emptyList(), emptyList(), listOf(true), listOf(true), listOf(true, false), listOf(true, false), listOf(true, false, false)),
            actual = marks,
        )
    }

    /** 一次讀取連續幾個位置，與逐一讀取的結果相同。本局交易不足時只讀到最後一筆交易之後。 */
    @Test
    fun `reader returns consecutive states in one pass`() = runTest {
        val fixture = fixture()
        val positions = listOf(HistoryRoundPosition.Initial, HistoryRoundPosition.AfterTransaction(0), HistoryRoundPosition.AfterTransaction(1), HistoryRoundPosition.AfterTransaction(2))
        val single = positions.map { assertIs<ReplayReadResult.Success<HistoryRoundState>>(reader().readState(fixture.document, fixture.matchId, 1, it)).value }

        val fromStart = assertIs<ReplayReadResult.Success<List<HistoryRoundState>>>(reader().readStates(fixture.document, fixture.matchId, 1, HistoryRoundPosition.Initial, 3)).value
        val tail = assertIs<ReplayReadResult.Success<List<HistoryRoundState>>>(reader().readStates(fixture.document, fixture.matchId, 1, HistoryRoundPosition.AfterTransaction(1), 16)).value

        assertEquals(single.take(3), fromStart)
        assertEquals(single.drop(2), tail)
        // 數量大到加上起點會超出 Int 時，同樣讀到本局結束。
        val last = HistoryRoundPosition.AfterTransaction(2)
        val largest = assertIs<ReplayReadResult.Success<List<HistoryRoundState>>>(reader().readStates(fixture.document, fixture.matchId, 1, last, Int.MAX_VALUE)).value
        assertEquals(single.drop(3), largest)
    }

    /** 驗證真實桌況檢查點產生的差異能重建玩家分數與牌參照。 */
    @Test
    fun `reader applies genuine table checkpoint patch`() = runTest {
        val fixture = fixture()
        val initial = assertIs<ReplayReadResult.Success<HistoryRoundState>>(reader().readState(fixture.document, fixture.matchId, 1, HistoryRoundPosition.Initial)).value
        val after = assertIs<ReplayReadResult.Success<HistoryRoundState>>(reader().readState(fixture.document, fixture.matchId, 1, HistoryRoundPosition.AfterTransaction(1))).value
        assertEquals(fixture.table.players[0].score, initial.players[0].score)
        assertEquals(fixture.changed.players[0].score, after.players[0].score)
        assertEquals(listOf(1, 0), initial.players.map { it.initialSeatIndex })
        assertEquals(fixture.table.currentPlayer.initialSeatIndex, initial.currentPlayerSeat)
        assertEquals(initial.tileCatalog.tiles.size + 1, after.tileCatalog.tiles.size)
        assertEquals(fixture.changed.players[0].hand.lastDrawn?.tile, after.players[0].lastDrawn?.let { after.tileCatalog.tiles[it.tileIndex].tile })
        assertEquals(fixture.changed.players[0].hand.tiles.map { it.tile }, after.players[0].handTiles.map { after.tileCatalog.tiles[it.tileIndex].tile })
        val finalState = assertIs<ReplayReadResult.Success<HistoryRoundState>>(reader().readState(fixture.document, fixture.matchId, 1, HistoryRoundPosition.AfterTransaction(2))).value
        assertEquals(fixture.settled.players.associate { it.initialSeatIndex to it.score }, finalState.outcome?.scoresBySeat)
        assertEquals("test:round_completed", finalState.outcome?.reasonId)
        assertEquals(RoundCompletionClassification.EXHAUSTIVE_DRAW, finalState.outcome?.classification)
    }

    /** 驗證正式文件的語意完成事實可映射為歷史公開模型。 */
    @Test
    fun `reader maps genuine completion fact`() = runTest {
        val fixture = fixture()
        val events = assertIs<ReplayReadResult.Success<HistoryRoundEvents>>(reader().readEvents(fixture.document, fixture.matchId, 1, 0, 20)).value
        assertTrue(events.transactions.last().facts.any { it is HistoryReplayFact.Completion })
    }

    /** 結算差額以該筆交易前的分數為基準，且晚於分頁起點的結算仍可取得。 */
    @Test
    fun `reader derives settlement delta from transaction before state`() = runTest {
        val fixture = fixture()
        val events = assertIs<ReplayReadResult.Success<HistoryRoundEvents>>(
            value = reader().readEvents(fixture.document, fixture.matchId, 1, 2, 1),
        ).value
        val completion = events.transactions.single().facts.filterIsInstance<HistoryReplayFact.Completion>().single { it.typeKey == HistoryFactTypeKeys.ROUND_COMPLETED }
        assertEquals(
            expected = fixture.settled.players.associate { settledPlayer ->
                settledPlayer.initialSeatIndex to settledPlayer.score - fixture.changed.players.single { player -> player.initialSeatIndex == settledPlayer.initialSeatIndex }.score
            },
            actual = completion.outcome?.scoreChangesBySeat,
        )
    }

    /** 流局摘要沿用前一筆流局動作交易的分數快照，不因後續交易而變成零分差。 */
    @Test
    fun `reader preserves exhaustive draw settlement delta across transactions`() = runTest {
        val fixture = exhaustiveDrawFixture(listOf(26_000, 24_000))
        val page = assertIs<ReplayReadResult.Success<HistoryRoundEvents>>(
            value = reader().readEvents(fixture.document, fixture.matchId, 1, 2, 1),
        ).value
        val completion = page.transactions.single().facts.filterIsInstance<HistoryReplayFact.Completion>().single()
        assertEquals(mapOf(0 to 1_000, 1 to -1_000), completion.outcome?.scoreChangesBySeat)

        val state = assertIs<ReplayReadResult.Success<HistoryRoundState>>(
            value = reader().readState(fixture.document, fixture.matchId, 1, HistoryRoundPosition.AfterTransaction(2)),
        ).value
        assertEquals(mapOf(0 to 1_000, 1 to -1_000), state.outcome?.scoreChangesBySeat)
    }

    /** 局完成摘要中規則自訂的狀態與各原因的收付分數依座位讀出，原因保留規則給的順序。 */
    @Test
    fun `reader keeps settlement statuses and payment reasons by seat`() = runTest {
        val fixture = exhaustiveDrawFixture(
            scores = listOf(26_000, 24_000),
            statusesBySeat = mapOf(1 to "test:pig"),
            paymentReasonsBySeat = mapOf(0 to listOf(SettlementPaymentReason("test:check", 2_000), SettlementPaymentReason("test:refund", -1_000)), 1 to listOf(SettlementPaymentReason("test:refund", 1_000), SettlementPaymentReason("test:check", -2_000))),
        )
        val page = assertIs<ReplayReadResult.Success<HistoryRoundEvents>>(
            value = reader().readEvents(fixture.document, fixture.matchId, 1, 2, 1),
        ).value
        val completion = page.transactions.single().facts.filterIsInstance<HistoryReplayFact.Completion>().single()

        assertEquals(mapOf(1 to "test:pig"), completion.outcome?.settlementStatusIdsBySeat)
        assertEquals(mapOf(0 to listOf(SettlementPaymentReason("test:check", 2_000), SettlementPaymentReason("test:refund", -1_000)), 1 to listOf(SettlementPaymentReason("test:refund", 1_000), SettlementPaymentReason("test:check", -2_000))), completion.outcome?.paymentReasonsBySeat)
    }

    /** 整局合計事實經過正式 Replay 編碼後，依座位讀出每位玩家的起點、最後分數與收付，不算成一筆結算。 */
    @Test
    fun `reader keeps the stored round total by seat`() = runTest {
        val lines = mapOf(0 to listOf(SettlementPaymentReason("test:win", 2_000), SettlementPaymentReason("test:kan", -1_000)))
        val fixture = exhaustiveDrawFixture(scores = listOf(26_000, 24_000), roundTotalLinesBySeat = lines)
        val page = assertIs<ReplayReadResult.Success<HistoryRoundEvents>>(
            value = reader().readEvents(fixture.document, fixture.matchId, 1, 2, 1),
        ).value
        val facts = page.transactions.single().facts.filterIsInstance<HistoryReplayFact.Completion>()
        val total = facts.single { it.typeKey == HistoryFactTypeKeys.ROUND_TOTAL_SETTLED }.outcome

        assertEquals(
            expected = listOf(HistoryRoundTotalRow(0, 25_000, 26_000, lines.getValue(0)), HistoryRoundTotalRow(1, 25_000, 24_000, emptyList())),
            actual = total?.roundTotal?.sortedBy { it.seatIndex },
        )
        assertEquals(emptyMap(), total?.scoreChangesBySeat)
        assertEquals(1, facts.count { it.typeKey == HistoryFactTypeKeys.ROUND_COMPLETED })
    }

    /** 流局前後分數相同時仍保留合法的零分差，不虛構非零結算。 */
    @Test
    fun `reader preserves legitimate zero exhaustive draw settlement delta`() = runTest {
        val fixture = exhaustiveDrawFixture(listOf(25_000, 25_000))
        val completion = assertIs<ReplayReadResult.Success<HistoryRoundEvents>>(
            value = reader().readEvents(fixture.document, fixture.matchId, 1, 2, 1),
        ).value.transactions.single().facts.filterIsInstance<HistoryReplayFact.Completion>().single()
        assertEquals(mapOf(0 to 0, 1 to 0), completion.outcome?.scoreChangesBySeat)
    }

    /** 反應後途中流局的正式交易保留單一流局動作、零分差與可重建的局面。 */
    @Test
    fun `reader preserves post reaction abortive draw action and zero settlement delta`() = runTest {
        val fixture = postReactionAbortiveDrawFixture()
        val events = assertIs<ReplayReadResult.Success<HistoryRoundEvents>>(
            value = reader().readEvents(fixture.document, fixture.matchId, 1, 0, 20),
        ).value
        val drawActions = events.transactions.flatMap { transaction ->
            transaction.facts.filterIsInstance<HistoryReplayFact.KnownAction>()
                .filter { it.actionType == HistoryActionTypeKeys.EXHAUSTIVE_DRAW }
        }
        assertEquals(1, drawActions.size)

        val completion = events.transactions.flatMap { it.facts }
            .filterIsInstance<HistoryReplayFact.Completion>()
            .single { it.typeKey == HistoryFactTypeKeys.ROUND_COMPLETED }
        assertEquals(RoundCompletionClassification.ABORTIVE_DRAW, completion.outcome?.classification)
        assertEquals(
            expected = fixture.table.players.associate { it.initialSeatIndex to 0 },
            actual = completion.outcome?.scoreChangesBySeat,
        )

        val state = assertIs<ReplayReadResult.Success<HistoryRoundState>>(
            value = reader().readState(fixture.document, fixture.matchId, 1, HistoryRoundPosition.AfterTransaction(1)),
        ).value
        assertEquals(fixture.table.players.associate { it.initialSeatIndex to it.score }, state.players.associate { it.initialSeatIndex to it.score })
        assertEquals(null, state.outcome)
    }

    /** 流局結算後的其他分數變化不會污染先前保存的流局分差。 */
    @Test
    fun `reader ignores later score change when deriving exhaustive draw delta`() = runTest {
        val fixture = exhaustiveDrawFixture(listOf(26_000, 24_000), listOf(25_500, 24_500))
        val page = assertIs<ReplayReadResult.Success<HistoryRoundEvents>>(
            value = reader().readEvents(fixture.document, fixture.matchId, 1, 3, 1),
        ).value
        val completion = page.transactions.single().facts.filterIsInstance<HistoryReplayFact.Completion>().single()
        assertEquals(mapOf(0 to 1_000, 1 to -1_000), completion.outcome?.scoreChangesBySeat)

        val state = assertIs<ReplayReadResult.Success<HistoryRoundState>>(
            value = reader().readState(fixture.document, fixture.matchId, 1, HistoryRoundPosition.AfterTransaction(3)),
        ).value
        assertEquals(mapOf(0 to 1_000, 1 to -1_000), state.outcome?.scoreChangesBySeat)
    }

    /**
     * 強制結束本局、途中流局與擴充結果的局完成摘要記在終局交易時，分差以摘要的結算分數為準：終局分配桌上供託的分數變化
     * 不算進這一局，局面仍反映分配後的分數，手牌與牌的擺放和完成前相同。強制結束指定的下一局連莊次數照常編碼與讀回。
     */
    @Test
    fun `reader keeps the match end allocation out of an unsettled round completion`() = runTest {
        listOf(RoundCompletionClassification.FORCED_END, RoundCompletionClassification.ABORTIVE_DRAW, RoundCompletionClassification.EXTENSION).forEach { classification ->
            val fixture = terminalCompletionFixture(classification)
            val completion = assertIs<ReplayReadResult.Success<HistoryRoundEvents>>(
                value = reader().readEvents(fixture.document, fixture.matchId, 1, 2, 1),
            ).value.transactions.single().facts.filterIsInstance<HistoryReplayFact.Completion>().single { it.typeKey == HistoryFactTypeKeys.ROUND_COMPLETED }

            assertEquals(classification, completion.outcome?.classification)
            assertEquals(mapOf(0 to 0, 1 to 0), completion.outcome?.scoreChangesBySeat, classification.name)
            val state = assertIs<ReplayReadResult.Success<HistoryRoundState>>(
                value = reader().readState(fixture.document, fixture.matchId, 1, HistoryRoundPosition.AfterTransaction(2)),
            ).value
            assertEquals(
                expected = fixture.settled.players.associate { it.initialSeatIndex to it.score },
                actual = state.players.associate { it.initialSeatIndex to it.score },
                message = classification.name,
            )
            val states = (0..1).map { index ->
                assertIs<ReplayReadResult.Success<HistoryRoundState>>(
                    value = reader().readState(fixture.document, fixture.matchId, 1, HistoryRoundPosition.AfterTransaction(index)),
                ).value
            } + state
            assertTrue(state.players.first { it.initialSeatIndex == 0 }.handTiles.isNotEmpty(), classification.name)
            states.zipWithNext().forEach { (before, after) ->
                assertEquals(before.tilePoses, after.tilePoses, classification.name)
                assertEquals(before.players.map { it.handTiles }, after.players.map { it.handTiles }, classification.name)
                assertEquals(before.players.map { it.discards }, after.players.map { it.discards }, classification.name)
            }
            val savedOverride = CompactReplayCodec.decodeCompact(fixture.document).single().flatMap { transaction ->
                transaction.facts.mapNotNull { fact -> fact["summary"]?.jsonObject?.get("nextComboCountOverride") }
            }.single()
            assertEquals(if (classification == RoundCompletionClassification.FORCED_END) JsonPrimitive(3) else JsonNull, savedOverride, classification.name)
        }
    }

    /** 對局完成事實不應偽裝成單局結算差額。 */
    @Test
    fun `reader does not derive delta for match completion`() = runTest {
        val fixture = fixture()
        val events = assertIs<ReplayReadResult.Success<HistoryRoundEvents>>(
            value = reader().readEvents(fixture.document, fixture.matchId, 1, 2, 1),
        ).value
        val completion = events.transactions.single().facts.filterIsInstance<HistoryReplayFact.Completion>().single { it.typeKey == HistoryFactTypeKeys.MATCH_COMPLETED }
        assertEquals(emptyMap(), completion.outcome?.scoreChangesBySeat)
    }

    /** 驗證胡牌結算保存交易邊界分數，後續續局變化不會覆寫胡牌快照。 */
    @Test
    fun `reader preserves win settlement snapshot across continuation`() = runTest {
        val fixture = continuingWinFixture()
        val page = assertIs<ReplayReadResult.Success<HistoryRoundEvents>>(
            value = reader().readEvents(fixture.document, fixture.matchId, 1, 2, 1),
        ).value
        val win = page.transactions.single().facts.filterIsInstance<HistoryReplayFact.Completion>().single().outcome
        assertEquals(mapOf(0 to 26000, 1 to 24000), win?.scoresBySeat)
        assertEquals(mapOf(0 to 2000, 1 to 0), win?.scoreChangesBySeat)
        assertEquals(1, win?.winnerDetails?.size)
        assertEquals(3, win?.winnerDetails?.single()?.detailFields?.size)
        val faces = assertIs<HistoryWinDetailValue.TileFaces>(win?.winnerDetails?.single()?.detailFields?.single { it.id == "test:bonus_faces" }?.value)
        assertEquals(
            expected = listOf(Tile.Honor.North, Tile.Extension(TileTypeId.parse("test:bonus_face")), Tile.Numeric(Tile.Suit.Character, 9), Tile.Honor.North).map(::TileFaceView) +
                TileFaceView(Tile.Numeric(Tile.Suit.Dot, 5), appearanceId = "test:style"),
            actual = faces.faces,
        )
        val tiles = assertIs<HistoryWinDetailValue.TileFaces>(win?.winnerDetails?.single()?.detailFields?.last()?.value)
        assertEquals(listOf(TileFaceView(Tile.Numeric(Tile.Suit.Character, 9))), tiles.faces)

        val state = assertIs<ReplayReadResult.Success<HistoryRoundState>>(
            value = reader().readState(fixture.document, fixture.matchId, 1, HistoryRoundPosition.AfterTransaction(2)),
        ).value
        assertEquals(mapOf(0 to 26000, 1 to 24000), state.outcome?.scoresBySeat)

        val summary = assertIs<ReplayReadResult.Success<HistoryRoundEvents>>(
            value = reader().readEvents(fixture.document, fixture.matchId, 1, 4, 1),
        ).value.transactions.single().facts.filterIsInstance<HistoryReplayFact.Completion>().single { it.typeKey == HistoryFactTypeKeys.ROUND_COMPLETED }.outcome
        assertEquals(emptyMap(), summary?.scoreChangesBySeat)
        assertEquals(listOf(0), summary?.earlierWinnerSeats)
    }

    /** 規則效果直接完成胡牌時，同樣抑制後續局完成事實的重複差額。 */
    @Test
    fun `reader marks earlier win rule effect before round completion`() = runTest {
        val fixture = continuingWinFixture(useWinRuleEffect = true)
        val summary = assertIs<ReplayReadResult.Success<HistoryRoundEvents>>(
            value = reader().readEvents(fixture.document, fixture.matchId, 1, 4, 1),
        ).value.transactions.single().facts.filterIsInstance<HistoryReplayFact.Completion>().single { it.typeKey == HistoryFactTypeKeys.ROUND_COMPLETED }.outcome
        assertEquals(listOf(0), summary?.earlierWinnerSeats)
        assertEquals(emptyMap(), summary?.scoreChangesBySeat)
    }

    /** 缺少和牌結算事實時，局完成摘要不會將流程推進的零分差冒充和牌分差。 */
    @Test
    fun `reader does not fabricate zero win delta from completion summary`() = runTest {
        val fixture = continuingWinFixture(recordWinSettlement = false)
        val summary = assertIs<ReplayReadResult.Success<HistoryRoundEvents>>(
            value = reader().readEvents(fixture.document, fixture.matchId, 1, 4, 1),
        ).value.transactions.single().facts.filterIsInstance<HistoryReplayFact.Completion>().single { it.typeKey == HistoryFactTypeKeys.ROUND_COMPLETED }.outcome
        assertEquals(emptyMap(), summary?.scoreChangesBySeat)
        assertEquals(emptyList(), summary?.earlierWinnerSeats)
        assertTrue(summary?.winnerDetails.orEmpty().isEmpty())
    }

    /** 驗證對局識別不符及容量超限皆分類失敗。 */
    @Test
    fun `reader rejects corrupt identity and limits`() = runTest {
        val fixture = fixture()
        assertEquals(ReplayReadError.INVALID_DOCUMENT, assertIs<ReplayReadResult.Failure>(reader().readEvents(fixture.document, Uuid.random(), 1, 0, 20)).error)
        assertEquals(ReplayReadError.LIMIT_EXCEEDED, assertIs<ReplayReadResult.Failure>(reader(ReplayReadLimits(maxTransactionsPerRound = 2)).readEvents(fixture.document, fixture.matchId, 1, 0, 20)).error)
    }

    /** 驗證取消發生於讀取工作中時直接傳播。 */
    @Test
    fun `reader propagates cancellation after work starts`() = runTest {
        val fixture = fixture()
        var returned = false
        val job: Job = launch(start = CoroutineStart.UNDISPATCHED) {
            reader().readEvents(fixture.document, fixture.matchId, 1, 0, 20)
            returned = true
        }
        assertTrue(job.isActive)
        job.cancel()
        job.join()
        assertTrue(job.isCancelled)
        assertEquals(false, returned)
    }

    /** 牌河以不分規則的格式保存，立直宣告牌的公開標記與鳴走狀態不經規則專屬轉換就能讀回。 */
    @Test
    fun `reader restores discards with public markers without rule specific codecs`() = runTest {
        val declared = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 3))
        val taken = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 4))
        val pair = List(2) { FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 4)) }
        val base = FakeRiichiTableStateFactory.create(
            players = listOf(
                FakeMahjongPlayerFactory.create(
                    discardPile = RiichiDiscardPile(
                        _entries = listOf(
                            DiscardEntry(tile = declared, components = RiichiDiscardComponents.declaration()),
                            DiscardEntry(tile = taken),
                        ),
                    ),
                ),
                FakeMahjongPlayerFactory.create(hand = Hand(tiles = pair), discardPile = RiichiDiscardPile()),
            ),
            config = RiichiRuleConfig(),
        )
        // 被取走的牌河牌與鳴走它的副露在同一次變化中出現。
        val claimed = base.copy(
            players = base.players.mapIndexed { index, player ->
                when (index) {
                    0 -> player.copy(discardPile = player.discardPile.takeLast())
                    else -> player.copy(
                        hand = Hand(
                            melds = listOf(
                                element = FakeMeldFactory.create(
                                    type = MeldType.Pon,
                                    tiles = pair + taken,
                                    sourceTile = taken,
                                    sourceDirection = RelativeDirection.Right,
                                ),
                            ),
                        ),
                    )
                }
            },
        )
        val matchId = Uuid.random()
        val scores = base.players.associate { it.id to it.score }
        val events = listOf(
            event(matchId, base.id, 1, 0L, HistoryFact.MatchStarted(base, GameFlowConfig(), emptyMap())),
            event(matchId, base.id, 2, 50L, HistoryFact.TableChanged(HistoryTableResult.Checkpoint("test:pon", claimed))),
            event(
                matchId = matchId,
                venueId = base.id,
                sequence = 3,
                time = 100L,
                fact = HistoryFact.RoundCompleted(
                    summary = RoundCompletionSummary(
                        outcomeId = "test:round_completed",
                        classification = RoundCompletionClassification.EXHAUSTIVE_DRAW,
                        beneficiaryPlayerIds = emptySet(),
                        transitionDirective = RoundTransitionDirective.PassToNextSeat,
                        settledScoresByPlayerId = scores,
                        nextComboCountOverride = null,
                    ),
                ),
            ),
            event(matchId, base.id, 4, 100L, HistoryFact.MatchCompleted("test:completed", scores, emptyMap())).copy(transactionFirstSequence = 3),
        )
        val registries = bundledPersistenceRegistries()
        val document = CompactReplayCodec.encodeCompact(events, HistoryRecordingPersistenceMapper(registries), registries, ReplayPresentationNotes.NONE)

        val state = assertIs<ReplayReadResult.Success<HistoryRoundState>>(reader().readState(document, matchId, 1, HistoryRoundPosition.AfterTransaction(1))).value
        val discards = state.players.single { it.initialSeatIndex == 0 }.discards

        assertEquals(listOf<Tile>(Tile.Numeric(Tile.Suit.Character, 3), Tile.Numeric(Tile.Suit.Character, 4)), discards.map { state.tileCatalog.tiles[it.tile.tileIndex].tile })
        assertEquals(listOf(setOf(RiichiHistoryDiscardMarkerIds.RIICHI_DECLARED), emptySet()), discards.map { it.markers })
        assertEquals(listOf(false, true), discards.map { it.isTaken })
        assertEquals(discards[1].tile, state.players.single { it.initialSeatIndex == 1 }.melds.single().sourceTile)
    }

    /** 未宣告牌與重複玩家座位均拒絕，不以陣列位置補足身分。 */
    @Test
    fun `state rejects undeclared tile and duplicate player seat`() = runTest {
        val fixture = fixture()
        for (field in listOf("initialSeatIndex", "hand")) {
            val doc = changeInitial(fixture.document) { initial ->
                val players = initial.getValue("players").jsonArray.toMutableList()
                val player = players.first().jsonObject
                players[0] = JsonObject(player + (field to if (field == "initialSeatIndex") JsonPrimitive(0) else JsonObject(player.getValue("hand").jsonObject + ("tiles" to JsonArray(listOf(JsonPrimitive(9999)))))))
                JsonObject(initial + ("players" to JsonArray(players)))
            }
            assertEquals(ReplayReadError.INVALID_DOCUMENT, assertIs<ReplayReadResult.Failure>(reader().readState(doc, fixture.matchId, 1, HistoryRoundPosition.Initial)).error)
        }
    }

    /** 局與交易位置不存在時回傳選取錯誤，末端空頁保留最終已宣告牌目錄。 */
    @Test
    fun `reader distinguishes missing selection and terminal empty page`() = runTest {
        val fixture = fixture()
        assertEquals(ReplayReadError.SELECTION_NOT_FOUND, assertIs<ReplayReadResult.Failure>(reader().readEvents(fixture.document, fixture.matchId, 2, 0, 1)).error)
        assertEquals(ReplayReadError.SELECTION_NOT_FOUND, assertIs<ReplayReadResult.Failure>(reader().readState(fixture.document, fixture.matchId, 1, HistoryRoundPosition.AfterTransaction(3))).error)
        val page = assertIs<ReplayReadResult.Success<HistoryRoundEvents>>(reader().readEvents(fixture.document, fixture.matchId, 1, 3, 1)).value
        assertTrue(page.transactions.isEmpty())
        assertEquals(null, page.nextTransactionIndex)
        assertEquals(fixture.changed.tileWall.remainingCount + 1, page.tileCatalog.tiles.size)
    }

    /**
     * 連莊時賽程局位不變，Replay 仍以順序號區分每一局，逐局都能讀取並對應到正確的開局內容。
     *
     * 局結束與下一局開局在同一筆權威交易中。局結束資訊留在結束的那一局，不出現在下一局的開局交易。
     */
    @Test
    fun `reader selects each round by order when the dealer repeats`() = runTest {
        val base = FakeRiichiTableStateFactory.create(
            players = listOf(FakeMahjongPlayerFactory.create(discardPile = RiichiDiscardPile()), FakeMahjongPlayerFactory.create(discardPile = RiichiDiscardPile())),
            config = RiichiRuleConfig(),
        )
        val first = base.reversedScores(25_000)
        val repeated = first.reversedScores(26_000)
        val next = repeated.copy(roundNumber = 2, roundPosition = MatchRoundPosition(sequenceIndex = 1, prevalentWind = Wind.EAST, localRoundNumber = 2)).reversedScores(27_000)
        assertEquals(first.roundNumber, repeated.roundNumber)
        val matchId = Uuid.random()

        /**
         * 建立連莊的局完成摘要。
         *
         * @param settled 結算後的桌況。
         * @return 含指定分數的流局摘要。
         */
        fun completion(settled: TableState) = RoundCompletionSummary(
            outcomeId = "test:round_completed",
            classification = RoundCompletionClassification.EXHAUSTIVE_DRAW,
            beneficiaryPlayerIds = emptySet(),
            transitionDirective = RoundTransitionDirective.RepeatDealer,
            settledScoresByPlayerId = settled.players.associate { it.id to it.score },
            nextComboCountOverride = null,
        )
        val events = listOf(
            event(matchId, first.id, 1, 0L, HistoryFact.MatchStarted(first, GameFlowConfig(), emptyMap())),
            event(matchId, first.id, 2, 100L, HistoryFact.RoundCompleted(completion(repeated))),
            event(matchId, first.id, 3, 100L, HistoryFact.RoundStarted(repeated)).copy(transactionFirstSequence = 2),
            event(matchId, first.id, 4, 300L, HistoryFact.RoundCompleted(completion(next))),
            event(matchId, first.id, 5, 300L, HistoryFact.RoundStarted(next)).copy(transactionFirstSequence = 4),
            event(matchId, first.id, 6, 500L, HistoryFact.MatchCompleted("test:completed", next.players.associate { it.id to it.score }, emptyMap())),
        )
        val registries = bundledPersistenceRegistries()
        val document = CompactReplayCodec.encodeCompact(events, HistoryRecordingPersistenceMapper(registries), registries, ReplayPresentationNotes.NONE)

        listOf(25_000, 26_000, 27_000).forEachIndexed { index, score ->
            val roundNumber = index + 1
            val state = assertIs<ReplayReadResult.Success<HistoryRoundState>>(
                value = reader().readState(document, matchId, roundNumber, HistoryRoundPosition.Initial),
            ).value
            assertEquals(roundNumber, state.roundNumber)
            assertEquals(listOf(score, score), state.players.map { it.score })
        }
        assertEquals(ReplayReadError.SELECTION_NOT_FOUND, assertIs<ReplayReadResult.Failure>(reader().readEvents(document, matchId, 4, 0, 1)).error)
        listOf(1, 2).forEach { roundNumber ->
            val transactions = assertIs<ReplayReadResult.Success<HistoryRoundEvents>>(reader().readEvents(document, matchId, roundNumber, 0, 20)).value.transactions
            assertTrue(transactions.first().facts.none { it is HistoryReplayFact.Completion }, "Round $roundNumber opening must not carry a completion")
            assertTrue(transactions.last().facts.any { it is HistoryReplayFact.Completion }, "Round $roundNumber must end with its own completion")
        }
        val lastRound = assertIs<ReplayReadResult.Success<HistoryRoundEvents>>(reader().readEvents(document, matchId, 3, 0, 20)).value.transactions
        assertTrue(lastRound.first().facts.none { it is HistoryReplayFact.Completion }, "The final round opening must not carry the previous completion")
    }

    /** 整份檢查的上限剛好等於用量最多的一次查詢：這時通過，再少一單位就回報超過上限。讀完一整局需要的工作量則更多。 */
    @Test
    fun `the whole read accepts exactly the replays every query can read`() = runTest {
        val table = FakeRiichiTableStateFactory.create(
            players = List(2) { FakeMahjongPlayerFactory.create(discardPile = RiichiDiscardPile()) },
            config = RiichiRuleConfig(),
        )
        val matchId = Uuid.random()
        val transactionCount = HistoryQueryLimits.MAX_ROUND_STATES * 2
        val events = List(transactionCount) { index ->
            val fact = when (index) {
                0 -> HistoryFact.MatchStarted(table, GameFlowConfig(), emptyMap())
                transactionCount - 1 -> HistoryFact.MatchCompleted("test:completed", table.players.associate { it.id to index - 1 }, emptyMap())
                else -> HistoryFact.TableChanged(HistoryTableResult.Checkpoint("test:checkpoint", table.reversedScores(index)))
            }
            event(matchId, table.id, index + 1L, index * 100L, fact)
        }
        val registries = bundledPersistenceRegistries()
        val document = CompactReplayCodec.encodeCompact(events, HistoryRecordingPersistenceMapper(registries), registries, ReplayPresentationNotes.NONE)
        suspend fun usage(first: Int, count: Int): ReplayReadDiagnostics {
            val start = if (first < 0) HistoryRoundPosition.Initial else HistoryRoundPosition.AfterTransaction(first)
            return assertIs<ReplayReadResult.Success<*>>(reader().readStates(document, matchId, 1, start, count, includeStepFrames = true)).diagnostics
        }

        val queries = (-1 until transactionCount).map { usage(it, HistoryQueryLimits.MAX_ROUND_STATES) }
        val largestStates = queries.maxOf { it.workUnits }
        val largestStrings = queries.maxOf { it.expandedStringBytes }
        val largestEvents = (0 until transactionCount).maxOf { start ->
            assertIs<ReplayReadResult.Success<*>>(reader().readEvents(document, matchId, 1, start, 20)).diagnostics.workUnits
        }

        assertTrue(largestEvents <= largestStates, "An event page needs more work than any page of states")
        assertTrue(usage(-1, transactionCount + 1).workUnits > largestStates, "The round is too short to tell a query from a whole read")
        assertIs<ReplayReadResult.Success<Unit>>(reader(ReplayReadLimits(maxWorkUnits = largestStates)).readAll(document, matchId))
        assertEquals(ReplayReadResult.Failure(ReplayReadError.LIMIT_EXCEEDED), reader(ReplayReadLimits(maxWorkUnits = largestStates - 1)).readAll(document, matchId))
        assertIs<ReplayReadResult.Success<Unit>>(reader(ReplayReadLimits(maxExpandedStringBytes = largestStrings)).readAll(document, matchId))
        assertEquals(ReplayReadResult.Failure(ReplayReadError.LIMIT_EXCEEDED), reader(ReplayReadLimits(maxExpandedStringBytes = largestStrings - 1)).readAll(document, matchId))
    }

    /** 建立由正式 [CompactReplayCodec] 產生的重播文件。 */
    private fun fixture(): Fixture {
        val base = FakeRiichiTableStateFactory.create(players = listOf(FakeMahjongPlayerFactory.create(discardPile = RiichiDiscardPile()), FakeMahjongPlayerFactory.create(discardPile = RiichiDiscardPile())), currentPlayerIndex = 1, config = RiichiRuleConfig())
        val table = base.copy(players = base.players.reversed())
        val newTile = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 5))
        val changed = table.copy(players = table.players.mapIndexed { index, player -> if (index == 0) player.copy(score = player.score + 100, hand = player.hand.copy(lastDrawn = newTile)) else player })
        val settled = changed.copy(players = changed.players.map { player -> player.copy(score = player.score + if (player.initialSeatIndex == 0) 250 else -250) })
        val matchId = Uuid.random()
        val events = listOf(
            event(matchId, table.id, 1, 0L, HistoryFact.MatchStarted(table, GameFlowConfig(), emptyMap())),
            event(matchId, table.id, 2, 125L, HistoryFact.TableChanged(HistoryTableResult.Checkpoint("test:checkpoint", changed))),
            event(matchId, table.id, 3, 250L, HistoryFact.RoundCompleted(RoundCompletionSummary("test:round_completed", RoundCompletionClassification.EXHAUSTIVE_DRAW, emptySet(), transitionDirective = RoundTransitionDirective.PassToNextSeat, settledScoresByPlayerId = settled.players.associate { it.id to it.score }, nextComboCountOverride = null))),
            event(matchId, table.id, 4, 250L, HistoryFact.MatchCompleted("test:completed", settled.players.associate { it.id to it.score }, emptyMap())).copy(transactionFirstSequence = 3),
            event(matchId, table.id, 5, 250L, HistoryFact.TableChanged(HistoryTableResult.Checkpoint("test:settled", settled))).copy(transactionFirstSequence = 3),
        )
        val registries = bundledPersistenceRegistries()
        return Fixture(CompactReplayCodec.encodeCompact(events, HistoryRecordingPersistenceMapper(registries), registries, ReplayPresentationNotes.NONE), matchId, table, changed, settled)
    }

    /**
     * 建立流局動作與局完成摘要分屬不同交易的正式 Replay 文件。
     *
     * @param scores 流局結算交易寫入的玩家分數，依初始座位排列。
     * @param intermediateScores 流局結算後、局完成前的額外分數。沒有時為 null。
     * @param statusesBySeat 局完成摘要中規則自訂的玩家結算狀態，依初始座位。
     * @param paymentReasonsBySeat 局完成摘要中各玩家因各原因收付的分數，依初始座位。
     * @param roundTotalLinesBySeat 整局合計中各玩家的收付，依初始座位，每位玩家從 25,000 分開始。有值時局完成摘要帶著整局合計，
     *   同一筆交易另記一筆整局合計事實。沒有時為 null。
     * @return 正式編碼的流局測試 Replay fixture。
     */
    private fun exhaustiveDrawFixture(
        scores: List<Int>,
        intermediateScores: List<Int>? = null,
        statusesBySeat: Map<Int, String> = emptyMap(),
        paymentReasonsBySeat: Map<Int, List<SettlementPaymentReason>> = emptyMap(),
        roundTotalLinesBySeat: Map<Int, List<SettlementPaymentReason>>? = null,
    ): Fixture {
        require(scores.size == 2)
        require(intermediateScores == null || intermediateScores.size == 2)
        val base = FakeRiichiTableStateFactory.create(
            players = listOf(
                FakeMahjongPlayerFactory.create(discardPile = RiichiDiscardPile()),
                FakeMahjongPlayerFactory.create(discardPile = RiichiDiscardPile()),
            ),
            currentPlayerIndex = 1,
            config = RiichiRuleConfig(),
        )
        val table = base.copy(players = base.players.reversed()).reversedScores(25_000)
        val settled = table.copy(
            players = table.players.map { player ->
                player.copy(score = scores[player.initialSeatIndex])
            },
        )
        val intermediate = intermediateScores?.let { values ->
            settled.copy(
                players = settled.players.map { player ->
                    player.copy(score = values[player.initialSeatIndex])
                },
            )
        }
        val matchId = Uuid.random()
        val settledScores = settled.players.associate { it.id to it.score }
        val roundTotal = roundTotalLinesBySeat?.let { lines ->
            RoundTotal(
                players = settled.players.map { player ->
                    RoundTotalPlayer(player.id, previousScore = 25_000, currentScore = player.score, lines = lines[player.initialSeatIndex].orEmpty())
                },
            )
        }
        val completionSequence = if (intermediate == null) 4L else 5L
        val actionResult = HistoryActionResult(
            affectedTileIds = emptyList(),
            newlyRevealedTileIds = emptyList(),
            remainingWallTileCount = settled.tileWall.remainingCount,
            reservedWallTileIds = settled.reservedWallTiles.map { it.id },
            scoresByPlayerId = settledScores,
            nextPlayerId = settled.currentPlayer.id,
        )
        val events = buildList {
            add(event(matchId, table.id, 1, 0L, HistoryFact.MatchStarted(table, GameFlowConfig(), emptyMap())))
            add(event(matchId, table.id, 2, 100L, HistoryFact.ActionAccepted(GameAction.ExhaustiveDraw(RiichiExhaustiveDrawReason.Normal), actionResult)))
            add(event(matchId, table.id, 3, 100L, HistoryFact.TableChanged(HistoryTableResult.Checkpoint("test:exhaustive_draw_settled", settled))).copy(transactionFirstSequence = 2))
            if (intermediate != null) {
                add(event(matchId, table.id, 4, 150L, HistoryFact.TableChanged(HistoryTableResult.Checkpoint("test:intermediate_change", intermediate))))
            }
            add(
                element = event(
                    matchId = matchId,
                    venueId = table.id,
                    sequence = completionSequence,
                    time = 200L,
                    fact = HistoryFact.RoundCompleted(
                        summary = RoundCompletionSummary(
                            outcomeId = "test:exhaustive_draw",
                            classification = RoundCompletionClassification.EXHAUSTIVE_DRAW,
                            beneficiaryPlayerIds = emptySet(),
                            transitionDirective = RoundTransitionDirective.PassToNextSeat,
                            settledScoresByPlayerId = settledScores,
                            nextComboCountOverride = null,
                            settlementStatusIdsByPlayerId = statusesBySeat.mapKeys { (seat, _) -> settled.players.single { it.initialSeatIndex == seat }.id },
                            paymentReasonsByPlayerId = paymentReasonsBySeat.mapKeys { (seat, _) -> settled.players.single { it.initialSeatIndex == seat }.id },
                            roundTotal = roundTotal,
                        ),
                    ),
                ),
            )
            if (roundTotal != null) {
                add(
                    element = event(matchId, table.id, completionSequence + 1, 200L, HistoryFact.RoundTotalSettled("test:exhaustive_draw", roundTotal))
                        .copy(transactionFirstSequence = completionSequence),
                )
            }
            add(event(matchId, table.id, completionSequence + if (roundTotal == null) 1 else 2, 300L, HistoryFact.MatchCompleted("test:completed", settledScores, emptyMap())))
        }
        val registries = bundledPersistenceRegistries()
        return Fixture(CompactReplayCodec.encodeCompact(events, HistoryRecordingPersistenceMapper(registries), registries, ReplayPresentationNotes.NONE), matchId, table, settled, settled)
    }

    /**
     * 建立本局不結算就結束、局完成摘要與終局分配供託記在同一筆交易的正式 Replay 文件。
     *
     * @param classification 局完成摘要的分類：強制結束或途中流局。
     * @return [Fixture.changed] 是本局結束時的桌況，[Fixture.settled] 是終局分配供託後的桌況。
     */
    private fun terminalCompletionFixture(classification: RoundCompletionClassification): Fixture {
        val concealed = List(2) { FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 5)) }
        val discarded = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 9))
        val base = FakeRiichiTableStateFactory.create(
            players = listOf(
                FakeMahjongPlayerFactory.create(hand = Hand(tiles = concealed), discardPile = RiichiDiscardPile()),
                FakeMahjongPlayerFactory.create(discardPile = RiichiDiscardPile(_entries = listOf(DiscardEntry(tile = discarded)))),
            ),
            currentPlayerIndex = 1,
            config = RiichiRuleConfig(),
        )
        val table = base.copy(players = base.players.reversed()).reversedScores(25_000)
        val conclusion = when (classification) {
            RoundCompletionClassification.FORCED_END -> RoundConclusion.ForcedEnd
            else -> RoundConclusion.AbortiveDraw(RiichiExhaustiveDrawReason.SuuchaRiichi)
        }
        val ended = table.copy(turnPhase = TurnPhase.RoundOver(conclusion))
        val allocated = ended.copy(players = ended.players.map { player -> player.copy(score = player.score + if (player.initialSeatIndex == 0) 1_000 else 0) })
        val endedScores = ended.players.associate { it.id to it.score }
        val summary = RoundCompletionSummary(
            outcomeId = when (classification) {
                RoundCompletionClassification.FORCED_END -> RoundConclusion.ForcedEnd.OUTCOME_ID
                RoundCompletionClassification.EXTENSION -> "test:extension"
                else -> RiichiExhaustiveDrawReason.SuuchaRiichi.id
            },
            classification = classification,
            beneficiaryPlayerIds = emptySet(),
            transitionDirective = RoundTransitionDirective.PassToNextSeat,
            settledScoresByPlayerId = endedScores,
            nextComboCountOverride = if (classification == RoundCompletionClassification.FORCED_END) 3 else null,
        )
        val matchId = Uuid.random()
        val events = listOf(
            event(matchId, table.id, 1, 0L, HistoryFact.MatchStarted(table, GameFlowConfig(), emptyMap())),
            event(matchId, table.id, 2, 100L, HistoryFact.TableChanged(HistoryTableResult.Checkpoint("test:ended", ended))),
            event(matchId, table.id, 3, 200L, HistoryFact.RoundCompleted(summary)),
            event(matchId, table.id, 4, 200L, HistoryFact.MatchCompleted("test:completed", allocated.players.associate { it.id to it.score }, emptyMap()))
                .copy(transactionFirstSequence = 3),
            event(matchId, table.id, 5, 200L, HistoryFact.TableChanged(HistoryTableResult.Checkpoint("test:allocated", allocated))).copy(transactionFirstSequence = 3),
        )
        val registries = bundledPersistenceRegistries()
        return Fixture(CompactReplayCodec.encodeCompact(events, HistoryRecordingPersistenceMapper(registries), registries, ReplayPresentationNotes.NONE), matchId, table, ended, allocated)
    }

    /** 建立語意上對應反應完成後才成立途中流局的正式 Replay 文件。 */
    private fun postReactionAbortiveDrawFixture(): Fixture {
        val table = FakeRiichiTableStateFactory.create(
            players = List(4) { FakeMahjongPlayerFactory.create(discardPile = RiichiDiscardPile()) },
            currentPlayerIndex = 1,
            config = RiichiRuleConfig(),
        ).reversedScores(25_000)
        val abortiveAction = GameAction.ExhaustiveDraw(RiichiExhaustiveDrawReason.SuuchaRiichi)
        val abortiveState = table.copy(players = table.players.map { it.recordAction(abortiveAction) })
        val matchId = Uuid.random()
        val scores = abortiveState.players.associate { it.id to it.score }
        val actionResult = HistoryActionResult(
            affectedTileIds = emptyList(),
            newlyRevealedTileIds = emptyList(),
            remainingWallTileCount = abortiveState.tileWall.remainingCount,
            reservedWallTileIds = abortiveState.reservedWallTiles.map { it.id },
            scoresByPlayerId = scores,
            nextPlayerId = abortiveState.currentPlayer.id,
        )
        val events = listOf(
            event(matchId, table.id, 1, 0L, HistoryFact.MatchStarted(table, GameFlowConfig(), emptyMap())),
            event(matchId, table.id, 2, 100L, HistoryFact.ActionAccepted(GameAction.Pass, actionResult))
                .copy(actorPlayerId = table.players[1].id),
            event(matchId, table.id, 3, 100L, HistoryFact.ReactionResolved(null, null)).copy(transactionFirstSequence = 2),
            event(matchId, table.id, 4, 100L, HistoryFact.ActionAccepted(abortiveAction, actionResult)).copy(transactionFirstSequence = 2),
            event(
                matchId = matchId,
                venueId = table.id,
                sequence = 5,
                time = 100L,
                fact = HistoryFact.TableChanged(HistoryTableResult.Checkpoint("test:post_reaction_abortive_draw", abortiveState)),
            ).copy(transactionFirstSequence = 2),
            event(
                matchId = matchId,
                venueId = table.id,
                sequence = 6,
                time = 200L,
                fact = HistoryFact.RoundCompleted(
                    summary = RoundCompletionSummary(
                        outcomeId = RiichiExhaustiveDrawReason.SuuchaRiichi.id,
                        classification = RoundCompletionClassification.ABORTIVE_DRAW,
                        beneficiaryPlayerIds = emptySet(),
                        transitionDirective = RoundTransitionDirective.RepeatDealer,
                        settledScoresByPlayerId = scores,
                        nextComboCountOverride = null,
                    ),
                ),
            ),
            event(matchId, table.id, 7, 200L, HistoryFact.MatchCompleted("test:completed", scores, emptyMap())).copy(transactionFirstSequence = 6),
        )
        val registries = bundledPersistenceRegistries()
        return Fixture(CompactReplayCodec.encodeCompact(events, HistoryRecordingPersistenceMapper(registries), registries, ReplayPresentationNotes.NONE), matchId, table, abortiveState, abortiveState)
    }

    /**
     * 建立包含立直後胡牌、續局分數變化與後續局結算的正式 Replay 文件。
     *
     * @param useWinRuleEffect 是否以 WIN 規則效果取代獨立胡牌結算事實。
     * @param recordWinSettlement 是否記錄實際胡牌交易。關閉時驗證缺少明細的安全處理。
     * @return 正式編碼的測試 Replay fixture。
     */
    private fun continuingWinFixture(useWinRuleEffect: Boolean = false, recordWinSettlement: Boolean = true): Fixture {
        val base = FakeRiichiTableStateFactory.create(players = listOf(FakeMahjongPlayerFactory.create(discardPile = RiichiDiscardPile()), FakeMahjongPlayerFactory.create(discardPile = RiichiDiscardPile())), currentPlayerIndex = 1, config = RiichiRuleConfig())
        val table = base.reversedScores(25000)
        val winner = table.players.first()
        val beforeWin = table.copy(players = table.players.map { player -> player.copy(score = 24000) })
        val changed = beforeWin.copy(players = beforeWin.players.map { player -> if (player.initialSeatIndex == winner.initialSeatIndex) player.copy(score = 26000) else player })
        val continued = changed.copy(players = changed.players.map { player -> if (player.initialSeatIndex == winner.initialSeatIndex) player.copy(score = 23000) else player })
        val details = HistoryWinDetails(
            playerId = winner.id,
            detailFields = listOf(
                WinSettlementDetailField(
                    id = "mahjongcraft:yaku",
                    value = WinSettlementDetailValue.Entries(listOf(WinSettlementDetailEntry("mahjongcraft:yaku/test", WinSettlementQuantity("mahjongcraft:han", 1)))),
                ),
                WinSettlementDetailField(
                    id = "test:bonus_faces",
                    value = WinSettlementDetailValue.TileFaces(
                        faces = listOf(Tile.Honor.North, Tile.Extension(TileTypeId.parse("test:bonus_face")), Tile.Numeric(Tile.Suit.Character, 9), Tile.Honor.North).map(::TileFaceView) +
                            TileFaceView(Tile.Numeric(Tile.Suit.Dot, 5), appearanceId = "test:style"),
                    ),
                ),
                WinSettlementDetailField("mahjongcraft:dora", WinSettlementDetailValue.TileFaces(listOf(TileFaceView(Tile.Numeric(Tile.Suit.Character, 9))))),
            ),
        )
        val matchId = Uuid.random()
        val events = listOf(
            event(matchId, table.id, 1, 0L, HistoryFact.MatchStarted(table, GameFlowConfig(), emptyMap())),
            event(matchId, table.id, 2, 100L, HistoryFact.TableChanged(HistoryTableResult.Checkpoint("test:riichi", beforeWin))),
            event(matchId, table.id, 3, 200L, HistoryFact.TableChanged(HistoryTableResult.Checkpoint("test:win", changed))),
            event(
                matchId = matchId,
                venueId = table.id,
                sequence = 4,
                time = 200L,
                fact = if (!recordWinSettlement) {
                    HistoryFact.ReactionResolved(null, null)
                } else if (useWinRuleEffect) {
                    HistoryFact.RuleEffectResolved(
                        reasonId = "test:win_effect",
                        roundCompletion = RoundCompletionSummary(
                            outcomeId = "test:ron",
                            classification = RoundCompletionClassification.WIN,
                            beneficiaryPlayerIds = setOf(winner.id),
                            transitionDirective = RoundTransitionDirective.PassToNextSeat,
                            settledScoresByPlayerId = changed.players.associate { it.id to it.score },
                            nextComboCountOverride = null,
                        ),
                        winDetails = listOf(details),
                    )
                } else {
                    HistoryFact.WinSettled("test:ron", listOf(details))
                },
            ).copy(transactionFirstSequence = 3),
            event(matchId, table.id, 5, 300L, HistoryFact.TableChanged(HistoryTableResult.Checkpoint("test:continuation", continued))),
            event(matchId, table.id, 6, 400L, HistoryFact.RoundCompleted(RoundCompletionSummary("test:win", RoundCompletionClassification.WIN, setOf(winner.id), transitionDirective = RoundTransitionDirective.PassToNextSeat, settledScoresByPlayerId = continued.players.associate { it.id to it.score }, nextComboCountOverride = null))),
            event(matchId, table.id, 7, 400L, HistoryFact.MatchCompleted("test:completed", continued.players.associate { it.id to it.score }, emptyMap())).copy(transactionFirstSequence = 6),
        )
        val registries = bundledPersistenceRegistries()
        return Fixture(CompactReplayCodec.encodeCompact(events, HistoryRecordingPersistenceMapper(registries), registries, ReplayPresentationNotes.NONE), matchId, table, changed, continued)
    }

    /**
     * 將測試桌況的玩家分數統一設為指定值。
     *
     * @param score 每位玩家的新分數。
     * @return 分數更新後的桌況。
     */
    private fun TableState.reversedScores(score: Int): TableState = copy(players = players.map { it.copy(score = score) })

    /**
     * 建立正式編碼器需要的有序歷史事件。
     *
     * @param matchId 對局識別碼。
     * @param venueId 場地識別碼。
     * @param sequence 事件與交易序號。
     * @param time 保存的 Unix epoch 毫秒時間戳記。
     * @param fact 語意事實。
     * @return 同局有序事件。
     */
    private fun event(matchId: Uuid, venueId: Uuid, sequence: Long, time: Long, fact: HistoryFact) = HistoryOutboxEvent(matchId, venueId, 1, sequence, sequence, time, null, fact)

    /**
     * 在正式文件中故意破壞初始投影，保留其他字典與交易資料。
     *
     * @param document 正式文件。
     * @param transform 測試用破壞操作。
     * @return 重新字典化的破損文件。
     */
    private fun changeInitial(document: JsonObject, transform: (JsonObject) -> JsonObject): JsonObject {
        val content = CompactReplayDictionary.decode(document.getValue("payload").jsonObject).jsonObject
        val rounds = content.getValue("rounds").jsonArray.toMutableList()
        val round = rounds.first().jsonObject
        rounds[0] = JsonObject(round + ("initial" to transform(round.getValue("initial").jsonObject)))
        return JsonObject(document + ("payload" to CompactReplayDictionary.encode(JsonObject(content + ("rounds" to JsonArray(rounds))))))
    }

    /**
     * 正式編碼器文件及其預期桌況。
     *
     * @property document 正式編碼文件。
     * @property matchId 對局識別碼。
     * @property table 開局桌況。
     * @property changed 第二筆交易完成後桌況。
     * @property settled 提供結算摘要分數的預期桌況。
     */
    private data class Fixture(
        val document: JsonObject,
        val matchId: Uuid,
        val table: TableState,
        val changed: TableState,
        val settled: TableState,
    )
}
