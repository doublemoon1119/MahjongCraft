package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.statistics

import com.doublemoon1119.mahjongcraft.flow.api.statistics.v0.PlayerStatisticsTotals
import com.doublemoon1119.mahjongcraft.flow.api.statistics.v0.PlayerStatisticsUpdatedEvent
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.CompletedMatchStatistics
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerMatchStatistics
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemEvaluator
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemRegistry
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsVisibility
import com.doublemoon1119.mahjongcraft.format.persistence.registry.emptyPersistenceRegistries
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0.PlayerStatisticsQueries
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0.StatisticsPlayer
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.JdbcSqliteConnections
import com.doublemoon1119.mahjongcraft.testing.flow.common.concurrency.TestCoroutineDispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.runBlocking
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** 驗證累計的對局數據交給進度與擴充的時機。 */
class PlayerStatisticsTotalsServiceTest {
    private val first = Uuid.random()
    private val second = Uuid.random()
    private val checks = Channel<Pair<Uuid, List<PlayerStatisticsTotals>>>(Channel.UNLIMITED)
    private val events = Channel<PlayerStatisticsUpdatedEvent>(Channel.UNLIMITED)

    /** 伺服器設定的預設公開範圍。 */
    @Volatile
    private var defaultVisibility = PlayerStatisticsVisibility.ONLY_SELF

    /** 更新時每位玩家各檢查一次進度並通知一次；進度檢查帶全部規則，通知只帶更新的規則。一位玩家的進度檢查失敗不影響通知與其他玩家。 */
    @Test
    fun `an update reaches achievements and extensions`() = withService(failingCheck = first) { statistics, _ ->
        import(statistics, match(OTHER_RULE, second))
        assertEquals(second, events.receive().totals.playerId)
        checks.receive()

        import(statistics, match(RULE, first, second))

        val updated = List(2) { events.receive() }
        assertEquals(setOf(first, second), updated.map { it.totals.playerId }.toSet())
        assertEquals(listOf(RULE, RULE), updated.map { it.totals.ruleModuleId })
        assertEquals(listOf(null, null), updated.map { it.matchId })
        val (checked, totals) = checks.receive()
        assertEquals(second, checked)
        assertEquals(setOf(RULE, OTHER_RULE), totals.map { it.ruleModuleId }.toSet())
    }

    /** 玩家加入時以已有的對局數據檢查進度，沒有對局的玩家不檢查。 */
    @Test
    fun `joining checks the existing data`() = withService { statistics, service ->
        import(statistics, match(RULE, first))
        checks.receive()

        service.checkAchievements(second)
        service.checkAchievements(first)

        assertEquals(first, checks.receive().first)
    }

    /** 擴充可以查詢離線玩家；回呼失敗只影響自己，丟出取消例外也一樣。撤除後查詢立即得到 null。 */
    @Test
    fun `extensions can query until the world closes`() = withService { statistics, service ->
        import(statistics, match(RULE, first))
        val answers = Channel<List<PlayerStatisticsTotals>?>(Channel.UNLIMITED)

        PlayerStatisticsQueries.readTotals(first) { error("broken callback") }
        PlayerStatisticsQueries.readTotals(first) { throw CancellationException("broken callback") }
        PlayerStatisticsQueries.readTotals(first, answers::trySend)
        assertEquals(listOf(RULE to 1), answers.receive()?.map { it.ruleModuleId to it.matchCount })
        PlayerStatisticsQueries.readTotals(second, answers::trySend)
        assertEquals(emptyList(), answers.receive())

        statistics.detach()
        PlayerStatisticsQueries.readTotals(first, answers::trySend)
        assertNull(answers.receive())
        service.retire()
        service.startSession()
        PlayerStatisticsQueries.readTotals(first, answers::trySend)
        assertNull(answers.tryReceive().getOrThrow())
    }

    /** 擴充可以列出有對局的玩家並確認公開設定。沒有選擇過的玩家跟隨伺服器目前的預設；資料庫關閉後得到 null。 */
    @Test
    fun `extensions see who is public`() = withService { statistics, _ ->
        import(statistics, match(RULE, first, second))
        val store = assertNotNull(statistics.store)
        store.writeVisibility(first, PlayerStatisticsVisibility.PUBLIC)
        val listed = Channel<List<StatisticsPlayer>?>(Channel.UNLIMITED)
        val single = Channel<StatisticsPlayer?>(Channel.UNLIMITED)

        PlayerStatisticsQueries.readPlayers(listed::trySend)
        assertEquals(mapOf(first to true, second to false), listed.receive()?.associate { it.playerId to it.isPublic })
        defaultVisibility = PlayerStatisticsVisibility.PUBLIC
        store.writeVisibility(first, PlayerStatisticsVisibility.ONLY_SELF)
        PlayerStatisticsQueries.readPlayers(listed::trySend)
        assertEquals(mapOf(first to false, second to true), listed.receive()?.associate { it.playerId to it.isPublic })

        val withoutMatches = Uuid.random()
        PlayerStatisticsQueries.readPlayer(first, single::trySend)
        assertEquals(false, single.receive()?.isPublic)
        PlayerStatisticsQueries.readPlayer(withoutMatches, single::trySend)
        assertEquals(withoutMatches to true, single.receive()?.let { it.playerId to it.isPublic })

        statistics.detach()
        PlayerStatisticsQueries.readPlayers(listed::trySend)
        assertNull(listed.receive())
        PlayerStatisticsQueries.readPlayer(first, single::trySend)
        assertNull(single.receive())
    }

    /**
     * 以接上資料庫並開始的服務執行 [block]，結束後撤除。
     *
     * @param failingCheck 檢查進度時一定失敗的玩家。
     * @param block 使用服務的動作。
     */
    private fun withService(failingCheck: Uuid? = null, block: suspend CoroutineScope.(MatchStatisticsService, PlayerStatisticsTotalsService) -> Unit) = runBlocking<Unit> {
        val dispatchers = TestCoroutineDispatchers(io = Dispatchers.IO)
        val statistics = MatchStatisticsService(
            moduleRegistry = MahjongModuleRegistryImpl(),
            componentRegistry = ComponentRegistryImpl(),
            componentViews = emptyPersistenceRegistries().componentViews,
            evaluator = PlayerStatisticsItemEvaluator(PlayerStatisticsItemRegistry()),
            isExcluded = { false },
            dispatchers = dispatchers,
        )
        assertNull(statistics.attach(JdbcSqliteConnections(createTempDirectory("mahjongcraft-statistics-totals-").resolve("statistics.sqlite")), emptyMap()))
        val job = Job()
        val service = PlayerStatisticsTotalsService(
            statistics = statistics,
            scope = CoroutineScope(Dispatchers.Default + job),
            dispatchers = dispatchers,
            achievements = { playerId, totals ->
                check(playerId != failingCheck) { "The test check fails" }
                checks.trySend(playerId to totals)
            },
            publish = { events.trySend(it) },
            failurePolicy = ExtensionFailurePolicy.Default,
            defaultVisibility = { defaultVisibility },
        )
        service.startSession()
        try {
            block(statistics, service)
        } finally {
            service.retire()
            job.cancelAndJoin()
            statistics.detach()
        }
    }

    /**
     * 補算一場對局。
     *
     * @param statistics 對局數據服務。
     * @param match 加入的對局。
     */
    private suspend fun CoroutineScope.import(statistics: MatchStatisticsService, match: CompletedMatchStatistics) {
        assertNotNull(
            actual = statistics.startImport(this) { store, _, _ ->
                store.importCompleted(listOf(match))
                true
            },
        ).join()
    }

    /**
     * 建立一場打完的對局。
     *
     * @param ruleModuleId 規則。
     * @param playerIds 真人玩家。
     * @return 對局數據。
     */
    private fun match(ruleModuleId: String, vararg playerIds: Uuid) = CompletedMatchStatistics(
        matchId = Uuid.random(),
        ruleModuleId = ruleModuleId,
        endedAtEpochMillis = 1L,
        playerCount = 4,
        roundCount = 4,
        players = playerIds.mapIndexed { index, playerId ->
            PlayerMatchStatistics(playerId = playerId, wonRoundCount = 0, selfDrawnRoundCount = 0, dealtInRoundCount = 0, finalRank = index + 1, finalScore = 0)
        },
    )

    private companion object {
        /** 測試規則。 */
        const val RULE = "test:rule"

        /** 另一個測試規則。 */
        const val OTHER_RULE = "test:other"
    }
}
