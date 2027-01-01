package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryStepFrame
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryTableChange
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryTableResult
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryTileAudience
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryTilePresentation
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryOutboxEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingState
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingTerminal
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryQueryLimits
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundPosition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryStoredMatchState
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.format.persistence.history.HistoryOutboxEventPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.history.HistoryRecordingPersistenceMapper
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.CompactReplayCodec
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.CompactReplayRoundReader
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.DecodedReplayTransaction
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayPresentationNotes
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayReadLimits
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayReadResult
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayRoundVisitor
import com.doublemoon1119.mahjongcraft.format.persistence.version.ConsecutiveMigrations
import com.doublemoon1119.mahjongcraft.logic.base.FlowerTiles
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.component.ComponentViewSet
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.PlainDiscardPile
import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.logic.table.TileWall
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDiscardPile
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.riichiTableComponents
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.bundledPersistenceRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.StorageLog
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.StorageLogLevel
import com.doublemoon1119.mahjongcraft.storage.common.testing.SilentStorageLog
import com.doublemoon1119.mahjongcraft.storage.common.testing.createTestDirectory
import com.doublemoon1119.mahjongcraft.storage.common.testing.executeSql
import com.doublemoon1119.mahjongcraft.storage.common.testing.querySql
import com.doublemoon1119.mahjongcraft.storage.common.testing.resolve
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlinx.coroutines.test.runTest
import kotlinx.io.files.Path
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證完整返回房間後才刪除原始事件並保存可重啟的 Replay。 */
class HistoryArchiveServiceTest {
    /** 封存擷取指定場次的資料，即使外部描述來源之後消失仍可讀取。 */
    @Test
    fun `archive stores the exact match appearance before its source is released`() = runTest {
        val captured = mutableMapOf<Pair<Uuid, Uuid>, String>()
        val fixture = openArchive("mahjongcraft-history-role-", appearanceFor = { match, player -> captured[match to player] })
        val events = fixture.matchEvents()
        val opening = events.first().fact as HistoryFact.MatchStarted
        val actor = opening.tableState.players.first().id
        val role = """{"character":"tile_mascot","name":"Original actor"}"""
        captured[fixture.matchId to actor] = role
        val withAi = events.mapIndexed { index, event -> if (index == 0) event.copy(fact = opening.copy(aiPlayerStrategyKeys = mapOf(actor to "mahjongcraft:random"))) else event }
        fixture.database.appendPendingBatch(withAi.map(fixture::record))
        assertEquals(1, fixture.service.archiveReady(fixture.database, AuthoritativeStateSnapshot(), scanAllPending = true))
        captured.clear()
        val stored = fixture.database.readCharacterAppearances(fixture.matchId.toString())
        assertEquals(setOf(actor.toString()), stored.keys)
        assertEquals(role, stored.getValue(actor.toString()))
    }

    /** 中途終止事實與終端證據保留為部分紀錄，不封存或刪除待寫事件。 */
    @Test
    fun `aborted history remains partial and never archives as a completed replay`() = runTest {
        val fixture = openArchive("mahjongcraft-history-aborted-")
        val opening = fixture.matchEvents().take(2)
        val aborted = opening.last().copy(
            sequence = 3,
            transactionFirstSequence = 3,
            occurredAtEpochMillis = 300,
            fact = HistoryFact.MatchAborted("test:aborted"),
        )
        val records = (opening + aborted).map(fixture::record)
        fixture.database.appendPendingBatch(records)
        fixture.database.recordTerminals(
            terminals = listOf(HistoryTerminalRecord(fixture.matchId.toString(), fixture.tableId.toString(), 300, completed = false)),
        )

        assertEquals(0, fixture.service.archiveReady(fixture.database, AuthoritativeStateSnapshot(), scanAllPending = false))
        assertEquals(0, fixture.service.archiveReady(fixture.database, AuthoritativeStateSnapshot(), scanAllPending = true))
        assertEquals(records, fixture.database.readPending(fixture.matchId.toString()))
        assertEquals(emptySet(), fixture.database.readReplayIds())
        assertEquals(HistoryStoredMatchState.PARTIAL, fixture.database.readStatistics().matchStates[fixture.matchId.toString()])
        assertEquals(null, fixture.service.lastArchiveError)
    }

    /** 相同規則局號的重複莊局必須以實際出現順序建立唯一 SQL round 索引。 */
    @Test
    fun `archive assigns distinct round indexes to repeated round numbers`() = runTest {
        val tableId = Uuid.random()
        val matchId = Uuid.random()
        val table = FakeRiichiTableStateFactory.create(
            id = tableId,
            players = listOf(
                FakeMahjongPlayerFactory.create(Wind.EAST, discardPile = RiichiDiscardPile()),
                FakeMahjongPlayerFactory.create(Wind.SOUTH, discardPile = RiichiDiscardPile()),
                FakeMahjongPlayerFactory.create(Wind.WEST, discardPile = RiichiDiscardPile()),
                FakeMahjongPlayerFactory.create(Wind.NORTH, discardPile = RiichiDiscardPile()),
            ),
            config = RiichiRuleConfig(),
            roundNumber = 1,
        )
        val events = listOf(
            HistoryOutboxEvent(
                matchId = matchId,
                venueId = tableId,
                roundNumber = 1,
                sequence = 1,
                transactionFirstSequence = 1,
                occurredAtEpochMillis = 100,
                actorPlayerId = null,
                fact = HistoryFact.MatchStarted(table, GameFlowConfig(), emptyMap()),
            ),
            HistoryOutboxEvent(
                matchId = matchId,
                venueId = tableId,
                roundNumber = 1,
                sequence = 2,
                transactionFirstSequence = 2,
                occurredAtEpochMillis = 200,
                actorPlayerId = null,
                fact = HistoryFact.RoundStarted(table),
            ),
            HistoryOutboxEvent(
                matchId = matchId,
                venueId = tableId,
                roundNumber = 1,
                sequence = 3,
                transactionFirstSequence = 3,
                occurredAtEpochMillis = 300,
                actorPlayerId = null,
                fact = HistoryFact.RoundStarted(table),
            ),
            HistoryOutboxEvent(
                matchId = matchId,
                venueId = tableId,
                roundNumber = 1,
                sequence = 4,
                transactionFirstSequence = 4,
                occurredAtEpochMillis = 400,
                actorPlayerId = null,
                fact = HistoryFact.MatchCompleted("test:complete", emptyMap(), emptyMap()),
            ),
            HistoryOutboxEvent(
                matchId = matchId,
                venueId = tableId,
                roundNumber = 1,
                sequence = 5,
                transactionFirstSequence = 5,
                occurredAtEpochMillis = 500,
                actorPlayerId = null,
                fact = HistoryFact.ReturnedToRoom,
            ),
        )
        val registries = bundledPersistenceRegistries()
        val mapper = HistoryRecordingPersistenceMapper(registries)
        val modules = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)
        val service = HistoryArchiveService(mapper, registries, modules, { null }, ReplayPresentationNotes.NONE, SilentStorageLog)
        val path = createTestDirectory("mahjongcraft-history-repeated-round-").resolve("history.sqlite")
        val database = openHistory(path)
        database.appendPendingBatch(
            records = events.map { event ->
                PendingHistoryRecord(
                    matchId = event.matchId.toString(),
                    sequence = event.sequence,
                    roundNumber = event.roundNumber,
                    occurredAtEpochMillis = event.occurredAtEpochMillis,
                    payloadVersion = 1,
                    payload = Json.encodeToString(HistoryOutboxEventPersistenceDto.serializer(), mapper.encodePendingEvent(event)),
                )
            },
        )

        assertEquals(1, service.archiveReady(database, AuthoritativeStateSnapshot(), scanAllPending = true))
        assertEquals(
            expected = listOf<Long?>(1L, 2L, 3L),
            actual = querySql(path, "SELECT round_number FROM history_round WHERE match_id = ? ORDER BY round_number", matchId.toString()) { it.getLong(0) },
        )
        val decoded = CompactReplayCodec.decodeCompact(Json.parseToJsonElement(readStoredReplay(path, matchId.toString())).jsonObject)
        assertEquals(3, decoded.size)
        assertTrue(decoded.all { it.isNotEmpty() })
    }

    /** 每一次查詢都讀得到含中間段落的牌譜時保留它們，整場合計超過單次查詢的上限也一樣；有一次查詢讀不到時才捨棄。 */
    @Test
    fun `archive drops step frames only when a query could not read them`() = runTest {
        val fixture = openArchive("mahjongcraft-history-step-frames-")
        val events = fixture.framedMatchEvents(roundCount = 6)
        val registries = bundledPersistenceRegistries()
        val framed = fixture.service.encodeReplay(events)
        assertTrue(framed.hasFrames())
        val reader = CompactReplayRoundReader(registries.componentViews)
        val largestQuery = (1..6).maxOf { round ->
            val states = reader.readStates(framed, fixture.matchId, round, HistoryRoundPosition.Initial, HistoryQueryLimits.MAX_ROUND_STATES, includeStepFrames = true)
            assertIs<ReplayReadResult.Success<*>>(states).diagnostics.workUnits
        }
        assertFailsWith<IllegalArgumentException>("The match is too short to tell a query from the whole match") {
            CompactReplayCodec.visitRounds(framed, IgnoredRounds, ReplayReadLimits(maxWorkUnits = largestQuery))
        }

        fixture.database.appendPendingBatch(events.map(fixture::record))
        val exact = fixture.newService(PendingHistoryEvents(), replayReadLimits = ReplayReadLimits(maxWorkUnits = largestQuery))
        assertEquals(1, exact.archiveReady(fixture.database, AuthoritativeStateSnapshot(), scanAllPending = true))
        assertTrue(Json.parseToJsonElement(readStoredReplay(fixture.path, fixture.matchId.toString())).jsonObject.hasFrames())

        val tighter = fixture.newService(PendingHistoryEvents(), replayReadLimits = ReplayReadLimits(maxWorkUnits = largestQuery - 1))
        assertFalse(tighter.encodeReplay(events).hasFrames())
    }

    /** 只有中間段落讓牌張呈現的種類超過讀取上限時，同樣改用不含中間段落的牌譜封存。 */
    @Test
    fun `archive drops step frames whose presentations exceed the read limit`() = runTest {
        val fixture = openArchive("mahjongcraft-history-frame-presentations-")
        val frameCount = 6 * FRAMED_TRANSACTIONS_PER_ROUND
        val events = fixture.framedMatchEvents(roundCount = 6, presentationsPerFrame = ReplayReadLimits().maxPresentationTypes / frameCount + 1)

        fixture.database.appendPendingBatch(events.map(fixture::record))

        assertEquals(1, fixture.service.archiveReady(fixture.database, AuthoritativeStateSnapshot(), scanAllPending = true))
        assertFalse(Json.parseToJsonElement(readStoredReplay(fixture.path, fixture.matchId.toString())).jsonObject.hasFrames())
    }

    /** 只走過整場牌譜，不保留內容。 */
    private object IgnoredRounds : ReplayRoundVisitor {
        override fun round(number: Int, openingTileTypes: List<Int>, initial: JsonElement) = Unit

        override fun transaction(transaction: DecodedReplayTransaction) = Unit
    }

    /** 判斷牌譜中有沒有中間段落。 */
    private fun JsonObject.hasFrames(): Boolean = CompactReplayCodec.decodeCompact(this).flatten().any { it.frames.isNotEmpty() }

    /** 不含中間段落仍超過讀取上限的牌譜寫入後會打不開，因此保留原始事件，讀得回來時再封存。 */
    @Test
    fun `a match whose replay exceeds the read limit keeps its events`() = runTest {
        val fixture = openArchive("mahjongcraft-history-oversized-")
        val records = fixture.matchEvents().map(fixture::record)
        fixture.database.appendPendingBatch(records)
        val limited = fixture.newService(PendingHistoryEvents(), replayQueryBytes = 1)

        repeat(2) { assertEquals(0, limited.archiveReady(fixture.database, AuthoritativeStateSnapshot(), scanAllPending = true)) }

        assertEquals("The replay exceeds the read limits", limited.lastArchiveError)
        assertEquals(records, fixture.database.readPending(fixture.matchId.toString()))
        assertEquals(emptySet(), fixture.database.readReplayIds())
        assertEquals(1, fixture.service.archiveReady(fixture.database, AuthoritativeStateSnapshot(), scanAllPending = true))
    }

    /** 位元組數在上限內、但查詢需要的工作量超過上限的牌譜同樣打不開，因此保留原始事件。 */
    @Test
    fun `a match whose replay needs more work than a query allows keeps its events`() = runTest {
        val fixture = openArchive("mahjongcraft-history-query-work-")
        val records = fixture.matchEvents().map(fixture::record)
        fixture.database.appendPendingBatch(records)
        val limited = fixture.newService(PendingHistoryEvents(), replayReadLimits = ReplayReadLimits(maxWorkUnits = 100L))

        assertEquals(0, limited.archiveReady(fixture.database, AuthoritativeStateSnapshot(), scanAllPending = true))

        assertEquals("The replay exceeds the read limits", limited.lastArchiveError)
        assertEquals(records, fixture.database.readPending(fixture.matchId.toString()))
        assertEquals(emptySet(), fixture.database.readReplayIds())
    }

    /** 平台提供的角色外觀含 NUL 字元時不保存那段文字，整場仍然封存。 */
    @Test
    fun `platform text with a nul character does not block the archive`() = runTest {
        val fixture = openArchive("mahjongcraft-history-nul-", appearanceFor = { _, _ -> "before \u0000 after" })
        fixture.database.appendPendingBatch(fixture.matchEvents().map(fixture::record))

        assertEquals(1, fixture.service.archiveReady(fixture.database, AuthoritativeStateSnapshot(), scanAllPending = true))

        assertEquals(emptyMap(), fixture.database.readCharacterAppearances(fixture.matchId.toString()))
    }

    /** 終局事件仍留在 Game 時不能提前封存。返回房間後可以原子封存。 */
    @Test
    fun `archive waits for return to room and removes pending only after replay is saved`() = runTest {
        val tableId = Uuid.random()
        val matchId = Uuid.random()
        val players = listOf(
            FakeMahjongPlayerFactory.create(Wind.EAST, discardPile = RiichiDiscardPile()),
            FakeMahjongPlayerFactory.create(Wind.SOUTH, discardPile = RiichiDiscardPile()),
            FakeMahjongPlayerFactory.create(Wind.WEST, discardPile = RiichiDiscardPile()),
            FakeMahjongPlayerFactory.create(Wind.NORTH, discardPile = RiichiDiscardPile()),
        )
        val table = FakeRiichiTableStateFactory.create(id = tableId, players = players, config = RiichiRuleConfig())
        val events = listOf(
            HistoryOutboxEvent(matchId, tableId, 1, 1, occurredAtEpochMillis = 100, actorPlayerId = null, fact = HistoryFact.MatchStarted(table, GameFlowConfig(), emptyMap())),
            HistoryOutboxEvent(matchId, tableId, 1, 2, occurredAtEpochMillis = 200, actorPlayerId = null, fact = HistoryFact.MatchCompleted("test:complete", emptyMap(), emptyMap())),
            HistoryOutboxEvent(matchId, tableId, 1, 3, occurredAtEpochMillis = 300, actorPlayerId = null, fact = HistoryFact.ReturnedToRoom),
        )
        val registries = bundledPersistenceRegistries()
        val mapper = HistoryRecordingPersistenceMapper(registries)
        val modules = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)
        val service = HistoryArchiveService(mapper, registries, modules, { null }, ReplayPresentationNotes.NONE, SilentStorageLog)
        val path = createTestDirectory("mahjongcraft-history-archive-").resolve("history.sqlite")
        val database = openHistory(path)
        database.appendPendingBatch(
            records = events.take(2).map { event ->
                PendingHistoryRecord(
                    matchId = event.matchId.toString(),
                    sequence = event.sequence,
                    roundNumber = event.roundNumber,
                    occurredAtEpochMillis = event.occurredAtEpochMillis,
                    payloadVersion = 1,
                    payload = Json.encodeToString(HistoryOutboxEventPersistenceDto.serializer(), mapper.encodePendingEvent(event)),
                )
            },
        )

        assertEquals(0, service.archiveReady(database, AuthoritativeStateSnapshot(), scanAllPending = true))
        assertEquals(2, database.readPending(matchId.toString()).size)
        val returned = events.last()
        database.appendPending(
            record = PendingHistoryRecord(
                matchId = returned.matchId.toString(),
                sequence = returned.sequence,
                roundNumber = returned.roundNumber,
                occurredAtEpochMillis = returned.occurredAtEpochMillis,
                payloadVersion = 1,
                payload = Json.encodeToString(HistoryOutboxEventPersistenceDto.serializer(), mapper.encodePendingEvent(returned)),
            ),
        )
        val active = Game(tableState = table, flowConfig = GameFlowConfig(), matchId = matchId)
        assertEquals(0, service.archiveReady(database, AuthoritativeStateSnapshot(games = mapOf(tableId to active)), scanAllPending = true))
        assertEquals(3, database.readPending(matchId.toString()).size)
        assertEquals(1, service.archiveReady(database, AuthoritativeStateSnapshot(), scanAllPending = true))
        val reopened = openHistory(path)
        assertEquals(emptyList(), reopened.readPending(matchId.toString()))
        assertTrue(matchId.toString() in reopened.readReplayIds())
    }

    /** 權威終局交易自動附加桌況變更時，封存仍須保留終局分數並移除原始事件。 */
    @Test
    fun `archive accepts store generated table change after match completion`() = runTest {
        val table = FakeRiichiTableStateFactory.create(
            players = listOf(
                FakeMahjongPlayerFactory.create(Wind.EAST, discardPile = RiichiDiscardPile()),
                FakeMahjongPlayerFactory.create(Wind.SOUTH, discardPile = RiichiDiscardPile()),
                FakeMahjongPlayerFactory.create(Wind.WEST, discardPile = RiichiDiscardPile()),
                FakeMahjongPlayerFactory.create(Wind.NORTH, discardPile = RiichiDiscardPile()),
            ),
            config = RiichiRuleConfig(),
            components = riichiTableComponents(potPoints = 1000),
        )
        val matchId = Uuid.random()
        val opening = HistoryOutboxEvent(
            matchId = matchId,
            venueId = table.id,
            roundNumber = table.roundNumber,
            sequence = 1,
            occurredAtEpochMillis = 100,
            actorPlayerId = null,
            fact = HistoryFact.MatchStarted(table, GameFlowConfig(), emptyMap()),
        )
        val game = Game(table, GameFlowConfig(), matchId = matchId)
        val store = AuthoritativeStateStore(historyRecordingEnabled = true)
        store.load(
            state = AuthoritativeStateSnapshot(
                games = mapOf(table.id to game),
                historyRecordingState = HistoryRecordingState(
                    nextSequenceByMatchId = mapOf(matchId to 2),
                    pendingEvents = listOf(opening),
                    decisionsByMatchId = mapOf(matchId to HistoryRecordingDecision.RECORDING),
                ),
            ),
        )
        val finalTable = table.copy(
            players = table.players.mapIndexed { index, player ->
                if (index == 0) player.copy(score = player.score + 1_000) else player
            },
            components = riichiTableComponents(potPoints = 0),
        )
        componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry).updateGame(
            gameId = table.id,
            history = { _, after, _ ->
                listOf(
                    element = HistoryEventDraft(
                        actorPlayerId = null,
                        fact = HistoryFact.MatchCompleted(
                            reasonId = "mahjongcraft:test_complete",
                            finalScoresByPlayerId = after!!.tableState.players.associate { it.id to it.score },
                            finalRanksByPlayerId = emptyMap(),
                        ),
                    ),
                )
            },
        ) { current ->
            current!!.copy(tableState = finalTable, isMatchOver = true, matchEndReasonId = "mahjongcraft:test_complete") to Unit
        }
        store.update { state ->
            AuthoritativeStateUpdate(
                state = state.copy(games = emptyMap()),
                result = Unit,
                historyDraftsByVenueId = mapOf(
                    pair = table.id to listOf(
                        element = HistoryEventDraft(
                            actorPlayerId = null,
                            fact = HistoryFact.ReturnedToRoom,
                        ),
                    ),
                ),
            )
        }
        val events = store.snapshot().historyRecordingState.pendingEvents
        assertEquals(HistoryFact.MatchCompleted::class, events[1].fact::class)
        assertEquals(HistoryFact.TableChanged::class, events[2].fact::class)
        assertEquals(events[1].transactionFirstSequence, events[2].transactionFirstSequence)
        assertEquals(HistoryFact.ReturnedToRoom, events[3].fact)

        val registries = bundledPersistenceRegistries()
        val mapper = HistoryRecordingPersistenceMapper(registries)
        val modules = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)
        val service = HistoryArchiveService(mapper, registries, modules, { null }, ReplayPresentationNotes.NONE, SilentStorageLog)
        val path = createTestDirectory("mahjongcraft-history-generated-table-change-").resolve("history.sqlite")
        val database = openHistory(path)
        database.appendPendingBatch(
            records = events.map { event ->
                PendingHistoryRecord(
                    matchId = event.matchId.toString(),
                    sequence = event.sequence,
                    roundNumber = event.roundNumber,
                    occurredAtEpochMillis = event.occurredAtEpochMillis,
                    payloadVersion = 1,
                    payload = Json.encodeToString(HistoryOutboxEventPersistenceDto.serializer(), mapper.encodePendingEvent(event)),
                )
            },
        )

        assertEquals(1, service.archiveReady(database, AuthoritativeStateSnapshot(), scanAllPending = true))
        assertEquals(emptyList(), database.readPending(matchId.toString()))
        assertTrue(matchId.toString() in database.readReplayIds())
        val replay = CompactReplayCodec.decodeCompact(Json.parseToJsonElement(readStoredReplay(path, matchId.toString())).jsonObject)
        val players = replay.last().last().projection.jsonObject.getValue("players").jsonArray
        assertEquals(finalTable.players.first().score, players.first().jsonObject.getValue("score").jsonPrimitive.int)
        assertEquals(
            expected = listOf<Long?>(finalTable.players.first().score.toLong()),
            actual = querySql(path, "SELECT final_score FROM history_participant_result WHERE match_id = ? AND seat_index = 0", matchId.toString()) { it.getLong(0) },
        )
    }

    /** 判斷為同一事件時視為一致，否則視為衝突。 */
    @Test
    fun `staged event comparison separates matches from conflicts`() {
        val stored = SAMPLE_RECORD
        val exact = { a: PendingHistoryRecord, b: PendingHistoryRecord -> a == b }

        assertEquals(StagedHistoryEventComparison.Matches, compareStagedHistoryEvent(stored, exact) { stored })
        assertEquals(StagedHistoryEventComparison.Conflicts, compareStagedHistoryEvent(stored, exact) { stored.copy(payload = "other") })
    }

    /** 編碼拋出例外時回報編碼失敗並保留原始例外，不當成內容衝突。 */
    @Test
    fun `staged event comparison keeps the encoding failure`() {
        val failure = IllegalStateException("unregistered extension")

        val comparison = compareStagedHistoryEvent(SAMPLE_RECORD, { _, _ -> error("Not compared") }) { throw failure }

        assertSame(failure, assertIs<StagedHistoryEventComparison.EncodingFailed>(comparison).error)
    }

    /** 資料庫內容無法讀取時回報讀取失敗並保留原始例外，不當成內容衝突。 */
    @Test
    fun `staged event comparison keeps the stored read failure`() {
        val failure = IllegalStateException("newer payload")

        val comparison = compareStagedHistoryEvent(SAMPLE_RECORD, { _, _ -> throw failure }) { SAMPLE_RECORD }

        assertSame(failure, assertIs<StagedHistoryEventComparison.StoredUnreadable>(comparison).error)
    }

    /** 舊版本的待寫事件先升級再解碼，封存的內容與以目前版本寫入的同一場相同。 */
    @Test
    fun `older pending events are upgraded before archiving`() = runTest {
        val older = openArchive("mahjongcraft-history-older-pending-", pendingEvents = PendingHistoryEvents(renamingChain()))
        val current = openArchive("mahjongcraft-history-current-pending-", pendingEvents = PendingHistoryEvents(renamingChain()))
        val events = older.matchEvents()
        older.database.appendPendingBatch(events.map { older.olderRecord(it) })
        current.database.appendPendingBatch(events.map { current.currentRecord(it) })

        assertEquals(1, older.service.archiveReady(older.database, AuthoritativeStateSnapshot(), scanAllPending = true))
        assertEquals(1, current.service.archiveReady(current.database, AuthoritativeStateSnapshot(), scanAllPending = true))

        val matchId = older.matchId.toString()
        assertEquals(setOf(matchId), older.database.readReplayIds())
        assertEquals(emptyList(), older.database.readPending(matchId))
        assertEquals(readStoredReplay(current.path, matchId), readStoredReplay(older.path, matchId))
    }

    /** 有待寫事件的版本比這個版本新時，該場保留原始事件不封存，其他場次照常封存。 */
    @Test
    fun `a pending event newer than this build keeps only its match`() = runTest {
        val fixture = openArchive("mahjongcraft-history-newer-pending-")
        val newer = fixture.matchEvents()
        val other = Uuid.random()
        val readable = newer.map { it.copy(matchId = other) }
        fixture.database.appendPendingBatch(
            records = newer.map(fixture::record).mapIndexed { index, record -> if (index == 1) record.copy(payloadVersion = NEWER_VERSION) else record } +
                readable.map(fixture::record),
        )

        val archived = fixture.service.archiveReady(fixture.database, AuthoritativeStateSnapshot(), scanAllPending = true)

        assertEquals(1, archived)
        assertEquals(newer.size, fixture.database.readPending(fixture.matchId.toString()).size)
        assertTrue(fixture.database.readPending(other.toString()).isEmpty())
        assertTrue(fixture.service.lastArchiveError.orEmpty().contains("newer"), fixture.service.lastArchiveError)
    }

    /**
     * 只因版本讀不懂的待寫事件不記為缺口：
     *
     * - 版本比這個版本新，或升級鏈缺少其中一步時，該場停止寫入、不封存，原始資料列不變；
     * - 該場不記缺口，已完整結束的場次也不會被當成中斷的場次交給保留政策清理；
     * - 讀得懂這個版本的服務之後照常封存它。
     */
    @Test
    fun `a pending event this build cannot read by version is not recorded as a gap`() = runTest {
        val cases = listOf(
            "newer" to (PendingHistoryEvents() to NEWER_VERSION),
            "missing step" to (PendingHistoryEvents(ConsecutiveMigrations("history event", currentVersion = 3, steps = mapOf(2 to { it }))) to 1),
        )
        cases.forEach { (name, case) ->
            val (pendingEvents, storedVersion) = case
            val fixture = openArchive("mahjongcraft-history-version-unreadable-", pendingEvents = pendingEvents)
            val stored = fixture.matchEvents().map { fixture.record(it).copy(payloadVersion = storedVersion) }
            fixture.database.appendPendingBatch(stored)
            fixture.database.recordTerminals(listOf(HistoryTerminalRecord(fixture.matchId.toString(), fixture.tableId.toString(), 400L, true)))

            val gaps = fixture.service.reconcile(fixture.database, HistoryRecordingState())
            assertEquals("History event uses a version this MahjongCraft cannot read", fixture.service.lastArchiveError, name)
            val archived = fixture.service.archiveReady(fixture.database, AuthoritativeStateSnapshot(), scanAllPending = true)

            assertEquals(setOf(fixture.matchId.toString()), fixture.service.blockedMatchIds, name)
            assertEquals(emptyMap(), gaps, name)
            assertEquals(emptyMap(), fixture.database.readGaps(), name)
            assertEquals(0, archived, name)
            assertEquals(stored, fixture.database.readPending(fixture.matchId.toString()), name)
            assertTrue(fixture.database.leasedTransaction { retentionCandidatesInTransaction() }.isEmpty(), name)
        }

        val fixture = openArchive("mahjongcraft-history-version-readable-later-")
        fixture.database.appendPendingBatch(fixture.matchEvents().map { fixture.record(it).copy(payloadVersion = NEWER_VERSION) })
        fixture.service.reconcile(fixture.database, HistoryRecordingState())
        val later = fixture.newService(PendingHistoryEvents(ConsecutiveMigrations("history event", currentVersion = NEWER_VERSION, steps = emptyMap())))

        later.reconcile(fixture.database, HistoryRecordingState())
        assertTrue(later.blockedMatchIds.isEmpty(), later.lastArchiveError)
        assertEquals(1, later.archiveReady(fixture.database, AuthoritativeStateSnapshot(), scanAllPending = true))
        assertTrue(fixture.database.readPending(fixture.matchId.toString()).isEmpty())
    }

    /** 內容損壞，或升級步驟本身失敗（包括步驟內拋出版本例外）的待寫事件仍記為缺口，資料列不變。 */
    @Test
    fun `a damaged pending event is still recorded as a gap`() = runTest {
        val damaged = openArchive("mahjongcraft-history-damaged-gap-")
        damaged.database.appendPendingBatch(damaged.matchEvents().map(damaged::record))
        damaged.corruptPayload(sequence = 2)
        val failingStep = openArchive(
            prefix = "mahjongcraft-history-failing-step-gap-",
            pendingEvents = PendingHistoryEvents(
                migrations = ConsecutiveMigrations(
                    formatName = "history event",
                    currentVersion = 2,
                    steps = mapOf(1 to { ConsecutiveMigrations<JsonObject>("inner", currentVersion = 1, steps = emptyMap()).migrate(2, it) }),
                ),
            ),
        )
        val older = failingStep.matchEvents().map { failingStep.record(it).copy(payloadVersion = 1) }
        failingStep.database.appendPendingBatch(older)

        val damagedGaps = damaged.service.reconcile(damaged.database, HistoryRecordingState(nextSequenceByMatchId = mapOf(damaged.matchId to 5L)))
        val failingGaps = failingStep.service.reconcile(
            database = failingStep.database,
            recording = HistoryRecordingState(nextSequenceByMatchId = mapOf(failingStep.matchId to 5L)),
        )

        assertEquals(mapOf(damaged.matchId.toString() to 2L), damagedGaps)
        assertEquals("History event payload validation failed", damaged.service.lastArchiveError)
        assertEquals(mapOf(failingStep.matchId.toString() to 1L), failingGaps)
        assertEquals(older, failingStep.database.readPending(failingStep.matchId.toString()))
    }

    /** 內容可以解碼、但與資料列的對局、序號、局或時間欄位不一致時拒絕讀取；一次只改一個欄位。 */
    @Test
    fun `a pending event whose payload does not match its row is refused`() = runTest {
        val fixture = openArchive("mahjongcraft-history-envelope-")
        val record = fixture.currentRecord(fixture.matchEvents().first())
        val mismatches = mapOf(
            "match" to record.copy(matchId = Uuid.random().toString()),
            "sequence" to record.copy(sequence = record.sequence + 1),
            "round" to record.copy(roundNumber = record.roundNumber + 1),
            "time" to record.copy(occurredAtEpochMillis = record.occurredAtEpochMillis + 1),
        )

        mismatches.forEach { (field, mismatch) ->
            val failure = assertFailsWith<IllegalArgumentException>(field) { fixture.service.pendingEvents.normalize(mismatch) }
            assertEquals("History event payload does not match its SQLite envelope", failure.message, field)
        }
        val stored = fixture.matchEvents().map(fixture::currentRecord).mapIndexed { index, it ->
            if (index == 2) it.copy(occurredAtEpochMillis = it.occurredAtEpochMillis + 1) else it
        }
        fixture.database.appendPendingBatch(stored)
        assertEquals(0, fixture.service.archiveReady(fixture.database, AuthoritativeStateSnapshot(), scanAllPending = true))
        assertEquals(stored, fixture.database.readPending(fixture.matchId.toString()))
        assertNull(fixture.database.readReplayIds().firstOrNull { it == fixture.matchId.toString() })
    }

    /** 重送的事件與資料庫中舊版本寫出的同一事件視為相同，不覆寫原列；內容不同時拒絕。 */
    @Test
    fun `a resent event matches its older stored row`() = runTest {
        val fixture = openArchive("mahjongcraft-history-resent-older-", pendingEvents = PendingHistoryEvents(renamingChain()))
        val event = fixture.matchEvents().first()
        val older = fixture.olderRecord(event)
        fixture.database.appendPendingBatch(listOf(older))

        fixture.database.appendPendingBatch(listOf(fixture.currentRecord(event)), fixture.service.pendingEvents::sameEvent)
        val changed = fixture.currentRecord(event.copy(actorPlayerId = Uuid.random()))
        val conflict = assertFailsWith<IllegalStateException> {
            fixture.database.appendPendingBatch(listOf(changed), fixture.service.pendingEvents::sameEvent)
        }

        assertEquals(listOf(older), fixture.database.readPending(fixture.matchId.toString()))
        assertEquals("History event identity conflicts with existing content", conflict.message)
    }

    /** 0.4.x 以舊識別碼寫入的花牌與牌河，和以目前識別碼重送的是同一筆事件：對帳不算衝突、不記缺口，也能照常封存。 */
    @Test
    fun `events stored with the old tile and discard pile ids are resent and archived`() = runTest {
        val fixture = openArchive("mahjongcraft-history-renamed-ids-")
        val table = FakeRiichiTableStateFactory.create(
            id = fixture.tableId,
            players = Wind.entries.map { FakeMahjongPlayerFactory.create(it, discardPile = PlainDiscardPile()) },
            config = RiichiRuleConfig(),
            roundNumber = 1,
            tileWall = TileWall(FlowerTiles.ALL.map { FakeIdentifiedTileFactory.create(Tile.Extension(it)) }),
        )
        val events = fixture.matchEvents().map { event ->
            when (event.fact) {
                is HistoryFact.MatchStarted -> event.copy(fact = HistoryFact.MatchStarted(table, GameFlowConfig(), emptyMap()))
                is HistoryFact.RoundStarted -> event.copy(fact = HistoryFact.RoundStarted(table))
                else -> event
            }
        }
        val stored = events.map { event ->
            val current = fixture.currentRecord(event)
            val payload = current.payload.replace("mahjongcraft:flower/", "mahjongcraft:taiwan/").replace("mahjongcraft:discard_pile", "mahjongcraft:taiwan/discard_pile")
            current.copy(payloadVersion = 1, payload = payload)
        }
        assertTrue("mahjongcraft:taiwan/plum" in stored.first().payload && "mahjongcraft:taiwan/discard_pile" in stored.first().payload)
        fixture.database.appendPendingBatch(stored)

        fixture.database.appendPendingBatch(events.map(fixture::currentRecord), fixture.service.pendingEvents::sameEvent)
        val gaps = fixture.service.reconcile(
            database = fixture.database,
            recording = HistoryRecordingState(pendingEvents = events, nextSequenceByMatchId = mapOf(fixture.matchId to events.size + 1L)),
        )

        assertEquals(stored, fixture.database.readPending(fixture.matchId.toString()))
        assertEquals(emptyMap(), gaps)
        assertTrue(fixture.service.blockedMatchIds.isEmpty(), fixture.service.lastArchiveError)
        assertEquals(1, fixture.service.archiveReady(fixture.database, AuthoritativeStateSnapshot(), scanAllPending = true), fixture.service.lastArchiveError)
    }

    /** 對帳時，待寫佇列的事件與資料庫中舊版本寫出的同一事件一致；資料庫內容版本較新時，該場停止寫入並回報讀取失敗。 */
    @Test
    fun `reconciliation compares upgraded stored events`() = runTest {
        val older = openArchive("mahjongcraft-history-reconcile-older-", pendingEvents = PendingHistoryEvents(renamingChain()))
        val olderEvents = older.matchEvents()
        older.database.appendPendingBatch(olderEvents.take(2).map { older.olderRecord(it) })
        val newer = openArchive("mahjongcraft-history-reconcile-newer-")
        val newerEvents = newer.matchEvents()
        newer.database.appendPendingBatch(newerEvents.take(2).map { newer.record(it).copy(payloadVersion = NEWER_VERSION) })

        older.service.reconcile(
            database = older.database,
            recording = HistoryRecordingState(pendingEvents = listOf(olderEvents[1]), nextSequenceByMatchId = mapOf(older.matchId to 3L)),
        )
        val newerGaps = newer.service.reconcile(
            database = newer.database,
            recording = HistoryRecordingState(pendingEvents = listOf(newerEvents[1]), nextSequenceByMatchId = mapOf(newer.matchId to 3L)),
        )
        assertEquals(emptyMap(), newerGaps, "A version this build cannot read is not a gap")
        assertEquals(emptyMap(), newer.database.readGaps())

        assertTrue(older.service.blockedMatchIds.isEmpty(), older.service.lastArchiveError)
        assertEquals(setOf(newer.matchId.toString()), newer.service.blockedMatchIds)
        assertEquals("History event in SQLite could not be read for comparison", newer.service.lastArchiveError)
    }

    /** 彙總值相同的兩種序號，推出不同的最早缺口。彙總證明連續時只檢查尾端。 */
    @Test
    fun `earliest gap follows the actual sequences`() {
        val summary = PendingSequenceSummary(count = 4, first = 1, last = 7)

        assertEquals(3L, firstMissingSequence(summary, listOf(1L, 2L, 4L, 7L), emptyList(), nextSequence = 8))
        assertEquals(2L, firstMissingSequence(summary, listOf(1L, 3L, 4L, 7L), emptyList(), nextSequence = 8))
        val contiguous = PendingSequenceSummary(count = 3, first = 1, last = 3)
        assertEquals(null, firstMissingSequence(contiguous, null, listOf(4L, 5L), nextSequence = 6))
        assertEquals(4L, firstMissingSequence(contiguous, null, listOf(5L), nextSequence = 6))
        assertEquals(4L, firstMissingSequence(contiguous, null, emptyList(), nextSequence = 5), "The authoritative save already assigned sequence 4.")
    }

    /** 待寫事件剛好補足資料庫的缺口時不算缺口。 */
    @Test
    fun `staged events can fill a database gap`() {
        val summary = PendingSequenceSummary(count = 3, first = 1, last = 4)

        assertEquals(null, firstMissingSequence(summary, listOf(1L, 2L, 4L), listOf(3L), nextSequence = 5))
    }

    /** 同一次連線中已驗證的事件不再解碼。重新開啟資料庫後完整解碼，因此之後才損壞的內容在下一次連線被發現。 */
    @Test
    fun `validated events are decoded again only on a new connection`() = runTest {
        val fixture = openArchive("mahjongcraft-history-incremental-")
        val events = fixture.matchEvents()
        fixture.database.appendPendingBatch(events.map(fixture::record))
        val recording = HistoryRecordingState(nextSequenceByMatchId = mapOf(fixture.matchId to events.size + 1L))

        fixture.service.reconcile(fixture.database, recording)
        assertTrue(fixture.service.blockedMatchIds.isEmpty())
        fixture.corruptPayload(sequence = 2)

        fixture.service.reconcile(fixture.database, recording)
        assertTrue(fixture.service.blockedMatchIds.isEmpty(), "Already validated events are not decoded again in the same connection.")

        fixture.service.beginConnection()
        fixture.service.reconcile(fixture.database, recording)
        assertEquals(setOf(fixture.matchId.toString()), fixture.service.blockedMatchIds)
    }

    /** 待寫佇列與資料庫重疊的序號內容不同時，即使該場已驗證過仍判定衝突並禁止寫入。 */
    @Test
    fun `overlapping staged events are still compared`() = runTest {
        val fixture = openArchive("mahjongcraft-history-overlap-")
        val events = fixture.matchEvents()
        fixture.database.appendPendingBatch(events.map(fixture::record))
        val recorded = HistoryRecordingState(nextSequenceByMatchId = mapOf(fixture.matchId to events.size + 1L))
        fixture.service.reconcile(fixture.database, recorded)

        val conflicting = events.last().copy(occurredAtEpochMillis = 999)
        fixture.service.reconcile(fixture.database, recorded.copy(pendingEvents = listOf(conflicting)))

        assertEquals(setOf(fixture.matchId.toString()), fixture.service.blockedMatchIds)
    }

    /** 連線期間只封存已有終局紀錄的場次。開啟資料庫時的完整掃描則找出所有可封存的場次。 */
    @Test
    fun `incremental archiving reads only ended matches`() = runTest {
        val fixture = openArchive("mahjongcraft-history-ended-")
        val events = fixture.matchEvents()
        fixture.database.appendPendingBatch(events.map(fixture::record))

        assertEquals(0, fixture.service.archiveReady(fixture.database, AuthoritativeStateSnapshot(), scanAllPending = false))
        val ended = AuthoritativeStateSnapshot(
            historyRecordingState = HistoryRecordingState(
                terminalByMatchId = mapOf(fixture.matchId to HistoryRecordingTerminal(endedAtEpochMillis = 600, completed = true, venueId = fixture.tableId)),
            ),
        )
        assertEquals(1, fixture.service.archiveReady(fixture.database, ended, scanAllPending = false))
    }

    /** 開啟資料庫時的完整掃描不需要終局紀錄。 */
    @Test
    fun `a full scan archives without a terminal record`() = runTest {
        val fixture = openArchive("mahjongcraft-history-full-scan-")
        fixture.database.appendPendingBatch(fixture.matchEvents().map(fixture::record))

        assertEquals(1, fixture.service.archiveReady(fixture.database, AuthoritativeStateSnapshot(), scanAllPending = true))
    }

    /** 資料庫已有終局紀錄、權威狀態已不再記錄序號的場次是已結束的場次，保留的事件不判為超出權威存檔。 */
    @Test
    fun `ended matches forgotten by the authoritative state are not orphans`() = runTest {
        val fixture = openArchive("mahjongcraft-history-ended-orphan-")
        fixture.database.appendPendingBatch(fixture.matchEvents().take(2).map(fixture::record))
        fixture.database.recordTerminals(listOf(HistoryTerminalRecord(fixture.matchId.toString(), fixture.tableId.toString(), 300, completed = false)))

        fixture.service.reconcile(fixture.database, HistoryRecordingState())

        assertEquals(null, fixture.service.lastArchiveError)
    }

    /** 權威狀態沒有紀錄、資料庫也沒有終局紀錄時，資料庫的事件超出權威存檔。 */
    @Test
    fun `events of an unknown match without an ending are orphans`() = runTest {
        val fixture = openArchive("mahjongcraft-history-unknown-orphan-")
        fixture.database.appendPendingBatch(fixture.matchEvents().take(2).map(fixture::record))

        fixture.service.reconcile(fixture.database, HistoryRecordingState())

        assertEquals(ORPHAN_ERROR, fixture.service.lastArchiveError)
    }

    /** 權威狀態仍記錄序號且比資料庫小時（存檔回溯），即使資料庫有終局紀錄仍判為超出權威存檔。 */
    @Test
    fun `a rolled back save is an orphan even when the match ended later`() = runTest {
        val fixture = openArchive("mahjongcraft-history-rollback-orphan-")
        fixture.database.appendPendingBatch(fixture.matchEvents().map(fixture::record))
        fixture.database.recordTerminals(listOf(HistoryTerminalRecord(fixture.matchId.toString(), fixture.tableId.toString(), 600, completed = true)))

        fixture.service.reconcile(fixture.database, HistoryRecordingState(nextSequenceByMatchId = mapOf(fixture.matchId to 3L)))

        assertEquals(ORPHAN_ERROR, fixture.service.lastArchiveError)
    }

    /** 待寫佇列還有與資料庫相同的事件時，資料庫序號超過權威存檔仍判為存檔回溯。 */
    @Test
    fun `a rolled back save is an orphan while events are still pending`() = runTest {
        val fixture = openArchive("mahjongcraft-history-rollback-pending-")
        val events = fixture.matchEvents()
        fixture.database.appendPendingBatch(events.map(fixture::record))

        fixture.service.reconcile(
            database = fixture.database,
            recording = HistoryRecordingState(pendingEvents = listOf(events[1]), nextSequenceByMatchId = mapOf(fixture.matchId to 3L)),
        )

        assertEquals(ORPHAN_ERROR, fixture.service.lastArchiveError)
        assertTrue(fixture.service.blockedMatchIds.isEmpty(), "Identical pending content is not a conflict.")
    }

    /** 一次對帳找到多個問題時，只在結束時公布最後的錯誤摘要。對帳途中讀到的仍是前一次的結果，不是還沒判定完的問題。 */
    @Test
    fun `reconciliation publishes only its final error`() = runTest {
        val fixture = openArchive("mahjongcraft-history-final-error-")
        val event = fixture.matchEvents().first()
        fixture.database.appendPendingBatch(listOf(fixture.record(event)))
        val errorsWhileReconciling = mutableListOf<String?>()
        lateinit var service: HistoryArchiveService
        service = fixture.newService(
            pendingEvents = PendingHistoryEvents(),
            log = object : StorageLog {
                override fun isEnabled(source: String, level: StorageLogLevel): Boolean = true

                override fun log(source: String, level: StorageLogLevel, message: String, cause: Throwable?) {
                    errorsWhileReconciling += service.lastArchiveError
                }
            },
        )

        service.reconcile(
            database = fixture.database,
            recording = HistoryRecordingState(pendingEvents = listOf(event.copy(occurredAtEpochMillis = 999))),
        )

        assertEquals(listOf<String?>(null, null), errorsWhileReconciling, "The orphan and the conflict are logged before the result is published.")
        assertEquals("History event identity conflicts with SQLite content", service.lastArchiveError)
    }

    /** 當掉前已寫進資料庫、尚未確認的事件留在待寫佇列時，序號都小於權威存檔的下一個序號，不是孤兒。 */
    @Test
    fun `written but unacknowledged events are not orphans`() = runTest {
        val fixture = openArchive("mahjongcraft-history-unacknowledged-")
        val events = fixture.matchEvents()
        fixture.database.appendPendingBatch(events.take(3).map(fixture::record))

        fixture.service.reconcile(
            database = fixture.database,
            recording = HistoryRecordingState(pendingEvents = events.drop(1), nextSequenceByMatchId = mapOf(fixture.matchId to events.size + 1L)),
        )

        assertEquals(null, fixture.service.lastArchiveError)
    }

    /**
     * 開啟一個新的資料庫，並建立一場可封存的對局與對帳服務。
     *
     * @param prefix 暫存資料夾名稱前綴。
     * @param appearanceFor 已保存場次的角色來源，不讀取現場實體。
     * @param pendingEvents 對帳服務讀取待寫事件的方式。
     * @return 資料庫、對局與對帳服務。
     */
    private suspend fun openArchive(
        prefix: String,
        appearanceFor: (Uuid, Uuid) -> String? = { _, _ -> null },
        pendingEvents: PendingHistoryEvents = PendingHistoryEvents(),
    ): ArchiveFixture {
        val path = createTestDirectory(prefix).resolve("history.sqlite")
        return ArchiveFixture(path = path, database = openHistory(path), appearanceFor = appearanceFor, pendingEvents = pendingEvents)
    }

    /**
     * 一場可封存對局的資料庫與對帳服務。
     *
     * @property path 資料庫檔案位置。
     * @property database 已開啟的資料庫。
     * @param appearanceFor 已保存場次的角色來源，不讀取現場實體。
     * @param pendingEvents 對帳服務讀取待寫事件的方式。
     */
    private class ArchiveFixture(
        val path: Path,
        val database: SqliteHistoryStore,
        appearanceFor: (Uuid, Uuid) -> String?,
        pendingEvents: PendingHistoryEvents,
    ) {
        val tableId: Uuid = Uuid.random()
        val matchId: Uuid = Uuid.random()
        private val registries = bundledPersistenceRegistries()
        private val mapper = HistoryRecordingPersistenceMapper(registries)
        private val appearance = appearanceFor
        val service = newService(pendingEvents)

        /**
         * 以同一組轉換器與登記表建立另一個對帳服務，例如模擬讀得懂較新版本的 MahjongCraft。
         *
         * @param pendingEvents 新服務讀取待寫事件的方式。
         * @param replayQueryBytes 查詢時讀取牌譜的位元組上限。
         * @param replayReadLimits 查詢時讀取牌譜的資源上限。
         * @param log 接收新服務的記錄。
         * @return 新的對帳服務。
         */
        fun newService(
            pendingEvents: PendingHistoryEvents,
            replayQueryBytes: Int = HISTORY_REPLAY_QUERY_BYTES,
            replayReadLimits: ReplayReadLimits = ReplayReadLimits(),
            log: StorageLog = SilentStorageLog,
        ): HistoryArchiveService = HistoryArchiveService(
            mapper = mapper,
            registries = registries,
            moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules),
            venueDimension = { null },
            presentationNotes = ReplayPresentationNotes.NONE,
            log = log,
            appearanceFor = appearance,
            replayReadLimits = replayReadLimits,
            replayQueryBytes = replayQueryBytes,
            pendingEvents = pendingEvents,
        )

        /**
         * 以對帳服務目前的版本編碼一筆事件。
         *
         * @param event 要轉換的歷史事件。
         * @return 目前版本的待寫資料庫紀錄。
         */
        fun currentRecord(event: HistoryOutboxEvent): PendingHistoryRecord = service.pendingEvents.encode(event, mapper)

        /**
         * 以 [renamingChain] 的第 1 版編碼一筆事件：對局 ID 欄位用舊名稱。
         *
         * @param event 要轉換的歷史事件。
         * @return 第 1 版的待寫資料庫紀錄。
         */
        fun olderRecord(event: HistoryOutboxEvent): PendingHistoryRecord {
            val current = currentRecord(event)
            val document = Json.parseToJsonElement(current.payload).jsonObject
            val renamed = JsonObject(document.mapKeys { (key, _) -> if (key == "matchId") LEGACY_MATCH_ID_KEY else key })
            return current.copy(payloadVersion = 1, payload = Json.encodeToString(JsonObject.serializer(), renamed))
        }

        /**
         * 建立這場對局的完整事件序列。
         *
         * @return 依序排列的場次與牌局事件。
         */
        fun matchEvents(): List<HistoryOutboxEvent> = completeMatchEvents(matchId, tableId)

        /**
         * 建立一場每筆交易都帶中間段落的對局。
         *
         * @param roundCount 局數。
         * @param presentationsPerFrame 每個中間段落改變呈現的牌數，每一張的呈現都不同。
         * @return 依序排列的完整事件。
         */
        fun framedMatchEvents(roundCount: Int, presentationsPerFrame: Int = 0): List<HistoryOutboxEvent> {
            val wall = List(maxOf(presentationsPerFrame, 1)) { FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 5)) }
            val opening = FakeRiichiTableStateFactory.create(
                id = tableId,
                players = Wind.entries.map { FakeMahjongPlayerFactory.create(it, discardPile = RiichiDiscardPile()) },
                config = RiichiRuleConfig(),
                roundNumber = 1,
                tileWall = TileWall(wall),
            )
            var appearances = 0
            fun presentations() = wall.take(presentationsPerFrame).associate { tile ->
                tile.id to HistoryTilePresentation("test:appearance_${appearances++}", ComponentViewSet.EMPTY, TilePose.UPRIGHT, HistoryTileAudience.Public)
            }
            fun scored(points: Int) = opening.copy(players = opening.players.map { it.copy(score = it.score + points) })
            val scoreChange = { points: Int -> HistoryTableResult.Change(assertNotNull(HistoryTableChange.between(scored(points - 1), scored(points)))) }
            val transactions = (1..roundCount).flatMap { round ->
                val start = if (round == 1) HistoryFact.MatchStarted(opening, GameFlowConfig(), emptyMap()) else HistoryFact.RoundStarted(opening)
                listOf(round to listOf(start)) + (1..FRAMED_TRANSACTIONS_PER_ROUND).map { points ->
                    round to listOf(HistoryFact.TableStepsPresented(listOf(HistoryStepFrame(scoreChange(points), presentations()))), HistoryFact.TableChanged(scoreChange(points)))
                }
            } + listOf(
                roundCount to listOf(HistoryFact.MatchCompleted("test:complete", opening.players.associate { it.id to it.score }, emptyMap())),
                roundCount to listOf(HistoryFact.ReturnedToRoom),
            )
            var sequence = 0L
            return transactions.flatMap { (round, facts) ->
                val transaction = sequence + 1
                facts.map { fact -> HistoryOutboxEvent(matchId, tableId, round, ++sequence, transaction, transaction * 100L, null, fact) }
            }
        }

        /**
         * 將事件編碼成可寫入資料庫的待寫紀錄。
         *
         * @param event 要轉換的歷史事件。
         * @return 對應的待寫資料庫紀錄。
         */
        fun record(event: HistoryOutboxEvent): PendingHistoryRecord = PendingHistoryRecord(
            matchId = event.matchId.toString(),
            sequence = event.sequence,
            roundNumber = event.roundNumber,
            occurredAtEpochMillis = event.occurredAtEpochMillis,
            payloadVersion = HistoryOutboxEventPersistenceDto.FORMAT_VERSION,
            payload = Json.encodeToString(HistoryOutboxEventPersistenceDto.serializer(), mapper.encodePendingEvent(event)),
        )

        /**
         * 直接在資料庫中把指定序號的事件內容改成無法解碼的值。
         *
         * @param sequence 要損壞的事件序號。
         */
        suspend fun corruptPayload(sequence: Long) {
            val changed = executeSql(path, "UPDATE history_pending_event SET payload = '{}' WHERE match_id = ? AND sequence = ?", matchId.toString(), sequence)
            check(changed == 1L) { "The event to corrupt does not exist" }
        }
    }

    private companion object {
        /** [ArchiveFixture.framedMatchEvents] 每一局開局後的交易數。 */
        const val FRAMED_TRANSACTIONS_PER_ROUND = 8

        /** 比目前程式能讀的還新一版的待寫事件版本。 */
        const val NEWER_VERSION = HistoryOutboxEventPersistenceDto.FORMAT_VERSION + 1

        /** 測試升級鏈第 1 版中對局 ID 欄位的名稱。 */
        const val LEGACY_MATCH_ID_KEY = "legacyMatchId"

        /** 只比較用的待寫紀錄。 */
        val SAMPLE_RECORD = PendingHistoryRecord(
            matchId = "00000000-0000-4000-8000-000000000001",
            sequence = 1,
            roundNumber = 1,
            occurredAtEpochMillis = 100L,
            payloadVersion = 1,
            payload = "payload",
        )

        /**
         * 目前版本為 2 的測試升級鏈：第 1 版的對局 ID 欄位叫 [LEGACY_MATCH_ID_KEY]。
         *
         * @return 升級鏈。
         */
        fun renamingChain(): ConsecutiveMigrations<JsonObject> = ConsecutiveMigrations(
            formatName = "history event",
            currentVersion = 2,
            steps = mapOf(
                pair = 1 to { document: JsonObject ->
                    JsonObject(document.mapKeys { (key, _) -> if (key == LEGACY_MATCH_ID_KEY) "matchId" else key })
                },
            ),
        )

        /** 資料庫事件超出權威存檔時的對帳錯誤摘要。 */
        const val ORPHAN_ERROR = "History database contains events beyond the authoritative save"
    }
}
