package com.doublemoon1119.mahjongcraft.flow.server.statistics

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryWinDetails
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryWinningHand
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.CommittedGameFacts
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.BuiltInRoundOutcomeIds
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.CompletedMatchStatistics
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.MatchStatisticsEnding
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.MatchStatisticsProjector
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.MatchStatisticsUpdate
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatistics
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemEvaluator
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemRegistry
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsQuery
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsVisibility
import com.doublemoon1119.mahjongcraft.flow.server.statistics.storage.MatchStatisticsStore
import com.doublemoon1119.mahjongcraft.flow.server.statistics.storage.StatisticsPlayerRecord
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInComponentOwners
import com.doublemoon1119.mahjongcraft.logic.table.resolution.registerBuiltInPlayerComponents
import com.doublemoon1119.mahjongcraft.logic.tile.component.resolution.registerBuiltInTileComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** 驗證 [MatchStatisticsRecorder] 依序寫入、失敗重試與排除的場次。 */
class MatchStatisticsRecorderTest {
    private val store = RecordingStatisticsStore()
    private val failures = mutableListOf<Exception>()
    private val excluded = mutableSetOf<Uuid>()
    private var recording = true
    private val completions = mutableListOf<CompletedMatchStatistics>()

    /** 關閉前收下的更新全部依提交順序寫入，時間為收下的時間；關閉後與無關的事實略過。 */
    @Test
    fun `updates are written in order until the recorder is closed`() = runTest {
        val recorder = recorder()
        val game = game()
        recorder.onCommitted(facts(null, game, started(game)))
        recorder.onCommitted(facts(game, game, HistoryFact.RoundStarted(game.tableState)))
        recorder.onCommitted(facts(game, null, HistoryFact.MatchAborted("test:removed")))
        recorder.close()
        recorder.onCommitted(facts(null, game, started(game)))

        recorder.writeAll(store)

        assertEquals(listOf(null, MatchStatisticsEnding.Aborted), store.updates.map { it.first.ending })
        assertEquals(listOf(COMMITTED_AT, COMMITTED_AT), store.updates.map { it.second })
        assertEquals(emptyList(), failures)
    }

    /** 寫入失敗時只回報一次，重試成功後才寫下一筆。 */
    @Test
    fun `a failed write is retried before the next update`() = runTest {
        val recorder = recorder()
        val game = game()
        recorder.onCommitted(facts(null, game, started(game)))
        recorder.onCommitted(facts(game, null, HistoryFact.MatchAborted("test:removed")))
        recorder.close()
        store.failingWrites = 3

        recorder.writeAll(store)

        assertEquals(1, failures.size)
        assertEquals(listOf(null, MatchStatisticsEnding.Aborted), store.updates.map { it.first.ending })
    }

    /** 對局列入查詢後只通知一次，寫入重試不會重複通知，沒有列入的寫入不通知。 */
    @Test
    fun `a listed match is reported once after it is written`() = runTest {
        val recorder = recorder()
        val game = game()
        val listed = CompletedMatchStatistics(
            matchId = game.matchId,
            ruleModuleId = "test:rule",
            endedAtEpochMillis = COMMITTED_AT,
            playerCount = 4,
            roundCount = 1,
            players = emptyList(),
        )
        store.completed = listed
        store.failingWrites = 2
        recorder.onCommitted(facts(null, game, started(game)))
        recorder.onCommitted(facts(game, null, HistoryFact.MatchAborted("test:removed")))
        recorder.close()

        recorder.writeAll(store)

        assertEquals(listOf(listed), completions)
    }

    /** 排除進行中的對局時立即記下，不等下一次提交。 */
    @Test
    fun `excluding a running match is recorded at once`() = runTest {
        val recorder = recorder()
        val game = game().copy(decisionRevision = 7L)
        recorder.exclude(game)
        recorder.close()

        recorder.writeAll(store)

        val update = store.updates.single().first
        assertEquals(game.matchId, update.matchId)
        assertEquals(7L, update.revision)
        assertEquals(MatchStatisticsEnding.Aborted, update.ending)
    }

    /** 排除的場次即使重新開局也視為中途終止，並保留開局，之後的牌譜不會補算它。 */
    @Test
    fun `an excluded match is recorded as aborted`() = runTest {
        val recorder = recorder()
        val game = game()
        excluded += game.matchId
        recorder.onCommitted(facts(null, game, started(game)))
        recorder.close()

        recorder.writeAll(store)

        val update = store.updates.single().first
        assertNotNull(update.participants)
        assertEquals(MatchStatisticsEnding.Aborted, update.ending)
    }

    /** 排除的場次和牌時不留下和牌內容，仍視為中途終止。 */
    @Test
    fun `a win in an excluded match is not recorded`() = runTest {
        val recorder = recorder()
        val game = game()
        val winner = game.tableState.players.first()
        val tile = IdentifiedTile(Uuid.random(), Tile.Numeric(Tile.Suit.Dot, 1))
        val won = game.copy(
            tableState = game.tableState.copy(
                players = game.tableState.players.map { if (it.id == winner.id) it.copy(hand = it.hand.copy(tiles = listOf(tile))) else it },
            ),
        )
        val details = HistoryWinDetails(winner.id, emptyList(), HistoryWinningHand(standingTileIds = emptyList(), winningTileId = tile.id))
        val win = HistoryFact.WinSettled(BuiltInRoundOutcomeIds.TSUMO, winDetails = listOf(details))
        recorder.onCommitted(facts(game, won, win))
        excluded += game.matchId
        recorder.onCommitted(facts(game, won, win))
        recorder.close()

        recorder.writeAll(store)

        val (counted, aborted) = store.updates.map { it.first }
        assertEquals(listOf(winner.id), counted.winRecords.map { it.playerId })
        assertNull(aborted.win)
        assertEquals(emptyList(), aborted.winRecords)
        assertEquals(MatchStatisticsEnding.Aborted, aborted.ending)
    }

    /** 停止記錄時丟棄對局的內容；排除的場次仍然視為中途終止。恢復後繼續記錄。 */
    @Test
    fun `a match is discarded while recording is off`() = runTest {
        val recorder = recorder()
        val discarded = game()
        val debugged = game()
        excluded += debugged.matchId
        recording = false
        recorder.onCommitted(facts(null, discarded, started(discarded)))
        recorder.onCommitted(facts(null, debugged, started(debugged)))
        recording = true
        val recorded = game()
        recorder.onCommitted(facts(null, recorded, started(recorded)))
        recorder.close()

        recorder.writeAll(store)

        assertEquals(listOf(discarded.matchId), store.discarded)
        assertEquals(listOf(debugged.matchId, recorded.matchId), store.updates.map { it.first.matchId })
        assertEquals(listOf(MatchStatisticsEnding.Aborted, null), store.updates.map { it.first.ending })
    }

    /** @return 時間固定的記錄器。 */
    private fun recorder() = MatchStatisticsRecorder(
        projector = MatchStatisticsProjector(
            moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules),
            evaluator = PlayerStatisticsItemEvaluator(PlayerStatisticsItemRegistry()),
            componentRegistry = ComponentRegistryImpl().apply {
                BuiltInComponentOwners.ALL.forEach(::registerOwner)
                registerBuiltInTileComponents(this)
                registerBuiltInPlayerComponents(this)
            },
        ),
        isExcluded = excluded::contains,
        onFailure = failures::add,
        onCompleted = completions::add,
        isRecording = { recording },
        clock = object : Clock {
            override fun now(): Instant = Instant.fromEpochMilliseconds(COMMITTED_AT)
        },
        retryDelay = 5.seconds,
    )

    /** @return 日麻對局。 */
    private fun game() = Game(
        tableState = FakeRiichiTableStateFactory.create(
            players = Wind.entries.map { FakeMahjongPlayerFactory.create(id = Uuid.random(), initialSeat = it) },
            config = RiichiRuleConfig(),
        ),
        flowConfig = GameFlowConfig(),
        matchId = Uuid.random(),
    )

    /**
     * 建立開局事實。
     *
     * @param game 開局的對局。
     * @return 開局事實。
     */
    private fun started(game: Game) = HistoryFact.MatchStarted(game.tableState, game.flowConfig, game.aiPlayerStrategyKeys)

    /**
     * 建立一筆交易的事實。
     *
     * @param previous 交易前的對局。
     * @param game 交易後的對局。
     * @param fact 交易的事實。
     * @return 提交的事實。
     */
    private fun facts(previous: Game?, game: Game?, fact: HistoryFact) = CommittedGameFacts(
        venueId = checkNotNull(previous ?: game).id,
        previousGame = previous,
        game = game,
        facts = listOf(HistoryEventDraft(null, fact)),
    )

    /** 記下寫入內容，並可以先失敗幾次的對局數據儲存。 */
    private class RecordingStatisticsStore : MatchStatisticsStore {
        /** 成功寫入的更新與提交時間。 */
        val updates = mutableListOf<Pair<MatchStatisticsUpdate, Long>>()

        /** 結束的更新寫入時列入查詢的對局。null 時沒有列入。 */
        var completed: CompletedMatchStatistics? = null

        /** 丟棄的場次。 */
        val discarded = mutableListOf<Uuid>()

        /** 之後還要失敗的寫入次數。 */
        var failingWrites = 0

        override suspend fun record(update: MatchStatisticsUpdate, committedAtEpochMillis: Long): CompletedMatchStatistics? {
            if (failingWrites > 0) {
                failingWrites--
                error("The test write fails")
            }
            updates += update to committedAtEpochMillis
            return completed.takeIf { update.ending is MatchStatisticsEnding.Aborted }
        }

        override suspend fun reconcile(savedRevisions: Map<Uuid, Long>): Unit = error("The recorder does not reconcile")

        override suspend fun importCompleted(matches: List<CompletedMatchStatistics>): Int = error("The recorder does not import")

        override suspend fun isCounted(matchId: Uuid): Boolean = error("The recorder does not query matches")

        override suspend fun readStatistics(playerId: Uuid, query: PlayerStatisticsQuery): PlayerStatistics = error("The recorder does not query statistics")

        override suspend fun readPlayedRuleModuleIds(playerId: Uuid): List<String> = error("The recorder does not query rules")

        override suspend fun discard(matchId: Uuid) {
            discarded += matchId
        }

        override suspend fun readPlayers(playerIds: Set<Uuid>): Map<Uuid, StatisticsPlayerRecord> = error("Player records are not used here")

        override suspend fun readPlayersWithMatches(): Map<Uuid, PlayerStatisticsVisibility?> = error("Player records are not used here")

        override suspend fun writeVisibility(playerId: Uuid, visibility: PlayerStatisticsVisibility): Unit = error("Player records are not used here")

        override suspend fun readPinnedBadgeIds(playerId: Uuid): List<String> = error("Pinned badges are not used here")

        override suspend fun writePinnedBadgeIds(playerId: Uuid, badgeIds: List<String>): Unit = error("Pinned badges are not used here")
    }

    private companion object {
        /** 收下更新的時間。 */
        const val COMMITTED_AT = 1_700_000_000_000L
    }
}
