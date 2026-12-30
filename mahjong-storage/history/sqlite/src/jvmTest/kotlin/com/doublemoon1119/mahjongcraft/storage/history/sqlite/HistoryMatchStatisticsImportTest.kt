package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.CommonStatisticsItems
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.CompletedMatchStatistics
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.MatchStatisticsUpdate
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatistics
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemEvaluator
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemRegistry
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsQuery
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsVisibility
import com.doublemoon1119.mahjongcraft.flow.server.statistics.storage.MatchStatisticsStore
import com.doublemoon1119.mahjongcraft.flow.server.statistics.storage.StatisticsPlayerRecord
import com.doublemoon1119.mahjongcraft.format.persistence.registry.emptyPersistenceRegistries
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import kotlinx.coroutines.runBlocking
import java.nio.file.Path
import java.sql.DriverManager
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.uuid.Uuid

/** 驗證由保存的牌譜補算對局數據。 */
class HistoryMatchStatisticsImportTest {
    private val evaluator = PlayerStatisticsItemEvaluator(PlayerStatisticsItemRegistry())
    private val moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)

    /** 只補算有真人玩家的對局，內容與記錄時的和牌與最終結果相同；再次補算時不重複加入。 */
    @Test
    fun `earlier matches with human players are imported once`() = runBlocking<Unit> {
        val fixture = HistoryGenerationFixture()
        val liveStore = fixture.liveStore()
        val path = createTempDirectory("mahjongcraft-statistics-import-").resolve("history.sqlite")
        val writer = fixture.writer(liveStore)
        val statistics = RecordingStatisticsStore()
        try {
            writer.attach(path)
            val session = checkNotNull(writer.currentSessionId)
            val played = fixture.runtime(seed = 1)
            val winners = mutableSetOf<Pair<Int, Uuid>>()
            fixture.generate(played, writer, liveStore, path, session) { events ->
                events.forEach { event -> (event.fact as? HistoryFact.WinSettled)?.winDetails?.forEach { winners += event.roundNumber to it.playerId } }
            }
            fixture.generate(fixture.randomMoveRuntime(seed = 2), writer, liveStore, path, session)
            markPlayersHuman(path, played.matchId())
            assertTrue(winners.isNotEmpty(), "The match has no win to compare")

            assertTrue(writer.importMatchStatistics(statistics, evaluator, moduleRegistry, pause = Duration.ZERO))

            val imported = statistics.imported.single()
            assertEquals(played.matchId(), imported.matchId)
            assertEquals(winners.groupingBy { it.second }.eachCount(), imported.players.filter { it.wonRoundCount > 0 }.associate { it.playerId to it.wonRoundCount })
            assertEquals(listOf(1, 2, 3, 4), imported.players.map { it.finalRank }.sorted())
            assertTrue(imported.players.all { CommonStatisticsItems.CALL_RATE in it.items })
            assertTrue(imported.players.all { player -> (player.wonRoundCount > 0) == (player.largestWin?.standingTiles.orEmpty().isNotEmpty()) })
            assertEquals(winners.map { it.second }.toSet(), imported.players.filter { CommonStatisticsItems.WIN_TURN in it.items }.map { it.playerId }.toSet())

            statistics.imported.clear()
            assertTrue(writer.importMatchStatistics(statistics, evaluator, moduleRegistry, pause = Duration.ZERO))
            assertEquals(emptyList(), statistics.imported)
        } finally {
            writer.detach()
        }
    }

    /** 已經列入的對局不重讀，中斷後接著補算剩下的對局。 */
    @Test
    fun `counted matches are not read again`() = runBlocking<Unit> {
        val fixture = HistoryGenerationFixture()
        val liveStore = fixture.liveStore()
        val path = createTempDirectory("mahjongcraft-statistics-resume-").resolve("history.sqlite")
        val writer = fixture.writer(liveStore)
        val statistics = RecordingStatisticsStore()
        try {
            writer.attach(path)
            val runtime = fixture.randomMoveRuntime(seed = 1)
            fixture.generate(runtime, writer, liveStore, path, checkNotNull(writer.currentSessionId))
            markPlayersHuman(path, runtime.matchId())
            statistics.counted += runtime.matchId()

            assertTrue(writer.importMatchStatistics(statistics, evaluator, moduleRegistry, pause = Duration.ZERO))

            assertEquals(emptyList(), statistics.imported)
        } finally {
            writer.detach()
        }
    }

    /** 提供規則的擴充已經移除時略過那一場，不中斷其他對局的補算。 */
    @Test
    fun `a match of a removed rule is skipped`() = runBlocking<Unit> {
        val fixture = HistoryGenerationFixture()
        val liveStore = fixture.liveStore()
        val path = createTempDirectory("mahjongcraft-statistics-removed-rule-").resolve("history.sqlite")
        val writer = fixture.writer(liveStore)
        try {
            writer.attach(path)
            val runtime = fixture.randomMoveRuntime(seed = 1)
            fixture.generate(runtime, writer, liveStore, path, checkNotNull(writer.currentSessionId))
            markPlayersHuman(path, runtime.matchId())
        } finally {
            writer.detach()
        }
        val statistics = RecordingStatisticsStore()
        val withoutRules = fixture.writer(fixture.liveStore(), registries = emptyPersistenceRegistries())
        try {
            withoutRules.attach(path)

            assertTrue(withoutRules.importMatchStatistics(statistics, evaluator, moduleRegistry, pause = Duration.ZERO))

            assertEquals(emptyList(), statistics.imported)
        } finally {
            withoutRules.detach()
        }
    }

    /** 牌譜資料庫沒有接上時不補算，並回報沒有處理完。 */
    @Test
    fun `a detached history keeps the import pending`() = runBlocking<Unit> {
        val fixture = HistoryGenerationFixture()

        assertFalse(fixture.writer(fixture.liveStore()).importMatchStatistics(RecordingStatisticsStore(), evaluator, moduleRegistry))
    }

    /**
     * 把生成對局的玩家改記為真人。生成的對局只有 AI 玩家。
     *
     * @param path 牌譜資料庫。
     * @param matchId 場次。
     */
    private fun markPlayersHuman(path: Path, matchId: Uuid) {
        DriverManager.getConnection("jdbc:sqlite:${path.toAbsolutePath()}").use { connection ->
            connection.prepareStatement("UPDATE history_participant SET ai_strategy_id = NULL WHERE match_id = ?").use { statement ->
                statement.setString(1, matchId.toString())
                assertEquals(4, statement.executeUpdate())
            }
        }
    }

    /** 記下補算內容的對局數據儲存。 */
    private class RecordingStatisticsStore : MatchStatisticsStore {
        /** 已經列入的場次。 */
        val counted = mutableSetOf<Uuid>()

        /** 補算加入的對局。 */
        val imported = mutableListOf<CompletedMatchStatistics>()

        override suspend fun importCompleted(matches: List<CompletedMatchStatistics>): Int {
            imported += matches
            counted += matches.map { it.matchId }
            return matches.size
        }

        override suspend fun isCounted(matchId: Uuid): Boolean = matchId in counted

        override suspend fun record(update: MatchStatisticsUpdate, committedAtEpochMillis: Long): CompletedMatchStatistics? = error("The import does not record updates")

        override suspend fun reconcile(savedRevisions: Map<Uuid, Long>): Unit = error("The import does not reconcile")

        override suspend fun readStatistics(playerId: Uuid, query: PlayerStatisticsQuery): PlayerStatistics = error("The import does not query statistics")

        override suspend fun readPlayedRuleModuleIds(playerId: Uuid): List<String> = error("The import does not query rules")

        override suspend fun discard(matchId: Uuid): Unit = error("The import does not discard")

        override suspend fun readPlayers(playerIds: Set<Uuid>): Map<Uuid, StatisticsPlayerRecord> = error("Player records are not used here")

        override suspend fun readPlayersWithMatches(): Map<Uuid, PlayerStatisticsVisibility?> = error("Player records are not used here")

        override suspend fun writeVisibility(playerId: Uuid, visibility: PlayerStatisticsVisibility): Unit = error("Player records are not used here")

        override suspend fun readPinnedBadgeIds(playerId: Uuid): List<String> = error("Pinned badges are not used here")

        override suspend fun writePinnedBadgeIds(playerId: Uuid, badgeIds: List<String>): Unit = error("Pinned badges are not used here")
    }
}
