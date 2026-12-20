package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryStepFrame
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryTableChange
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryTableResult
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryOutboxEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingState
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingTerminal
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryStoredMatchState
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.format.persistence.history.HistoryOutboxEventPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.history.HistoryRecordingPersistenceMapper
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.CompactReplayCodec
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayPresentationNotes
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayReadLimits
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDiscardPile
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.riichiTableComponents
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.bundledPersistenceRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.nio.file.Path
import java.sql.DriverManager
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證完整返回房間後才刪除原始事件並保存可重啟的 Replay。 */
class HistoryArchiveServiceTest {
    /** 封存擷取指定場次的資料，即使外部描述來源之後消失仍可讀取。 */
    @Test
    fun `archive stores the exact match appearance before its source is released`() = runTest {
        val captured = mutableMapOf<Pair<Uuid, Uuid>, String>()
        val fixture = ArchiveFixture("mahjongcraft-history-role-", appearanceFor = { match, player -> captured[match to player] })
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
        val fixture = ArchiveFixture("mahjongcraft-history-aborted-")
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
        val service = HistoryArchiveService(mapper, registries, modules, { null }, ReplayPresentationNotes.NONE)
        val path = createTempDirectory("mahjongcraft-history-repeated-round-").resolve("history.sqlite")
        val database = SqliteHistoryStore.open(path)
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
        DriverManager.getConnection("jdbc:sqlite:${path.toAbsolutePath()}").use { connection ->
            connection.prepareStatement("SELECT round_number FROM history_round WHERE match_id = ? ORDER BY round_number").use { statement ->
                statement.setString(1, matchId.toString())
                statement.executeQuery().use { rows ->
                    val roundNumbers = buildList { while (rows.next()) add(rows.getInt(1)) }
                    assertEquals(listOf(1, 2, 3), roundNumbers)
                }
            }
        }
        val decoded = CompactReplayCodec.decodeCompact(Json.parseToJsonElement(readStoredReplay(path, matchId.toString())).jsonObject)
        assertEquals(3, decoded.size)
        assertTrue(decoded.all { it.isNotEmpty() })
    }

    /** 含中間段落的牌譜超過查詢時的讀取上限或位元組上限時，改存不含中間段落的牌譜；都在上限內時保留。 */
    @Test
    fun `archive drops step frames only when they exceed the query limits`() {
        val tableId = Uuid.random()
        val matchId = Uuid.random()
        val table = FakeRiichiTableStateFactory.create(
            id = tableId,
            players = Wind.entries.map { FakeMahjongPlayerFactory.create(it, discardPile = RiichiDiscardPile()) },
            config = RiichiRuleConfig(),
            roundNumber = 1,
        )
        val scored = table.copy(players = table.players.mapIndexed { index, player -> if (index == 0) player.copy(score = player.score + 1000) else player })
        val change = HistoryTableResult.Change(assertNotNull(HistoryTableChange.between(table, scored)))
        val facts = listOf(
            1L to HistoryFact.MatchStarted(table, GameFlowConfig(), emptyMap()),
            2L to HistoryFact.TableStepsPresented(listOf(HistoryStepFrame(change))),
            2L to HistoryFact.TableChanged(change),
            4L to HistoryFact.MatchCompleted("test:complete", scored.players.associate { it.id to it.score }, emptyMap()),
            5L to HistoryFact.ReturnedToRoom,
        )
        val events = facts.mapIndexed { index, (transaction, fact) ->
            HistoryOutboxEvent(matchId, tableId, 1, index + 1L, transaction, 100L * transaction, null, fact)
        }
        val registries = bundledPersistenceRegistries()
        val mapper = HistoryRecordingPersistenceMapper(registries)
        val modules = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)
        fun framesKept(service: HistoryArchiveService) = CompactReplayCodec.decodeCompact(service.encodeReplay(events)).flatten().any { it.frames.isNotEmpty() }

        fun service(limits: ReplayReadLimits = ReplayReadLimits(), bytes: Int = HISTORY_REPLAY_QUERY_BYTES) = HistoryArchiveService(mapper, registries, modules, { null }, ReplayPresentationNotes.NONE, replayReadLimits = limits, replayQueryBytes = bytes)

        assertTrue(framesKept(service()))
        assertFalse(framesKept(service(bytes = 1)))
        assertFalse(framesKept(service(limits = ReplayReadLimits(maxWorkUnits = 1L))))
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
        val service = HistoryArchiveService(mapper, registries, modules, { null }, ReplayPresentationNotes.NONE)
        val path = createTempDirectory("mahjongcraft-history-archive-").resolve("history.sqlite")
        val database = SqliteHistoryStore.open(path)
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
        val reopened = SqliteHistoryStore.open(path)
        assertEquals(emptyList(), reopened.readPending(matchId.toString()))
        assertTrue(matchId.toString() in reopened.readReplayIds())
    }

    /** 權威終局交易自動附加桌況變更時，封存仍須保留終局分數並移除原始事件。 */
    @Test
    fun `archive accepts store generated table change after match completion`() = runBlocking {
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
        val service = HistoryArchiveService(mapper, registries, modules, { null }, ReplayPresentationNotes.NONE)
        val path = createTempDirectory("mahjongcraft-history-generated-table-change-").resolve("history.sqlite")
        val database = SqliteHistoryStore.open(path)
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
        DriverManager.getConnection("jdbc:sqlite:${path.toAbsolutePath()}").use { connection ->
            val replay = CompactReplayCodec.decodeCompact(Json.parseToJsonElement(readStoredReplay(path, matchId.toString())).jsonObject)
            val players = replay.last().last().projection.jsonObject.getValue("players").jsonArray
            assertEquals(finalTable.players.first().score, players.first().jsonObject.getValue("score").jsonPrimitive.int)
            connection.prepareStatement("SELECT final_score FROM history_participant_result WHERE match_id = ? AND seat_index = 0").use { statement ->
                statement.setString(1, matchId.toString())
                statement.executeQuery().use { rows ->
                    assertTrue(rows.next())
                    assertEquals(finalTable.players.first().score, rows.getInt(1))
                }
            }
        }
    }

    /** 編碼與資料庫內容相同時視為一致，不同時視為衝突。 */
    @Test
    fun `staged event comparison separates matches from conflicts`() {
        assertEquals(StagedHistoryEventComparison.Matches, compareStagedHistoryEvent("payload") { "payload" })
        assertEquals(StagedHistoryEventComparison.Conflicts, compareStagedHistoryEvent("payload") { "other" })
    }

    /** 編碼拋出例外時回報編碼失敗並保留原始例外，不當成內容衝突。 */
    @Test
    fun `staged event comparison keeps the encoding failure`() {
        val failure = IllegalStateException("unregistered extension")

        val comparison = compareStagedHistoryEvent("payload") { throw failure }

        assertSame(failure, assertIs<StagedHistoryEventComparison.EncodingFailed>(comparison).error)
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
    fun `validated events are decoded again only on a new connection`() {
        val fixture = ArchiveFixture("mahjongcraft-history-incremental-")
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
    fun `overlapping staged events are still compared`() {
        val fixture = ArchiveFixture("mahjongcraft-history-overlap-")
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
        val fixture = ArchiveFixture("mahjongcraft-history-ended-")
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
        val fixture = ArchiveFixture("mahjongcraft-history-full-scan-")
        fixture.database.appendPendingBatch(fixture.matchEvents().map(fixture::record))

        assertEquals(1, fixture.service.archiveReady(fixture.database, AuthoritativeStateSnapshot(), scanAllPending = true))
    }

    /** 資料庫已有終局紀錄、權威狀態已不再記錄序號的場次是已結束的場次，保留的事件不判為超出權威存檔。 */
    @Test
    fun `ended matches forgotten by the authoritative state are not orphans`() {
        val fixture = ArchiveFixture("mahjongcraft-history-ended-orphan-")
        fixture.database.appendPendingBatch(fixture.matchEvents().take(2).map(fixture::record))
        fixture.database.recordTerminals(listOf(HistoryTerminalRecord(fixture.matchId.toString(), fixture.tableId.toString(), 300, completed = false)))

        fixture.service.reconcile(fixture.database, HistoryRecordingState())

        assertEquals(null, fixture.service.lastArchiveError)
    }

    /** 權威狀態沒有紀錄、資料庫也沒有終局紀錄時，資料庫的事件超出權威存檔。 */
    @Test
    fun `events of an unknown match without an ending are orphans`() {
        val fixture = ArchiveFixture("mahjongcraft-history-unknown-orphan-")
        fixture.database.appendPendingBatch(fixture.matchEvents().take(2).map(fixture::record))

        fixture.service.reconcile(fixture.database, HistoryRecordingState())

        assertEquals(ORPHAN_ERROR, fixture.service.lastArchiveError)
    }

    /** 權威狀態仍記錄序號且比資料庫小時（存檔回溯），即使資料庫有終局紀錄仍判為超出權威存檔。 */
    @Test
    fun `a rolled back save is an orphan even when the match ended later`() {
        val fixture = ArchiveFixture("mahjongcraft-history-rollback-orphan-")
        fixture.database.appendPendingBatch(fixture.matchEvents().map(fixture::record))
        fixture.database.recordTerminals(listOf(HistoryTerminalRecord(fixture.matchId.toString(), fixture.tableId.toString(), 600, completed = true)))

        fixture.service.reconcile(fixture.database, HistoryRecordingState(nextSequenceByMatchId = mapOf(fixture.matchId to 3L)))

        assertEquals(ORPHAN_ERROR, fixture.service.lastArchiveError)
    }

    /** 待寫佇列還有與資料庫相同的事件時，資料庫序號超過權威存檔仍判為存檔回溯。 */
    @Test
    fun `a rolled back save is an orphan while events are still pending`() {
        val fixture = ArchiveFixture("mahjongcraft-history-rollback-pending-")
        val events = fixture.matchEvents()
        fixture.database.appendPendingBatch(events.map(fixture::record))

        fixture.service.reconcile(
            database = fixture.database,
            recording = HistoryRecordingState(pendingEvents = listOf(events[1]), nextSequenceByMatchId = mapOf(fixture.matchId to 3L)),
        )

        assertEquals(ORPHAN_ERROR, fixture.service.lastArchiveError)
        assertTrue(fixture.service.blockedMatchIds.isEmpty(), "Identical pending content is not a conflict.")
    }

    /** 當掉前已寫進資料庫、尚未確認的事件留在待寫佇列時，序號都小於權威存檔的下一個序號，不是孤兒。 */
    @Test
    fun `written but unacknowledged events are not orphans`() {
        val fixture = ArchiveFixture("mahjongcraft-history-unacknowledged-")
        val events = fixture.matchEvents()
        fixture.database.appendPendingBatch(events.take(3).map(fixture::record))

        fixture.service.reconcile(
            database = fixture.database,
            recording = HistoryRecordingState(pendingEvents = events.drop(1), nextSequenceByMatchId = mapOf(fixture.matchId to events.size + 1L)),
        )

        assertEquals(null, fixture.service.lastArchiveError)
    }

    /**
     * 一場可封存對局的資料庫與對帳服務。
     *
     * @param prefix 暫存資料夾名稱前綴。
     * @param appearanceFor 已保存場次的角色來源，不讀取現場實體。
     */
    private class ArchiveFixture(prefix: String, appearanceFor: (Uuid, Uuid) -> String? = { _, _ -> null }) {
        val tableId: Uuid = Uuid.random()
        val matchId: Uuid = Uuid.random()
        val path: Path = createTempDirectory(prefix).resolve("history.sqlite")
        val database: SqliteHistoryStore = SqliteHistoryStore.open(path)
        private val registries = bundledPersistenceRegistries()
        private val mapper = HistoryRecordingPersistenceMapper(registries)
        val service = HistoryArchiveService(
            mapper = mapper,
            registries = registries,
            moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules),
            venueDimension = { null },
            presentationNotes = ReplayPresentationNotes.NONE,
            appearanceFor = appearanceFor,
        )

        /**
         * 建立開局、一局、終局與返回房間的完整事件序列。
         *
         * @return 依序排列的場次與牌局事件。
         */
        fun matchEvents(): List<HistoryOutboxEvent> {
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
            val facts = listOf(
                HistoryFact.MatchStarted(table, GameFlowConfig(), emptyMap()),
                HistoryFact.RoundStarted(table),
                HistoryFact.MatchCompleted("test:complete", emptyMap(), emptyMap()),
                HistoryFact.ReturnedToRoom,
            )
            return facts.mapIndexed { index, fact ->
                HistoryOutboxEvent(
                    matchId = matchId,
                    venueId = tableId,
                    roundNumber = 1,
                    sequence = index + 1L,
                    transactionFirstSequence = index + 1L,
                    occurredAtEpochMillis = (index + 1L) * 100,
                    actorPlayerId = null,
                    fact = fact,
                )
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
            payloadVersion = 1,
            payload = Json.encodeToString(HistoryOutboxEventPersistenceDto.serializer(), mapper.encodePendingEvent(event)),
        )

        /**
         * 直接在資料庫中把指定序號的事件內容改成無法解碼的值。
         *
         * @param sequence 要損壞的事件序號。
         */
        fun corruptPayload(sequence: Long) {
            DriverManager.getConnection("jdbc:sqlite:${path.toAbsolutePath()}").use { connection ->
                connection.prepareStatement("UPDATE history_pending_event SET payload = '{}' WHERE match_id = ? AND sequence = ?").use { statement ->
                    statement.setString(1, matchId.toString())
                    statement.setLong(2, sequence)
                    check(statement.executeUpdate() == 1) { "The event to corrupt does not exist" }
                }
            }
        }
    }

    private companion object {
        /** 資料庫事件超出權威存檔時的對帳錯誤摘要。 */
        const val ORPHAN_ERROR = "History database contains events beyond the authoritative save"
    }
}
