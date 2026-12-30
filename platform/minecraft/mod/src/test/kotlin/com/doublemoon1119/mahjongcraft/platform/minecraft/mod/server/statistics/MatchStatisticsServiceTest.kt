package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.statistics

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.CommittedGameFacts
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.CompletedMatchStatistics
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerMatchStatistics
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemEvaluator
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemRegistry
import com.doublemoon1119.mahjongcraft.flow.server.statistics.storage.MatchStatisticsStore
import com.doublemoon1119.mahjongcraft.format.persistence.registry.emptyPersistenceRegistries
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.DefaultNetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryQueryErrorCodeDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.PlayerStatisticsRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.PlayerStatisticsResponseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsConditionsDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsHumanFilterDto
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftStatisticsConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.JdbcSqliteConnections
import com.doublemoon1119.mahjongcraft.testing.flow.common.concurrency.TestCoroutineDispatchers
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.uuid.Uuid

/** 驗證存檔開啟期間記錄對局數據，並能在之後查詢。 */
class MatchStatisticsServiceTest {
    private val evaluator = PlayerStatisticsItemEvaluator(PlayerStatisticsItemRegistry())
    private val path: Path = createTempDirectory("mahjongcraft-statistics-service-").resolve("world").resolve("statistics.sqlite")
    private val excluded = mutableSetOf<Uuid>()

    /** 關閉前收下的對局全部寫入，重新開啟後仍可查詢；用過除錯工具的對局不列入。 */
    @Test
    fun `committed matches are written before closing`() = runBlocking<Unit> {
        val service = service()
        val counted = game()
        val debugged = game(players = counted.tableState.players.map { it.id })
        assertNull(service.attach(JdbcSqliteConnections(path), emptyMap()))
        play(service, counted)
        excluded += debugged.matchId
        play(service, debugged)

        service.detach()

        assertNull(service.store)
        service.onCommitted(started(game()))
        val playerId = counted.tableState.players.first().id
        withAttached { reopened ->
            val answer = answer(reopened.store, playerId, request(), importInProgress = true)
            assertNull(answer.errorCode)
            assertEquals(listOf(RIICHI), answer.playedRuleModuleIds)
            assertEquals(RIICHI, answer.ruleModuleId)
            assertEquals(mapOf(1 to 1), answer.statistics?.matchCountByRank)
            assertTrue(answer.importInProgress)

            val stranger = answer(reopened.store, Uuid.random(), request(), importInProgress = false)
            assertNull(stranger.errorCode)
            assertNull(stranger.ruleModuleId)
            assertNull(stranger.statistics)

            val otherRule = answer(reopened.store, playerId, request(ruleModuleId = "test:other"), importInProgress = false)
            assertEquals(emptyMap(), assertNotNull(otherRule.statistics).matchCountByRank)
        }
    }

    /** 無法開啟資料庫時回報原因，之後收下與查詢都安全。 */
    @Test
    fun `an unreadable database only disables statistics`() = runBlocking<Unit> {
        Files.createDirectories(path.parent)
        Files.writeString(path, "This is not a database, and it is long enough to be read as a broken header.".repeat(20))
        val service = service()

        assertNotNull(service.attach(JdbcSqliteConnections(path), emptyMap()))

        play(service, game())
        assertNull(service.startImport(this) { _, _, _ -> error("Nothing to import into") })
        assertEquals(HistoryQueryErrorCodeDto.NOT_AVAILABLE, answer(service.store, Uuid.random(), request(), importInProgress = false).errorCode)
        service.detach()
    }

    /** 不合理的條件不查詢。 */
    @Test
    fun `invalid conditions are rejected`() = runBlocking<Unit> {
        withAttached { service ->
            listOf(request(ruleModuleId = " "), request(ruleModuleId = "a".repeat(256)), request(recentMatchLimit = 0), request(recentMatchLimit = 1001)).forEach { request ->
                assertEquals(HistoryQueryErrorCodeDto.INVALID_REQUEST, answer(service.store, Uuid.random(), request, importInProgress = false).errorCode)
            }
        }
    }

    /** 補算期間標示進行中，失敗後可以再次補算。 */
    @Test
    fun `a running import is reported`() = runBlocking<Unit> {
        withAttached { service ->
            val running = CompletableDeferred<Unit>()
            val finish = CompletableDeferred<Unit>()
            val failing = assertNotNull(service.startImport(this) { _, _, _ -> error("The test import fails") })
            failing.join()
            assertFalse(service.isImporting)

            val import = service.startImport(this) { _, _, _ ->
                running.complete(Unit)
                finish.await()
                true
            }
            running.await()
            assertTrue(service.isImporting)
            finish.complete(Unit)
            assertNotNull(import).join()
            assertFalse(service.isImporting)
        }
    }

    /** 對局寫入後通知一次；補算結束、中斷或失敗時每個規則通知一次，沒有新對局時不通知。 */
    @Test
    fun `updates are announced after matches are written`() = runBlocking<Unit> {
        withAttached { service ->
            val updates = Channel<StatisticsUpdate>(Channel.UNLIMITED)
            service.setUpdateListener { updates.trySend(it) }
            val game = game()
            val playerIds = game.tableState.players.map { it.id }.toSet()
            play(service, game)

            val played = updates.receive()
            assertEquals(game.matchId, played.matchId)
            assertEquals(RIICHI, played.ruleModuleId)
            assertEquals(playerIds, played.playerIds)
            assertEquals(listOf(1), assertNotNull(service.readTotals(playerIds.first())).map { it.matchCount })

            val interrupted = CompletableDeferred<Unit>()
            val import = service.startImport(this) { store, _, _ ->
                store.importCompleted(listOf(pastMatch(playerIds.first())))
                interrupted.complete(Unit)
                awaitCancellation()
            }
            interrupted.await()
            assertNotNull(import).cancelAndJoin()
            assertEquals(setOf(playerIds.first()), updates.receive().playerIds)
            assertNotNull(
                actual = service.startImport(this) { store, _, _ ->
                    store.importCompleted(listOf(pastMatch(playerIds.last())))
                    error("The test import fails after adding a match")
                },
            ).join()
            assertNotNull(service.startImport(this) { _, _, _ -> true }).join()

            val imported = updates.receive()
            assertNull(imported.matchId)
            assertEquals(setOf(playerIds.last()), imported.playerIds)
            assertTrue(updates.tryReceive().isFailure)
        }
    }

    /** 停止記錄期間不補算，恢復記錄後補算一次。 */
    @Test
    fun `an import runs again when recording is enabled again`() = runBlocking<Unit> {
        withAttached { service ->
            val enabled = MutableStateFlow(false)
            val imports = Channel<Unit>(Channel.UNLIMITED)
            val started = service.startImport(scope = this, enabled = enabled) { _, _, _ ->
                imports.send(Unit)
                true
            }
            val import = assertNotNull(started)
            yield()
            assertTrue(imports.tryReceive().isFailure)

            repeat(2) {
                enabled.value = true
                imports.receive()
                enabled.value = false
                enabled.first { !it }
                yield()
            }
            import.cancelAndJoin()
            assertTrue(imports.tryReceive().isFailure)
        }
    }

    /** 對局中途排除後立即關閉，重新開啟後打完也不列入。 */
    @Test
    fun `an exclusion survives reopening the world`() = runBlocking<Unit> {
        val game = game()
        val first = service()
        assertNull(first.attach(JdbcSqliteConnections(path), emptyMap()))
        first.onCommitted(started(game))
        first.exclude(game)
        first.detach()

        val second = service()
        assertNull(second.attach(JdbcSqliteConnections(path), mapOf(game.matchId to game.decisionRevision)))
        complete(second, game)
        second.detach()

        withAttached { service ->
            assertNull(answer(service.store, game.tableState.players.first().id, request(), importInProgress = false).ruleModuleId)
        }
    }

    /** 存檔撤除後不再接上資料庫。 */
    @Test
    fun `a retired service never opens a session`() = runBlocking<Unit> {
        val service = service()
        service.retire()

        assertNull(service.attach(JdbcSqliteConnections(path), emptyMap()))

        assertNull(service.store)
    }

    /** @return 尚未接上資料庫的服務。 */
    private fun service() = MatchStatisticsService(
        moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules),
        componentRegistry = ComponentRegistryImpl(),
        componentViews = emptyPersistenceRegistries().componentViews,
        evaluator = evaluator,
        isExcluded = excluded::contains,
        dispatchers = TestCoroutineDispatchers(io = Dispatchers.IO),
    )

    /**
     * 接上 [path] 後執行 [block]，結束後關閉。
     *
     * @param block 使用服務的動作。
     */
    private suspend fun withAttached(block: suspend (MatchStatisticsService) -> Unit) {
        val service = service()
        assertNull(service.attach(JdbcSqliteConnections(path), emptyMap()))
        try {
            block(service)
        } finally {
            service.detach()
        }
    }

    /**
     * 建立一場過去打完的日麻對局。
     *
     * @param playerId 唯一的真人玩家。
     * @return 對局數據。
     */
    private fun pastMatch(playerId: Uuid) = CompletedMatchStatistics(
        matchId = Uuid.random(),
        ruleModuleId = RIICHI,
        endedAtEpochMillis = 1L,
        playerCount = 4,
        roundCount = 4,
        players = listOf(PlayerMatchStatistics(playerId = playerId, wonRoundCount = 0, selfDrawnRoundCount = 0, dealtInRoundCount = 0, finalRank = 1, finalScore = 0)),
    )

    /**
     * 收下一場從開局到打完的對局，第一位玩家第一名。
     *
     * @param service 對局數據服務。
     * @param game 對局。
     */
    private fun play(service: MatchStatisticsService, game: Game) {
        service.onCommitted(started(game))
        complete(service, game)
    }

    /**
     * 打完對局，第一位玩家第一名。
     *
     * @param service 對局數據服務。
     * @param game 對局。
     */
    private fun complete(service: MatchStatisticsService, game: Game) {
        val playerIds = game.tableState.players.map { it.id }
        val completed = HistoryFact.MatchCompleted(
            reasonId = "test:end",
            finalScoresByPlayerId = playerIds.associateWith { 25_000 },
            finalRanksByPlayerId = playerIds.withIndex().associate { (index, id) -> id to index + 1 },
        )
        service.onCommitted(facts(game, game.copy(isMatchOver = true, decisionRevision = 1L), completed))
    }

    /**
     * 建立開局的提交。
     *
     * @param game 對局。
     * @return 提交的事實。
     */
    private fun started(game: Game) = facts(null, game, HistoryFact.MatchStarted(game.tableState, game.flowConfig, game.aiPlayerStrategyKeys))

    /**
     * 建立一筆提交。
     *
     * @param previous 交易前的對局。
     * @param game 交易後的對局。
     * @param fact 事實。
     * @return 提交的事實。
     */
    private fun facts(previous: Game?, game: Game, fact: HistoryFact) = CommittedGameFacts(
        venueId = game.id,
        previousGame = previous,
        game = game,
        facts = listOf(HistoryEventDraft(null, fact)),
    )

    /**
     * 建立日麻對局。
     *
     * @param players 四位玩家。
     * @return 對局。
     */
    private fun game(players: List<Uuid> = List(4) { Uuid.random() }) = Game(
        tableState = FakeRiichiTableStateFactory.create(
            players = players.zip(Wind.entries).map { (id, wind) -> FakeMahjongPlayerFactory.create(id = id, initialSeat = wind) },
            config = RiichiRuleConfig(),
        ),
        flowConfig = GameFlowConfig(),
        matchId = Uuid.random(),
    )

    /**
     * 建立查詢要求。
     *
     * @param ruleModuleId 指定的規則。
     * @param recentMatchLimit 最近對局數。
     * @return 要求。
     */
    private fun request(ruleModuleId: String? = null, recentMatchLimit: Int? = null) = PlayerStatisticsRequestDto(
        requestId = "test",
        playerId = null,
        conditions = StatisticsConditionsDto(ruleModuleId = ruleModuleId, humans = StatisticsHumanFilterDto.ALL, recentMatchLimit = recentMatchLimit),
    )

    /**
     * 查詢自己的對局數據。
     *
     * @param store 對局數據的儲存。
     * @param playerId 查詢的玩家。
     * @param request 要求。
     * @param importInProgress 是否正在補算。
     * @return 回覆。
     */
    private suspend fun answer(store: MatchStatisticsStore?, playerId: Uuid, request: PlayerStatisticsRequestDto, importInProgress: Boolean): PlayerStatisticsResponseDto = PlayerStatisticsAnswers(
        store = { store },
        isImporting = { importInProgress },
        evaluator = evaluator,
        networkRegistries = DefaultNetworkDtoRegistries(),
        config = { MinecraftStatisticsConfig() },
        shares = PlayerStatisticsShares { Duration.ZERO },
        nameOf = { null },
        findPlayerIds = { emptySet() },
        badgesOf = { _, _ -> emptyList() },
    ).statistics(StatisticsViewer(playerId = playerId, name = "Steve", isAdmin = false, worldIsShared = false), request).response

    private companion object {
        /** 日麻規則模組 ID。 */
        const val RIICHI = "mahjongcraft:riichi"
    }
}
