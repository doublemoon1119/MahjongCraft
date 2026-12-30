package com.doublemoon1119.mahjongcraft.storage.statistics.sqlite

import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailEntry
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailField
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailValue
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.CompletedMatchStatistics
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.MatchStatisticsEnding
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.MatchStatisticsUpdate
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerMatchStatistics
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatistics
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemCount
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemKind
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsQuery
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsVisibility
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.RoundWinRecord
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.StatisticsContribution
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.StatisticsHumanFilter
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.StatisticsParticipant
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.StatisticsWinRecord
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.StatisticsWonHand
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.StatisticsWonMeld
import com.doublemoon1119.mahjongcraft.flow.server.statistics.storage.StatisticsPlayerRecord
import com.doublemoon1119.mahjongcraft.format.persistence.registry.emptyPersistenceRegistries
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileFaceView
import com.doublemoon1119.mahjongcraft.storage.common.testing.SilentStorageLog
import com.doublemoon1119.mahjongcraft.storage.common.testing.createTestDirectory
import com.doublemoon1119.mahjongcraft.storage.common.testing.executeSql
import com.doublemoon1119.mahjongcraft.storage.common.testing.fileConnections
import com.doublemoon1119.mahjongcraft.storage.common.testing.querySql
import com.doublemoon1119.mahjongcraft.storage.common.testing.readFile
import com.doublemoon1119.mahjongcraft.storage.common.testing.resolve
import com.doublemoon1119.mahjongcraft.storage.common.testing.withOtherConnection
import com.doublemoon1119.mahjongcraft.storage.common.testing.writeFile
import kotlinx.coroutines.test.runTest
import kotlinx.io.files.Path
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證對局數據的寫入、重新開啟與查詢。 */
class SqliteMatchStatisticsStoreTest {
    private val first = Uuid.random()
    private val second = Uuid.random()
    private val ai = Uuid.random()

    /** 進行中的對局不列入；打完後每位真人玩家各有自己的對局數據，AI 沒有。 */
    @Test
    fun `only a completed match counts`() = runTest {
        val store = open(newPath())
        val matchId = Uuid.random()
        store.record(started(matchId), 1L)
        store.record(won(matchId, revision = 3, round = 0, winner = first, discarder = second), 2L)
        assertEquals(PlayerStatistics.EMPTY, store.readStatistics(first, ALL))
        assertEquals(emptyList(), store.readPlayedRuleModuleIds(first))

        store.record(completed(matchId, revision = 9), 3L)

        assertEquals(statistics(won = 1, rank = 1), store.readStatistics(first, ALL))
        assertEquals(statistics(dealtIn = 1, rank = 2), store.readStatistics(second, ALL))
        assertEquals(PlayerStatistics.EMPTY, store.readStatistics(ai, ALL))
        assertEquals(listOf(RULE), store.readPlayedRuleModuleIds(first))
        store.close()
    }

    /** 丟棄的對局不再收下更新，打完後由牌譜補算才列入。 */
    @Test
    fun `a discarded match can only be imported`() = runTest {
        val store = open(newPath())
        val matchId = Uuid.random()
        store.record(started(matchId), 1L)
        store.discard(matchId)
        store.record(completed(matchId, revision = 9), 3L)
        assertFalse(store.isCounted(matchId))

        assertEquals(1, store.importCompleted(listOf(match(endedAt = 5L, rank = 1, humans = 2).copy(matchId = matchId))))
        assertTrue(store.isCounted(matchId))
        store.close()
    }

    /** 公開範圍在重新開啟後保留，沒有選擇過或沒有對局的玩家也列在結果中。全部玩家的清單只有打完過對局的玩家。 */
    @Test
    fun `the chosen visibility is kept`() = runTest {
        val path = newPath()
        open(path).apply {
            val played = match(endedAt = 5L, rank = 1, humans = 2)
            importCompleted(listOf(played.copy(players = listOf(played.players[0], played.players[1].copy(playerId = second)))))
            writeVisibility(first, PlayerStatisticsVisibility.PUBLIC)
            writeVisibility(ai, PlayerStatisticsVisibility.PUBLIC)
            writeVisibility(ai, PlayerStatisticsVisibility.ONLY_SELF)
            close()
        }

        open(path).apply {
            assertEquals(
                expected = mapOf(
                    first to StatisticsPlayerRecord(visibility = PlayerStatisticsVisibility.PUBLIC, hasMatches = true),
                    second to StatisticsPlayerRecord(visibility = null, hasMatches = true),
                    ai to StatisticsPlayerRecord(visibility = PlayerStatisticsVisibility.ONLY_SELF, hasMatches = false),
                ),
                actual = readPlayers(setOf(first, second, ai)),
            )
            assertEquals(mapOf(first to PlayerStatisticsVisibility.PUBLIC, second to null), readPlayersWithMatches())
            close()
        }
    }

    /** 釘選的徽章依排列的順序保留，新的內容取代舊的，不影響其他玩家與公開範圍。 */
    @Test
    fun `pinned badges keep their order`() = runTest {
        val path = newPath()
        open(path).apply {
            writeVisibility(first, PlayerStatisticsVisibility.PUBLIC)
            writePinnedBadgeIds(first, listOf("test:a", "test:b"))
            writePinnedBadgeIds(second, listOf("test:a"))
            writePinnedBadgeIds(first, listOf("test:c", "test:a"))
            close()
        }

        open(path).apply {
            assertEquals(listOf("test:c", "test:a"), readPinnedBadgeIds(first))
            assertEquals(listOf("test:a"), readPinnedBadgeIds(second))
            assertEquals(PlayerStatisticsVisibility.PUBLIC, readPlayers(setOf(first)).getValue(first).visibility)
            writePinnedBadgeIds(first, emptyList())
            assertEquals(emptyList(), readPinnedBadgeIds(first))
            close()
        }
    }

    /** 對局跨越關閉與重新開啟時，之前記下的和牌仍然列入。 */
    @Test
    fun `a match continues after reopening`() = runTest {
        val path = newPath()
        val matchId = Uuid.random()
        open(path).apply {
            record(started(matchId), 1L)
            record(won(matchId, revision = 3, round = 0, winner = first), 2L)
            close()
        }

        open(path).apply {
            record(won(matchId, revision = 5, round = 1, winner = first), 3L)
            record(completed(matchId, revision = 9), 4L)
            assertEquals(statistics(won = 2, selfDrawn = 2, rank = 1), readStatistics(first, ALL))
            close()
        }
    }

    /** 同一筆更新重複傳入時只計算一次。 */
    @Test
    fun `repeated updates count once`() = runTest {
        val store = open(newPath())
        val matchId = Uuid.random()
        val updates = listOf(started(matchId), won(matchId, revision = 3, round = 0, winner = first), completed(matchId, revision = 9))

        updates.forEach { update -> repeat(2) { store.record(update, 1L) } }
        updates.forEach { store.record(it, 2L) }

        assertEquals(statistics(won = 1, selfDrawn = 1, rank = 1), store.readStatistics(first, ALL))
        store.close()
    }

    /** 存檔比對局數據舊時，作廢的和牌即使沒有重新和牌也不列入。 */
    @Test
    fun `wins after the restored save are withdrawn`() = runTest {
        val store = open(newPath())
        val matchId = Uuid.random()
        store.record(started(matchId), 1L)
        store.record(won(matchId, revision = 3, round = 0, winner = first), 2L)
        store.record(won(matchId, revision = 7, round = 1, winner = first), 3L)

        store.reconcile(mapOf(matchId to 6L))
        store.record(completed(matchId, revision = 20), 4L)

        assertEquals(1, store.readStatistics(first, ALL).wonRoundCount)
        store.close()
    }

    /** 對局打完後從較早的存檔繼續時，原本的結果撤回，改以重新打完的結果列入；之前的和牌仍然列入。 */
    @Test
    fun `a result after the restored save is replaced`() = runTest {
        val path = newPath()
        val matchId = Uuid.random()
        open(path).apply {
            record(started(matchId), 1L)
            record(won(matchId, revision = 3, round = 0, winner = first), 2L)
            record(won(matchId, revision = 7, round = 1, winner = first), 3L)
            record(completed(matchId, revision = 9), 4L)
            close()
        }

        open(path).apply {
            reconcile(mapOf(matchId to 5L))
            assertEquals(PlayerStatistics.EMPTY, readStatistics(first, ALL))
            record(completed(matchId, revision = 9), 5L)
            assertEquals(statistics(won = 1, selfDrawn = 1, rank = 1), readStatistics(first, ALL))
            close()
        }
    }

    /** 中途終止後從較早的存檔繼續並打完時，仍然列入完整的對局。 */
    @Test
    fun `an abort after the restored save is withdrawn`() = runTest {
        val store = open(newPath())
        val matchId = Uuid.random()
        store.record(started(matchId), 1L)
        store.record(won(matchId, revision = 3, round = 0, winner = first), 2L)
        store.record(aborted(matchId, revision = 4), 3L)

        store.reconcile(mapOf(matchId to 3L))
        store.record(completed(matchId, revision = 9), 4L)

        assertEquals(statistics(won = 1, selfDrawn = 1, rank = 1), store.readStatistics(first, ALL))
        store.close()
    }

    /** 存檔已經包含結束的對局，或不再保存它時，結果維持列入，之後的更新不影響它。 */
    @Test
    fun `a saved result stays`() = runTest {
        val store = open(newPath())
        val matchId = Uuid.random()
        store.record(started(matchId), 1L)
        store.record(completed(matchId, revision = 9), 2L)
        val expected = statistics(rank = 1)

        store.reconcile(mapOf(matchId to 9L))
        assertEquals(expected, store.readStatistics(first, ALL))
        store.record(aborted(matchId, revision = 10), 3L)
        assertEquals(expected, store.readStatistics(first, ALL))
        store.reconcile(emptyMap())
        assertEquals(expected, store.readStatistics(first, ALL))
        store.close()
    }

    /** 中途終止、沒有記下開局，以及已經不存在的對局都不列入，對帳後也不留下內容。 */
    @Test
    fun `aborted, partly seen and vanished matches leave nothing`() = runTest {
        val path = newPath()
        val store = open(path)
        val abortedId = Uuid.random()
        store.record(started(abortedId), 1L)
        store.record(won(abortedId, revision = 3, round = 0, winner = first), 2L)
        store.record(aborted(abortedId, revision = 4), 3L)
        store.record(completed(abortedId, revision = 9), 4L)

        val partlySeen = Uuid.random()
        store.record(won(partlySeen, revision = 3, round = 0, winner = first), 5L)
        store.record(completed(partlySeen, revision = 9), 6L)

        val vanished = Uuid.random()
        store.record(started(vanished), 7L)
        store.record(won(vanished, revision = 3, round = 0, winner = first), 8L)
        store.reconcile(emptyMap())

        assertEquals(PlayerStatistics.EMPTY, store.readStatistics(first, ALL))
        store.close()
        ACTIVE_TABLES.forEach { table -> assertEquals(listOf<Long?>(0L), querySql(path, "SELECT COUNT(*) FROM $table") { it.getLong(0) }, table) }
    }

    /** 只有把對局列入查詢的更新回報對局：同一筆重試時再回報一次，之後的更新不回報。 */
    @Test
    fun `only the update that lists a match returns it`() = runTest {
        val store = open(newPath())
        val matchId = Uuid.random()

        assertNull(store.record(started(matchId), 1L))
        val listed = assertNotNull(store.record(completed(matchId, revision = 9), 5L))
        assertEquals(listed, store.record(completed(matchId, revision = 9), 5L))
        assertNull(store.record(completed(matchId, revision = 10), 6L))

        assertEquals(matchId, listed.matchId)
        assertEquals(setOf(first, second), listed.players.map { it.playerId }.toSet())
        store.close()
    }

    /** 統計項目與和牌一起保存：作廢的內容不列入，打完後依篩選到的對局合計。 */
    @Test
    fun `registered items follow the match`() = runTest {
        val path = newPath()
        val store = open(path)
        val matchId = Uuid.random()
        store.record(started(matchId), 1L)
        store.record(contributed(matchId, revision = 3, StatisticsContribution(first, CALLED, roundSerial = 0), StatisticsContribution(first, POINTS, roundSerial = 0, amount = 8_000)), 2L)
        store.record(contributed(matchId, revision = 5, StatisticsContribution(first, POINTS, roundSerial = 1, amount = 1_000)), 3L)
        store.reconcile(mapOf(matchId to 4L))
        store.record(contributed(matchId, revision = 5, StatisticsContribution(first, POINTS, roundSerial = 1, amount = 2_000)), 4L)
        val itemKinds = mapOf(CALLED to PlayerStatisticsItemKind.ROUND_SHARE, POINTS to PlayerStatisticsItemKind.WIN_AVERAGE)

        store.record(completed(matchId, revision = 9, itemKinds), 5L)
        store.importCompleted(listOf(match(endedAt = 1L, rank = 1, humans = 1, items = mapOf(CALLED to PlayerStatisticsItemCount(2, 8)))))

        assertEquals(mapOf(CALLED to PlayerStatisticsItemCount(3, 16), POINTS to PlayerStatisticsItemCount(10_000, 2)), store.readStatistics(first, ALL).items)
        assertEquals(mapOf(CALLED to PlayerStatisticsItemCount(1, 8), POINTS to PlayerStatisticsItemCount(10_000, 2)), store.readStatistics(first, ALL.copy(recentMatchLimit = 1)).items)
        assertEquals(mapOf(CALLED to PlayerStatisticsItemCount(0, 8)), store.readStatistics(second, ALL).items)

        store.reconcile(mapOf(matchId to 8L))
        assertEquals(mapOf(CALLED to PlayerStatisticsItemCount(2, 8)), store.readStatistics(first, ALL).items)
        store.close()
    }

    /** 和牌條目與最大的和牌跟著進行中的對局保存，還原到和牌之前時一併撤回。 */
    @Test
    fun `win records follow the match`() = runTest {
        val path = newPath()
        val matchId = Uuid.random()
        val large = hand(size = 8, points = 100)
        open(path).apply {
            record(started(matchId), 1L)
            record(wonHand(matchId, revision = 3, round = 0, hand(size = 3, points = 900), "test:a", "test:b"), 2L)
            record(wonHand(matchId, revision = 4, round = 1, large, "test:a"), 3L)
            record(wonHand(matchId, revision = 5, round = 2, hand(size = 99, points = 1), "test:c"), 4L)
            close()
        }

        open(path).apply {
            reconcile(mapOf(matchId to 4L))
            record(completed(matchId, revision = 9), 5L)

            val statistics = readStatistics(first, ALL)
            assertEquals(mapOf("test:a" to 2, "test:b" to 1), statistics.patternCounts)
            assertEquals(large, statistics.recentLargestWin)
            assertNull(readStatistics(second, ALL).recentLargestWin)
            close()
        }
    }

    /** 無法還原的和牌牌面不顯示，其他對局數據照常讀取。 */
    @Test
    fun `an unreadable largest win does not hide the other statistics`() = runTest {
        val path = newPath()
        open(path).apply {
            importCompleted(listOf(match(endedAt = 1L, rank = 1, humans = 1).withWin(hand(size = 1, points = 1))))
            close()
        }
        withOtherConnection(path) { it.executeSql("UPDATE statistics_player_match_win SET hand = '{}'") }

        val store = open(path)
        val statistics = store.readStatistics(first, ALL)
        assertNull(statistics.recentLargestWin)
        assertEquals(mapOf("test:a" to 1), statistics.patternCounts)
        assertEquals(1, statistics.matchCount)
        store.close()
    }

    /** 最大的和牌只看符合條件的最近幾場，大小相同時取較晚的一場。和牌條目累計全部對局。 */
    @Test
    fun `the largest recent win ignores older matches`() = runTest {
        val store = open(newPath())
        val latest = hand(size = 5, points = 20, winning = 2)
        store.importCompleted(
            matches = listOf(
                match(endedAt = 100L, rank = 1, humans = 1).withWin(hand(size = 4, points = 90)),
                match(endedAt = 99L, rank = 1, humans = 1).withWin(latest),
                match(endedAt = 98L, rank = 1, humans = 1).withWin(hand(size = 5, points = 30, winning = 1)),
                match(endedAt = 97L, rank = 1, humans = 1, rule = OTHER_RULE).withWin(hand(size = 80, points = 90)),
            ) + List(PlayerStatistics.RECENT_RANK_LIMIT) { match(endedAt = 50L - it, rank = 1, humans = 1) } +
                match(endedAt = 1L, rank = 1, humans = 1).withWin(hand(size = 70, points = 70)),
        )

        val statistics = store.readStatistics(first, ALL)

        assertEquals(latest, statistics.recentLargestWin)
        assertEquals(mapOf("test:a" to 4), statistics.patternCounts)
        store.close()
    }

    /** 補入的對局只加入一次，也不改變已經列入的對局。 */
    @Test
    fun `imported matches are added once`() = runTest {
        val store = open(newPath())
        val recorded = Uuid.random()
        store.record(started(recorded), 1L)
        store.record(completed(recorded, revision = 9), 2L)
        val imported = match(endedAt = 1L, rank = 2, humans = 1)
        val abortedId = Uuid.random()
        store.record(started(abortedId), 3L)
        store.record(aborted(abortedId, revision = 9), 4L)

        assertEquals(1, store.importCompleted(listOf(match(endedAt = 5L, rank = 3, humans = 1).copy(matchId = recorded), imported)))
        assertEquals(0, store.importCompleted(listOf(imported, imported.copy(matchId = abortedId))))

        assertEquals(mapOf(1 to 1, 2 to 1), store.readStatistics(first, ALL).matchCountByRank)
        assertTrue(store.isCounted(imported.matchId))
        assertFalse(store.isCounted(abortedId))
        store.close()
    }

    /** 依規則、真人玩家人數與最近場數篩選，最近的名次在前。 */
    @Test
    fun `queries filter by rule, humans and recent matches`() = runTest {
        val store = open(newPath())
        store.importCompleted(
            matches = listOf(
                match(endedAt = 40L, rank = 4, humans = 4),
                match(endedAt = 10L, rank = 1, humans = 1),
                match(endedAt = 30L, rank = 3, humans = 2),
                match(endedAt = 20L, rank = 2, humans = 1),
                match(endedAt = 50L, rank = 1, humans = 1, rule = OTHER_RULE),
            ),
        )

        assertEquals(listOf(4, 3, 2, 1), store.readStatistics(first, ALL).recentRanks)
        assertEquals(listOf(4, 3), store.readStatistics(first, ALL.copy(humans = StatisticsHumanFilter.WITH_OTHER_PLAYERS)).recentRanks)
        assertEquals(listOf(4), store.readStatistics(first, ALL.copy(humans = StatisticsHumanFilter.HUMANS_ONLY)).recentRanks)
        val recent = store.readStatistics(first, ALL.copy(recentMatchLimit = 3))
        assertEquals(listOf(4, 3, 2), recent.recentRanks)
        assertEquals(mapOf(2 to 1, 3 to 1, 4 to 1), recent.matchCountByRank)
        assertEquals(3 * ROUNDS, recent.roundCount)
        assertEquals(listOf(OTHER_RULE, RULE), store.readPlayedRuleModuleIds(first))
        store.close()
    }

    /** 列出的最近名次有上限，合計仍包含全部對局。 */
    @Test
    fun `recent ranks are limited`() = runTest {
        val store = open(newPath())
        store.importCompleted(List(PlayerStatistics.RECENT_RANK_LIMIT + 5) { match(endedAt = it.toLong(), rank = 1, humans = 1) })

        val statistics = store.readStatistics(first, ALL)

        assertEquals(PlayerStatistics.RECENT_RANK_LIMIT + 5, statistics.matchCount)
        assertEquals(PlayerStatistics.RECENT_RANK_LIMIT, statistics.recentRanks.size)
        store.close()
    }

    /** 較新版本寫出的檔案、缺少資料表的檔案與損壞的檔案都不能開啟，內容維持原樣。 */
    @Test
    fun `unusable files are refused and left unchanged`() = runTest {
        val newer = newPath().also { open(it).close() }
        withOtherConnection(newer) { it.executeSql("UPDATE statistics_schema_version SET version = 99") }
        val incomplete = newPath().also { open(it).close() }
        withOtherConnection(incomplete) { it.executeSql("DROP TABLE statistics_player_match") }
        val damaged = newPath().also { writeFile(it, ByteArray(4096) { 1 }) }

        mapOf(newer to "newer MahjongCraft", incomplete to "statistics_player_match", damaged to "damaged").forEach { (path, problem) ->
            val content = readFile(path)
            val message = assertFailsWith<IllegalStateException> { open(path) }.message.orEmpty()
            assertTrue(message.startsWith("Statistics database $path") && problem in message, message)
            assertContentEquals(content, readFile(path))
        }
    }

    /**
     * 開啟測試的資料庫。
     *
     * @param path 檔案位置。
     * @return 已開啟的資料庫。
     */
    private suspend fun open(path: Path): SqliteMatchStatisticsStore = SqliteMatchStatisticsStore.open(
        connections = fileConnections(path.toString()),
        componentViews = emptyPersistenceRegistries().componentViews,
        log = SilentStorageLog,
    )

    /**
     * 新的暫存資料夾中的檔案位置。
     *
     * @return 尚不存在的檔案。
     */
    private fun newPath(): Path = createTestDirectory("mahjongcraft-statistics-").resolve("statistics.sqlite")

    /**
     * 兩位真人與一位 AI 開始對局。
     *
     * @param matchId 場次。
     * @return 開局的更新。
     */
    private fun started(matchId: Uuid) = MatchStatisticsUpdate(
        matchId = matchId,
        ruleModuleId = RULE,
        revision = 0,
        participants = listOf(StatisticsParticipant(first, isAi = false), StatisticsParticipant(ai, isAi = true), StatisticsParticipant(second, isAi = false)),
    )

    /**
     * 一次和牌結算。
     *
     * @param matchId 場次。
     * @param revision 決策修訂。
     * @param round 第幾局。
     * @param winner 和牌的玩家。
     * @param discarder 放銃的玩家。自摸時為 null。
     * @return 和牌的更新。
     */
    private fun won(
        matchId: Uuid,
        revision: Long,
        round: Int,
        winner: Uuid,
        discarder: Uuid? = null,
    ) = MatchStatisticsUpdate(
        matchId = matchId,
        ruleModuleId = RULE,
        revision = revision,
        win = RoundWinRecord(
            roundSerial = round,
            winnerIds = setOf(winner),
            selfDrawnWinnerIds = if (discarder == null) setOf(winner) else emptySet(),
            discarderIds = setOfNotNull(discarder),
        ),
    )

    /**
     * 第一位玩家的一次自摸和牌。
     *
     * @param matchId 場次。
     * @param revision 決策修訂。
     * @param round 第幾局。
     * @param hand 和牌的牌面。
     * @param patterns 和牌條目。
     * @return 和牌的更新。
     */
    private fun wonHand(matchId: Uuid, revision: Long, round: Int, hand: StatisticsWonHand, vararg patterns: String) = won(matchId, revision = revision, round = round, winner = first).copy(winRecords = listOf(StatisticsWinRecord(playerId = first, patternIds = patterns.toSet(), hand = hand)))

    /**
     * 一次和牌的牌面。
     *
     * @param size 和牌的大小。
     * @param points 得分。
     * @param winning 和牌張的數字。
     * @return 牌面。
     */
    private fun hand(size: Int, points: Int, winning: Int = 1) = StatisticsWonHand(
        size = size,
        points = points,
        standingTiles = listOf(TileFaceView(Tile.Numeric(Tile.Suit.Bamboo, 4))),
        winningTile = TileFaceView(Tile.Numeric(Tile.Suit.Dot, winning)),
        melds = listOf(StatisticsWonMeld(tiles = List(4) { TileFaceView(Tile.Numeric(Tile.Suit.Character, 2)) }, faceDownIndexes = setOf(0, 3))),
        detailFields = listOf(WinSettlementDetailField("test:patterns", WinSettlementDetailValue.Entries(listOf(WinSettlementDetailEntry("test:a"))))),
    )

    /**
     * 讓第一位玩家的最大和牌為 [hand]，並達成一個和牌條目。
     *
     * @param hand 和牌的牌面。
     * @return 對局數據。
     */
    private fun CompletedMatchStatistics.withWin(hand: StatisticsWonHand): CompletedMatchStatistics = copy(players = listOf(players.first().copy(patternCounts = mapOf("test:a" to 1), largestWin = hand)) + players.drop(1))

    /**
     * 列入統計項目的內容。
     *
     * @param matchId 場次。
     * @param revision 決策修訂。
     * @param contributions 列入的內容。
     * @return 列入內容的更新。
     */
    private fun contributed(matchId: Uuid, revision: Long, vararg contributions: StatisticsContribution) = MatchStatisticsUpdate(
        matchId = matchId,
        ruleModuleId = RULE,
        revision = revision,
        contributions = contributions.toList(),
    )

    /**
     * 對局中途終止。
     *
     * @param matchId 場次。
     * @param revision 決策修訂。
     * @return 終止的更新。
     */
    private fun aborted(matchId: Uuid, revision: Long) = MatchStatisticsUpdate(
        matchId = matchId,
        ruleModuleId = RULE,
        revision = revision,
        ending = MatchStatisticsEnding.Aborted,
    )

    /**
     * 對局打完，第一位玩家第一名，第二位玩家第二名。
     *
     * @param matchId 場次。
     * @param revision 決策修訂。
     * @param itemKinds 規則的統計項目。
     * @return 終局的更新。
     */
    private fun completed(matchId: Uuid, revision: Long, itemKinds: Map<String, PlayerStatisticsItemKind> = emptyMap()) = MatchStatisticsUpdate(
        matchId = matchId,
        ruleModuleId = RULE,
        revision = revision,
        ending = MatchStatisticsEnding.Completed(
            roundCount = ROUNDS,
            finalRanksByPlayerId = mapOf(first to 1, second to 2, ai to 3),
            finalScoresByPlayerId = mapOf(first to 30, second to 20, ai to 10),
            itemKinds = itemKinds,
        ),
    )

    /**
     * 打完一場對局後的對局數據。
     *
     * @param won 和牌局數。
     * @param selfDrawn 自摸局數。
     * @param dealtIn 放銃局數。
     * @param rank 名次。
     * @return 對局數據。
     */
    private fun statistics(
        won: Int = 0,
        selfDrawn: Int = 0,
        dealtIn: Int = 0,
        rank: Int,
    ) = PlayerStatistics(
        roundCount = ROUNDS,
        wonRoundCount = won,
        selfDrawnRoundCount = selfDrawn,
        dealtInRoundCount = dealtIn,
        playerCount = 3,
        matchCountByRank = mapOf(rank to 1),
        recentRanks = listOf(rank),
    )

    /**
     * 一場四人的打完對局，第一位玩家的名次為 [rank]。
     *
     * @param endedAt 結束時間。
     * @param rank 第一位玩家的名次。
     * @param humans 真人玩家人數。
     * @param rule 規則。
     * @param items 每位玩家的統計項目。
     * @return 對局數據。
     */
    private fun match(
        endedAt: Long,
        rank: Int,
        humans: Int,
        rule: String = RULE,
        items: Map<String, PlayerStatisticsItemCount> = emptyMap(),
    ): CompletedMatchStatistics {
        val otherRanks = (1..4).filterNot { it == rank }
        return CompletedMatchStatistics(
            matchId = Uuid.random(),
            ruleModuleId = rule,
            endedAtEpochMillis = endedAt,
            playerCount = 4,
            roundCount = ROUNDS,
            players = List(humans) { index ->
                PlayerMatchStatistics(
                    playerId = if (index == 0) first else Uuid.random(),
                    wonRoundCount = 1,
                    selfDrawnRoundCount = 0,
                    dealtInRoundCount = 0,
                    finalRank = if (index == 0) rank else otherRanks[index - 1],
                    finalScore = 0,
                    items = items,
                )
            },
        )
    }

    private companion object {
        /** 測試的規則。 */
        const val RULE = "test:rule"

        /** 另一種規則。 */
        const val OTHER_RULE = "test:other_rule"

        /** 以局數計算比例的項目。 */
        const val CALLED = "test:called"

        /** 和牌的平均項目。 */
        const val POINTS = "test:points"

        /** 每場的局數。 */
        const val ROUNDS = 8

        /** 沒有篩選的查詢。 */
        val ALL = PlayerStatisticsQuery(RULE)

        /** 用來計算對局數據、對帳後清除的資料表。 */
        val ACTIVE_TABLES = listOf("statistics_active_match", "statistics_active_participant", "statistics_active_win", "statistics_active_item")
    }
}
