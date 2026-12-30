package com.doublemoon1119.mahjongcraft.storage.statistics.sqlite

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOne
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.CompletedMatchStatistics
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.MatchStatisticsEnding
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.MatchStatisticsUpdate
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatistics
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemCount
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsQuery
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsVisibility
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.RoundWinRecord
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.StatisticsContribution
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.StatisticsHumanFilter
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.StatisticsParticipant
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.StatisticsWinRecord
import com.doublemoon1119.mahjongcraft.flow.server.statistics.storage.MatchStatisticsStore
import com.doublemoon1119.mahjongcraft.flow.server.statistics.storage.StatisticsPlayerRecord
import com.doublemoon1119.mahjongcraft.format.persistence.component.platform.ComponentViewPersistenceRegistry
import com.doublemoon1119.mahjongcraft.format.persistence.core.UnregisteredPersistenceTypeException
import com.doublemoon1119.mahjongcraft.format.persistence.core.persistenceJson
import com.doublemoon1119.mahjongcraft.format.persistence.game.StatisticsWinRecordPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.game.StatisticsWonHandPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.game.toDomain
import com.doublemoon1119.mahjongcraft.format.persistence.game.toPersistenceDto
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.SqliteConnections
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.SqliteDatabase
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.SqliteSchemaMigrations
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.SqliteTransaction
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.StorageLog
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.StorageLogger
import com.doublemoon1119.mahjongcraft.storage.statistics.sqlite.db.StatisticsDatabase
import kotlin.time.Duration
import kotlin.uuid.Uuid

/** 在對局數據資料庫的一次交易中執行的語句。 */
private typealias StatisticsTransaction = SqliteTransaction<StatisticsDatabase>

/**
 * 以一個 SQLite 檔案保存的對局數據。連線、交易與關閉的規則見 [SqliteDatabase]。
 *
 * 進行中的對局只記下開局的玩家、各次和牌結算與列入統計項目的內容，打完時才算成每位真人玩家一列的對局數據。這些內容保留到下次 [reconcile]，
 * 存檔比對局數據舊時才能撤回結果。
 *
 * @property sqlite 已開啟的資料庫。
 * @property componentViews 牌面特徵的保存轉換。
 * @param log 接收診斷記錄。
 */
class SqliteMatchStatisticsStore private constructor(
    private val sqlite: SqliteDatabase<StatisticsDatabase>,
    private val componentViews: ComponentViewPersistenceRegistry,
    log: StorageLog,
) : MatchStatisticsStore {
    /** 記錄無法讀取的內容。 */
    private val logger = StorageLogger(log, source = "SqliteMatchStatisticsStore")

    /** 資料庫的位置。 */
    val location: String
        get() = sqlite.location

    /** 要求關閉，見 [SqliteDatabase.close]。 */
    fun close() = sqlite.close()

    /**
     * 等這個資料庫真正關閉，見 [SqliteDatabase.awaitClosed]。
     *
     * @param timeout 最多等待的時間。
     * @return 在 [timeout] 內關閉時為 `true`；逾時或有連線沒有成功關閉時為 `false`，此時檔案可能仍被占用。
     */
    suspend fun awaitClosed(timeout: Duration): Boolean = sqlite.awaitClosed(timeout)

    override suspend fun record(update: MatchStatisticsUpdate, committedAtEpochMillis: Long): CompletedMatchStatistics? = sqlite.writeTransaction {
        val matchId = update.matchId.toString()
        update.participants?.let { insertStart(matchId, it) }
        val active = database.statisticsActiveMatchQueries.selectForMatch(matchId).awaitAsOneOrNull() ?: return@writeTransaction null
        val endedRevision = active.ended_revision
        if (endedRevision != null && endedRevision < update.revision) return@writeTransaction null
        withdrawFrom(matchId, update.revision, endedRevision)
        update.win?.let { insertWin(matchId, update.revision, it) }
        update.winRecords.forEach {
            database.statisticsActiveWinRecordQueries.insert(matchId, update.revision, it.playerId.toString(), persistenceJson.encodeToString(it.toPersistenceDto(componentViews)))
        }
        update.contributions.forEach { insertContribution(matchId, update.revision, it) }
        val ending = update.ending ?: return@writeTransaction null
        val completed = (ending as? MatchStatisticsEnding.Completed)?.let { result ->
            CompletedMatchStatistics.calculate(
                matchId = update.matchId,
                ruleModuleId = update.ruleModuleId,
                endedAtEpochMillis = committedAtEpochMillis,
                participants = readParticipants(matchId),
                wins = readWins(matchId),
                contributions = readContributions(matchId),
                winRecords = readWinRecords(matchId),
                result = result,
            )
        }?.takeIf { insertCompleted(it) }
        database.statisticsActiveMatchQueries.updateEndedRevision(update.revision, matchId)
        completed
    }

    override suspend fun reconcile(savedRevisions: Map<Uuid, Long>) = sqlite.writeTransaction {
        val saved = savedRevisions.mapKeys { it.key.toString() }
        database.statisticsActiveMatchQueries.selectAll().awaitAsList().forEach { active ->
            when (val revision = saved[active.match_id]) {
                null -> deleteActive(active.match_id)
                else -> withdrawFrom(active.match_id, revision + 1L, active.ended_revision)
            }
        }
    }

    override suspend fun importCompleted(matches: List<CompletedMatchStatistics>): Int = sqlite.writeTransaction {
        matches.count { match ->
            database.statisticsActiveMatchQueries.selectForMatch(match.matchId.toString()).awaitAsOneOrNull() == null && insertCompleted(match)
        }
    }

    override suspend fun isCounted(matchId: Uuid): Boolean = sqlite.transaction { database.statisticsPlayerMatchQueries.hasMatch(matchId.toString()).awaitAsOne() }

    override suspend fun readStatistics(playerId: Uuid, query: PlayerStatisticsQuery): PlayerStatistics = sqlite.transaction {
        val minimumHumans = if (query.humans == StatisticsHumanFilter.WITH_OTHER_PLAYERS) 2L else 1L
        val humansOnly = if (query.humans == StatisticsHumanFilter.HUMANS_ONLY) 1L else 0L
        val matchLimit = query.recentMatchLimit ?: Int.MAX_VALUE
        val totals = database.statisticsPlayerMatchQueries.totalsByRank(
            playerId = playerId.toString(),
            ruleModuleId = query.ruleModuleId,
            minimumHumans = minimumHumans,
            humansOnly = humansOnly,
            matchLimit = matchLimit.toLong(),
        ).awaitAsList()
        val recentRanks = database.statisticsPlayerMatchQueries.recentRanks(
            playerId = playerId.toString(),
            ruleModuleId = query.ruleModuleId,
            minimumHumans = minimumHumans,
            humansOnly = humansOnly,
            matchLimit = minOf(matchLimit, PlayerStatistics.RECENT_RANK_LIMIT).toLong(),
        ).awaitAsList()
        val items = database.statisticsPlayerMatchItemQueries.totals(
            playerId = playerId.toString(),
            ruleModuleId = query.ruleModuleId,
            minimumHumans = minimumHumans,
            humansOnly = humansOnly,
            matchLimit = matchLimit.toLong(),
        ).awaitAsList()
        val patterns = database.statisticsPlayerMatchPatternQueries.totals(
            playerId = playerId.toString(),
            ruleModuleId = query.ruleModuleId,
            minimumHumans = minimumHumans,
            humansOnly = humansOnly,
            matchLimit = matchLimit.toLong(),
        ).awaitAsList()
        val largestWin = database.statisticsPlayerMatchWinQueries.largest(
            playerId = playerId.toString(),
            ruleModuleId = query.ruleModuleId,
            minimumHumans = minimumHumans,
            humansOnly = humansOnly,
            matchLimit = minOf(matchLimit, PlayerStatistics.RECENT_RANK_LIMIT).toLong(),
        ).awaitAsOneOrNull()
        PlayerStatistics(
            roundCount = totals.sumOf { it.round_count }.toInt(),
            wonRoundCount = totals.sumOf { it.won_round_count }.toInt(),
            selfDrawnRoundCount = totals.sumOf { it.self_drawn_round_count }.toInt(),
            dealtInRoundCount = totals.sumOf { it.dealt_in_round_count }.toInt(),
            playerCount = totals.maxOfOrNull { it.player_count }?.toInt() ?: 0,
            matchCountByRank = totals.associate { it.final_rank.toInt() to it.match_count.toInt() },
            recentRanks = recentRanks.map { it.toInt() },
            items = items.associate { it.item_id to PlayerStatisticsItemCount(total = it.total, base = it.base) },
            patternCounts = patterns.associate { it.pattern_id to it.win_count.toInt() },
            recentLargestWin = largestWin?.let { hand -> decode("the largest win of $playerId") { persistenceJson.decodeFromString<StatisticsWonHandPersistenceDto>(hand).toDomain(componentViews) } },
        )
    }

    override suspend fun readPlayedRuleModuleIds(playerId: Uuid): List<String> = sqlite.transaction {
        database.statisticsPlayerMatchQueries.playedRuleModuleIds(playerId.toString()).awaitAsList()
    }

    override suspend fun discard(matchId: Uuid) = sqlite.writeTransaction { deleteActive(matchId.toString()) }

    override suspend fun readPlayers(playerIds: Set<Uuid>): Map<Uuid, StatisticsPlayerRecord> {
        require(playerIds.size <= MatchStatisticsStore.MAX_PLAYER_RECORDS) { "At most ${MatchStatisticsStore.MAX_PLAYER_RECORDS} players can be read at once" }
        return sqlite.transaction {
            val ids = playerIds.map { it.toString() }
            val settings = database.statisticsPlayerQueries.selectForPlayers(ids).awaitAsList().associate { it.player_id to it.is_public }
            val withMatches = database.statisticsPlayerMatchQueries.playersWithMatches(ids).awaitAsList().toSet()
            playerIds.associateWith { playerId ->
                val id = playerId.toString()
                StatisticsPlayerRecord(
                    visibility = settings[id]?.toVisibility(),
                    hasMatches = id in withMatches,
                )
            }
        }
    }

    override suspend fun readPlayersWithMatches(): Map<Uuid, PlayerStatisticsVisibility?> = sqlite.transaction {
        database.statisticsPlayerMatchQueries.allPlayersWithMatches().awaitAsList().associate { Uuid.parse(it.player_id) to it.is_public?.toVisibility() }
    }

    override suspend fun writeVisibility(playerId: Uuid, visibility: PlayerStatisticsVisibility) = sqlite.writeTransaction {
        database.statisticsPlayerQueries.upsert(playerId.toString(), (visibility == PlayerStatisticsVisibility.PUBLIC).toLong())
        Unit
    }

    override suspend fun readPinnedBadgeIds(playerId: Uuid): List<String> = sqlite.transaction {
        database.statisticsPinnedBadgeQueries.selectForPlayer(playerId.toString()).awaitAsList()
    }

    override suspend fun writePinnedBadgeIds(playerId: Uuid, badgeIds: List<String>) {
        require(badgeIds.size == badgeIds.toSet().size) { "Pinned badges must not repeat" }
        sqlite.writeTransaction {
            database.statisticsPinnedBadgeQueries.deleteForPlayer(playerId.toString())
            badgeIds.forEachIndexed { index, badgeId -> database.statisticsPinnedBadgeQueries.insert(playerId.toString(), index.toLong(), badgeId) }
        }
    }

    /**
     * 記下一場開始的對局，取代同一場先前的全部內容。
     *
     * @param matchId 場次 ID。
     * @param participants 開局時的全部玩家。
     */
    private suspend fun StatisticsTransaction.insertStart(matchId: String, participants: List<StatisticsParticipant>) {
        deleteActive(matchId)
        deleteCompleted(matchId)
        database.statisticsActiveMatchQueries.insert(matchId)
        participants.forEach { database.statisticsActiveParticipantQueries.insert(matchId, it.playerId.toString(), it.isAi.toLong()) }
    }

    /**
     * 記下一次和牌結算。
     *
     * @param matchId 場次 ID。
     * @param revision 結算交易的決策修訂。
     * @param win 和牌結算。
     */
    private suspend fun StatisticsTransaction.insertWin(matchId: String, revision: Long, win: RoundWinRecord) {
        (win.winnerIds + win.discarderIds).forEach { playerId ->
            database.statisticsActiveWinQueries.insert(
                match_id = matchId,
                revision = revision,
                player_id = playerId.toString(),
                round_serial = win.roundSerial.toLong(),
                won = (playerId in win.winnerIds).toLong(),
                self_drawn = (playerId in win.selfDrawnWinnerIds).toLong(),
                dealt_in = (playerId in win.discarderIds).toLong(),
            )
        }
    }

    /**
     * 記下列入統計項目的內容。
     *
     * @param matchId 場次 ID。
     * @param revision 交易的決策修訂。
     * @param contribution 列入的內容。
     */
    private suspend fun StatisticsTransaction.insertContribution(matchId: String, revision: Long, contribution: StatisticsContribution) {
        database.statisticsActiveItemQueries.insert(
            match_id = matchId,
            revision = revision,
            player_id = contribution.playerId.toString(),
            item_id = contribution.itemId,
            round_serial = contribution.roundSerial.toLong(),
            amount = contribution.amount.toLong(),
        )
    }

    /**
     * 讀出一場對局列入統計項目的內容。
     *
     * @param matchId 場次 ID。
     * @return 依發生順序排列的內容。
     */
    private suspend fun StatisticsTransaction.readContributions(matchId: String): List<StatisticsContribution> = database.statisticsActiveItemQueries.selectForMatch(matchId)
        .awaitAsList()
        .map { StatisticsContribution(playerId = Uuid.parse(it.player_id), itemId = it.item_id, roundSerial = it.round_serial.toInt(), amount = it.amount.toInt()) }

    /**
     * 讀出一場對局中各次和牌的內容。無法還原的內容略過，例如登記牌面特徵的擴充已經移除。
     *
     * @param matchId 場次 ID。
     * @return 依發生順序排列的和牌內容。
     */
    private suspend fun StatisticsTransaction.readWinRecords(matchId: String): List<StatisticsWinRecord> = database.statisticsActiveWinRecordQueries.selectForMatch(matchId)
        .awaitAsList()
        .mapNotNull { row ->
            decode("a win of match $matchId") { persistenceJson.decodeFromString<StatisticsWinRecordPersistenceDto>(row.record).toDomain(Uuid.parse(row.player_id), componentViews) }
        }

    /**
     * 還原保存的和牌。無法還原時記錄原因，其他數據照常使用。
     *
     * @param T 還原的內容。
     * @param what 診斷用的內容名稱。
     * @param read 還原的方式。
     * @return 還原的內容。無法還原時為 null。
     */
    private inline fun <T : Any> decode(what: String, read: () -> T): T? {
        val failure = try {
            return read()
        } catch (invalid: IllegalArgumentException) {
            invalid
        } catch (unregistered: UnregisteredPersistenceTypeException) {
            unregistered
        }
        logger.warn("Statistics database $location cannot read $what", failure)
        return null
    }

    /**
     * 讀出一場對局開局時的玩家。
     *
     * @param matchId 場次 ID。
     * @return 全部玩家。
     */
    private suspend fun StatisticsTransaction.readParticipants(matchId: String): List<StatisticsParticipant> = database.statisticsActiveParticipantQueries.selectForMatch(matchId)
        .awaitAsList()
        .map { StatisticsParticipant(playerId = Uuid.parse(it.player_id), isAi = it.is_ai != 0L) }

    /**
     * 讀出一場對局的和牌結算。
     *
     * @param matchId 場次 ID。
     * @return 依發生順序排列的和牌結算。
     */
    private suspend fun StatisticsTransaction.readWins(matchId: String): List<RoundWinRecord> = database.statisticsActiveWinQueries.selectForMatch(matchId)
        .awaitAsList()
        .groupBy { it.revision }
        .values
        .map { rows ->
            RoundWinRecord(
                roundSerial = rows.first().round_serial.toInt(),
                winnerIds = rows.filter { it.won != 0L }.mapTo(mutableSetOf()) { Uuid.parse(it.player_id) },
                selfDrawnWinnerIds = rows.filter { it.self_drawn != 0L }.mapTo(mutableSetOf()) { Uuid.parse(it.player_id) },
                discarderIds = rows.filter { it.dealt_in != 0L }.mapTo(mutableSetOf()) { Uuid.parse(it.player_id) },
            )
        }

    /**
     * 加入一場打完的對局。已經列入時不改變。
     *
     * @param match 對局數據。
     * @return 是否加入了至少一位玩家的對局數據。
     */
    private suspend fun StatisticsTransaction.insertCompleted(match: CompletedMatchStatistics): Boolean {
        val matchId = match.matchId.toString()
        if (match.players.isEmpty() || database.statisticsPlayerMatchQueries.hasMatch(matchId).awaitAsOne()) return false
        match.players.forEach { player ->
            database.statisticsPlayerMatchQueries.insert(
                player_id = player.playerId.toString(),
                match_id = matchId,
                rule_module_id = match.ruleModuleId,
                ended_at_epoch_millis = match.endedAtEpochMillis,
                player_count = match.playerCount.toLong(),
                human_count = match.players.size.toLong(),
                round_count = match.roundCount.toLong(),
                won_round_count = player.wonRoundCount.toLong(),
                self_drawn_round_count = player.selfDrawnRoundCount.toLong(),
                dealt_in_round_count = player.dealtInRoundCount.toLong(),
                final_rank = player.finalRank.toLong(),
                final_score = player.finalScore.toLong(),
            )
            player.items.forEach { (itemId, count) -> database.statisticsPlayerMatchItemQueries.insert(player.playerId.toString(), matchId, itemId, count.total, count.base) }
            player.patternCounts.forEach { (patternId, count) -> database.statisticsPlayerMatchPatternQueries.insert(player.playerId.toString(), matchId, patternId, count.toLong()) }
            player.largestWin?.let { hand ->
                database.statisticsPlayerMatchWinQueries.insert(
                    player_id = player.playerId.toString(),
                    match_id = matchId,
                    size = hand.size.toLong(),
                    hand = persistenceJson.encodeToString(hand.toPersistenceDto(componentViews)),
                )
            }
        }
        return true
    }

    /**
     * 撤回一場對局中修訂不小於 [revision] 的內容。結束也在撤回範圍內時，對局回到進行中，已經列入的對局數據一併刪除。
     *
     * @param matchId 場次 ID。
     * @param revision 最早要撤回的決策修訂。
     * @param endedRevision 已經記下的結束交易的決策修訂。還沒結束時為 null。
     */
    private suspend fun StatisticsTransaction.withdrawFrom(matchId: String, revision: Long, endedRevision: Long?) {
        database.statisticsActiveWinQueries.deleteFromRevision(matchId, revision)
        database.statisticsActiveItemQueries.deleteFromRevision(matchId, revision)
        database.statisticsActiveWinRecordQueries.deleteFromRevision(matchId, revision)
        if (endedRevision == null || endedRevision < revision) return
        deleteCompleted(matchId)
        database.statisticsActiveMatchQueries.updateEndedRevision(null, matchId)
    }

    /**
     * 刪除一場對局已經列入的對局數據。
     *
     * @param matchId 場次 ID。
     */
    private suspend fun StatisticsTransaction.deleteCompleted(matchId: String) {
        database.statisticsPlayerMatchQueries.deleteForMatch(matchId)
        database.statisticsPlayerMatchItemQueries.deleteForMatch(matchId)
        database.statisticsPlayerMatchPatternQueries.deleteForMatch(matchId)
        database.statisticsPlayerMatchWinQueries.deleteForMatch(matchId)
    }

    /**
     * 刪除一場對局用來計算對局數據的內容。已經列入的對局數據不受影響。
     *
     * @param matchId 場次 ID。
     */
    private suspend fun StatisticsTransaction.deleteActive(matchId: String) {
        database.statisticsActiveWinQueries.deleteForMatch(matchId)
        database.statisticsActiveItemQueries.deleteForMatch(matchId)
        database.statisticsActiveWinRecordQueries.deleteForMatch(matchId)
        database.statisticsActiveParticipantQueries.deleteForMatch(matchId)
        database.statisticsActiveMatchQueries.deleteForMatch(matchId)
    }

    /** 開啟對局數據資料庫。 */
    companion object {
        /** 此 SQLite schema 的版本，與歷史資料庫的版本分開。 */
        const val SCHEMA_VERSION: Int = 1

        /**
         * 開啟既有的對局數據資料庫，或在資料庫不存在時建立目前版本的新資料庫，見 [SqliteDatabase.open]。
         *
         * @param connections 資料庫的連線來源。
         * @param componentViews 牌面特徵的保存轉換。
         * @param log 接收診斷記錄。
         * @return 已驗證並準備交易的資料庫。
         * @throws IllegalStateException 資料庫無法使用時。訊息含資料庫位置與處理方式，原因保留原始例外。
         */
        suspend fun open(connections: SqliteConnections, componentViews: ComponentViewPersistenceRegistry, log: StorageLog): SqliteMatchStatisticsStore = open(connections, componentViews, log, statisticsSchemaMigrations)

        /**
         * 以指定的升級鏈開啟資料庫，其餘行為同 [open]。
         *
         * @param connections 資料庫的連線來源。
         * @param componentViews 牌面特徵的保存轉換。
         * @param log 接收診斷記錄。
         * @param migrations 資料庫結構的升級鏈；新建的資料庫記錄它的目前版本。
         * @return 已驗證並準備交易的資料庫。
         */
        internal suspend fun open(
            connections: SqliteConnections,
            componentViews: ComponentViewPersistenceRegistry,
            log: StorageLog,
            migrations: SqliteSchemaMigrations,
        ): SqliteMatchStatisticsStore = SqliteMatchStatisticsStore(
            sqlite = SqliteDatabase.open(connections = connections, schema = statisticsSchema(migrations), log = log),
            componentViews = componentViews,
            log = log,
        )
    }
}

/** SQLite 沒有布林型別，以 1 與 0 表示。 */
private fun Boolean.toLong(): Long = if (this) 1L else 0L

/** 讀回 statistics_player 的 is_public 欄位。 */
private fun Long.toVisibility(): PlayerStatisticsVisibility = if (this != 0L) PlayerStatisticsVisibility.PUBLIC else PlayerStatisticsVisibility.ONLY_SELF
