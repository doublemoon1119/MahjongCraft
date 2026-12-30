package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.statistics

import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.CompletedMatchStatistics
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerMatchStatistics
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemEvaluator
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemRegistry
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsVisibility
import com.doublemoon1119.mahjongcraft.flow.server.statistics.storage.MatchStatisticsStore
import com.doublemoon1119.mahjongcraft.format.persistence.registry.emptyPersistenceRegistries
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.DefaultNetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryQueryErrorCodeDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.PlayerStatisticsRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsAccessDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsConditionsDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsHumanFilterDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsPlayersRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsSharingActionDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsSharingRequestDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftStatisticsConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.StatisticsBadge
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.StatisticsBadgeKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.StatisticsBadgePinsRequest
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.StatisticsBadgesPayload
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.JdbcSqliteConnections
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.Slf4jStorageLog
import com.doublemoon1119.mahjongcraft.storage.statistics.sqlite.SqliteMatchStatisticsStore
import kotlinx.coroutines.runBlocking
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.uuid.Uuid

/** 驗證誰可以查看對局數據，以及公開、分享與尋找玩家的回覆。 */
class PlayerStatisticsAnswersTest {
    /** [owner] 取得的徽章數。 */
    private var badgeCount = 0

    private var config = MinecraftStatisticsConfig()
    private var now = Duration.ZERO
    private var onRead: suspend () -> Unit = {}
    private val owner = viewer("Owner")
    private val visitor = viewer("Visitor")
    private val admin = viewer("Admin").copy(isAdmin = true)
    private val names = listOf(owner, visitor, admin).associate { it.playerId to it.name }

    /** 沒有公開時只有自己與管理員可以查看，管理員也受伺服器設定限制。 */
    @Test
    fun `private data is only for its owner and admins`() = withAnswers { answers ->
        assertEquals(StatisticsAccessDto.OWN, answers.access(owner))
        assertNull(answers.access(visitor))
        assertEquals(StatisticsAccessDto.ADMIN, answers.access(admin))

        config = config.copy(allowAdminQuery = false)
        assertNull(answers.access(admin))
        config = config.copy(defaultVisibility = PlayerStatisticsVisibility.PUBLIC)
        assertEquals(StatisticsAccessDto.PUBLIC, answers.access(visitor))
    }

    /** 分享期間其他玩家可以查看；期限到、停止分享或停用分享後不能。 */
    @Test
    fun `a share opens the data for a while`() = withAnswers { answers ->
        val sharing = answers.change(owner, StatisticsSharingActionDto.SHARE)
        assertEquals(config.shareDuration.inWholeMilliseconds, sharing.sharing?.shareRemainingMillis)
        assertEquals(StatisticsAccessDto.SHARED, answers.access(visitor))
        assertEquals(HistoryQueryErrorCodeDto.RATE_LIMITED, answers.change(owner, StatisticsSharingActionDto.SHARE).errorCode)
        config = config.copy(sharingEnabled = false)
        assertNull(answers.access(visitor))
        config = config.copy(sharingEnabled = true)

        now += config.shareDuration
        assertNull(answers.access(visitor))
        assertNull(answers.change(owner, StatisticsSharingActionDto.SHARE).errorCode)
        assertNull(answers.change(owner, StatisticsSharingActionDto.STOP_SHARING).sharing?.shareRemainingMillis)
        assertNull(answers.access(visitor))
    }

    /** 公開後先前的分享仍然可以開啟，改回只有自己時全部失效。 */
    @Test
    fun `switching to private ends earlier shares`() = withAnswers { answers ->
        answers.change(owner, StatisticsSharingActionDto.SHARE)
        val public = assertNotNull(answers.change(owner, StatisticsSharingActionDto.MAKE_PUBLIC).sharing)
        assertTrue(public.isPublic)
        assertNull(public.shareRemainingMillis)
        assertEquals(StatisticsAccessDto.PUBLIC, answers.access(visitor))

        assertFalse(assertNotNull(answers.change(owner, StatisticsSharingActionDto.MAKE_PRIVATE).sharing).isPublic)
        assertNull(answers.access(visitor))
    }

    /** 讀取途中停止分享時不送出資料。 */
    @Test
    fun `stopping a share while the data is read withholds it`() = withAnswers { answers ->
        answers.change(owner, StatisticsSharingActionDto.SHARE)
        onRead = { answers.change(owner, StatisticsSharingActionDto.STOP_SHARING) }

        val payload = answers.statistics(visitor, request(owner))
        assertEquals(HistoryQueryErrorCodeDto.ACCESS_DENIED, payload.response.errorCode)
        assertNull(payload.response.statistics)
        assertNull(payload.badges)
    }

    /** 沒有打過的規則不能分享；停用分享或查閱時拒絕。 */
    @Test
    fun `sharing is refused when it is not possible`() = withAnswers { answers ->
        assertEquals(HistoryQueryErrorCodeDto.INVALID_REQUEST, answers.change(owner, StatisticsSharingActionDto.SHARE, rule = "test:other").errorCode)
        config = config.copy(sharingEnabled = false)
        assertEquals(HistoryQueryErrorCodeDto.ACCESS_DENIED, answers.change(owner, StatisticsSharingActionDto.SHARE).errorCode)
        config = config.copy(queryEnabled = false)
        assertEquals(HistoryQueryErrorCodeDto.QUERY_DISABLED, answers.change(owner, StatisticsSharingActionDto.MAKE_PUBLIC).errorCode)
        assertEquals(HistoryQueryErrorCodeDto.QUERY_DISABLED, answers.statistics(owner, request(owner)).response.errorCode)
        assertEquals(HistoryQueryErrorCodeDto.QUERY_DISABLED, answers.players(owner, emptyMap(), StatisticsPlayersRequestDto("test", "")).errorCode)
    }

    /** 分享狀態只給自己，而且世界要開放給其他玩家。 */
    @Test
    fun `the sharing state is only for the owner of a shared world`() = withAnswers { answers ->
        assertNotNull(answers.statistics(owner, request(owner)).response.sharing)
        assertNull(answers.statistics(owner.copy(worldIsShared = false), request(owner)).response.sharing)
        assertNull(answers.statistics(admin, request(owner)).response.sharing)
        assertEquals("Owner", answers.statistics(admin, request(owner)).response.playerName)
    }

    /** 自己與可以查看的玩家看到同樣的徽章與釘選順序，不能查看時沒有。 */
    @Test
    fun `badges follow the access to the match data`() = withAnswers { answers ->
        badgeCount = 3
        val pinned = listOf("test:2", "test:other")
        assertEquals(pinned, answers.pinBadges(owner, StatisticsBadgePinsRequest(requestId = "test", pinnedIds = pinned)).pinnedIds)

        listOf(owner, admin).forEach { viewer ->
            val badges = assertNotNull(answers.statistics(viewer, request(owner)).badges)
            assertEquals(pinned, badges.pinnedIds)
            assertEquals(listOf("test:2", "test:0", "test:1"), badges.earned.map { it.id })
            assertEquals(RULE, badges.earned.first().title)
        }
        assertNull(answers.statistics(visitor, request(owner)).badges)
    }

    /** 徽章太多時先排列再截斷，釘選的一定保留。 */
    @Test
    fun `pinned badges survive the limit`() = withAnswers { answers ->
        badgeCount = StatisticsBadgesPayload.MAX_BADGES + 5
        val last = "test:${badgeCount - 1}"
        answers.pinBadges(owner, StatisticsBadgePinsRequest(requestId = "test", pinnedIds = listOf(last)))

        val earned = assertNotNull(answers.statistics(owner, request(owner)).badges).earned
        assertEquals(StatisticsBadgesPayload.MAX_BADGES, earned.size)
        assertEquals(last, earned.first().id)
    }

    /** 不合格式或停用查閱時不改變釘選。 */
    @Test
    fun `refused pins are not saved`() = withAnswers { answers ->
        fun request(vararg ids: String) = StatisticsBadgePinsRequest(requestId = "test", pinnedIds = ids.toList())
        answers.pinBadges(owner, request("test:0"))
        assertEquals(HistoryQueryErrorCodeDto.INVALID_REQUEST, answers.pinBadges(owner, request("test:1", "test:1")).errorCode)
        config = config.copy(queryEnabled = false)
        assertEquals(HistoryQueryErrorCodeDto.QUERY_DISABLED, answers.pinBadges(owner, request("test:1")).errorCode)
        config = config.copy(queryEnabled = true)

        assertEquals(listOf("test:0"), answers.statistics(owner, request(owner)).badges?.pinnedIds)
    }

    /** 沒有輸入名稱時只列線上玩家；輸入後也列出有對局數據的離線玩家。不能查看的玩家不透露有沒有對局數據。 */
    @Test
    fun `the player list explains who can be viewed`() = withAnswers { answers ->
        val online = mapOf(visitor.playerId to "Visitor", admin.playerId to "Admin")
        val rows = answers.players(visitor, online, StatisticsPlayersRequestDto("test", "")).players
        assertEquals(listOf("Admin"), rows.map { it.name })
        assertTrue(rows.single().isOnline)

        val found = answers.players(visitor, online, StatisticsPlayersRequestDto("test", "OWN")).players.single()
        assertEquals("Owner", found.name)
        assertFalse(found.isOnline || found.hasMatches)
        assertNull(found.access)
        answers.change(owner, StatisticsSharingActionDto.MAKE_PUBLIC)
        val public = answers.players(visitor, online, StatisticsPlayersRequestDto("test", "OWN")).players.single()
        assertEquals(StatisticsAccessDto.PUBLIC, public.access)
        assertTrue(public.hasMatches)

        assertEquals(emptyList(), answers.players(owner, emptyMap(), StatisticsPlayersRequestDto("test", "Visitor")).players)
    }

    /**
     * 以存有 [owner] 一場對局的資料庫執行 [block]。
     *
     * @param block 使用回覆的動作。
     */
    private fun withAnswers(block: suspend (PlayerStatisticsAnswers) -> Unit) = runBlocking<Unit> {
        val path = createTempDirectory("mahjongcraft-statistics-answers-").resolve("statistics.sqlite")
        val store = SqliteMatchStatisticsStore.open(JdbcSqliteConnections(path), emptyPersistenceRegistries().componentViews, Slf4jStorageLog)
        try {
            store.importCompleted(listOf(match()))
            block(
                PlayerStatisticsAnswers(
                    store = {
                        object : MatchStatisticsStore by store {
                            override suspend fun readPlayedRuleModuleIds(playerId: Uuid): List<String> = store.readPlayedRuleModuleIds(playerId).also { onRead() }
                        }
                    },
                    isImporting = { false },
                    evaluator = PlayerStatisticsItemEvaluator(PlayerStatisticsItemRegistry()),
                    networkRegistries = DefaultNetworkDtoRegistries(),
                    config = { config },
                    shares = PlayerStatisticsShares { now },
                    nameOf = names::get,
                    findPlayerIds = { query -> names.filterValues { it.contains(query, ignoreCase = true) }.keys },
                    badgesOf = { playerId, rule -> if (playerId == owner.playerId) List(badgeCount) { badge(it, rule) } else emptyList() },
                ),
            )
        } finally {
            store.close()
        }
    }

    /**
     * 建立徽章。
     *
     * @param index 順序。
     * @param rule 查詢的規則，記在名稱中。
     * @return 徽章。
     */
    private fun badge(index: Int, rule: String?) = StatisticsBadge(
        id = "test:$index",
        kind = StatisticsBadgeKind.GOAL,
        isRuleSpecific = true,
        title = rule.orEmpty(),
        description = "",
        icon = "",
        earnedAtEpochMillis = null,
    )

    /** @return [owner] 打完的一場對局。 */
    private fun match() = CompletedMatchStatistics(
        matchId = Uuid.random(),
        ruleModuleId = RULE,
        endedAtEpochMillis = 1L,
        playerCount = 4,
        roundCount = 8,
        players = listOf(
            element = PlayerMatchStatistics(
                playerId = owner.playerId,
                wonRoundCount = 1,
                selfDrawnRoundCount = 0,
                dealtInRoundCount = 0,
                finalRank = 1,
                finalScore = 0,
            ),
        ),
    )

    /**
     * 查看 [owner] 的理由。
     *
     * @param viewer 查看的玩家。
     * @return 不能查看時為 null。
     */
    private suspend fun PlayerStatisticsAnswers.access(viewer: StatisticsViewer): StatisticsAccessDto? {
        val response = statistics(viewer, request(owner)).response
        assertEquals(if (response.access == null) HistoryQueryErrorCodeDto.ACCESS_DENIED else null, response.errorCode)
        return response.access
    }

    /**
     * 改變公開與分享狀態。
     *
     * @param viewer 提出要求的玩家。
     * @param action 動作。
     * @param rule 分享的規則。
     * @return 回覆。
     */
    private suspend fun PlayerStatisticsAnswers.change(viewer: StatisticsViewer, action: StatisticsSharingActionDto, rule: String = RULE) = changeSharing(viewer, StatisticsSharingRequestDto(requestId = "test", action = action, conditions = conditions(rule)))

    /**
     * 建立查詢要求。
     *
     * @param target 要查看的玩家。
     * @return 要求。
     */
    private fun request(target: StatisticsViewer) = PlayerStatisticsRequestDto(requestId = "test", playerId = target.playerId.toString(), conditions = conditions(rule = null))

    /**
     * 建立條件。
     *
     * @param rule 規則。
     * @return 全部對局的條件。
     */
    private fun conditions(rule: String?) = StatisticsConditionsDto(ruleModuleId = rule, humans = StatisticsHumanFilterDto.ALL, recentMatchLimit = null)

    /**
     * 建立一般玩家。
     *
     * @param name 名稱。
     * @return 玩家。
     */
    private fun viewer(name: String) = StatisticsViewer(playerId = Uuid.random(), name = name, isAdmin = false, worldIsShared = true)

    private companion object {
        /** 打過的規則。 */
        const val RULE = "test:rule"
    }
}
