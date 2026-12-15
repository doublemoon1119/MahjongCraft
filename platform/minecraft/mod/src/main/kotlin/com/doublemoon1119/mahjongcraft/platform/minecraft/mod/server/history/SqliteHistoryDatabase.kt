package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history

import com.doublemoon1119.mahjongcraft.flow.api.extension.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryPruningConfirmation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.exposed.v1.core.ColumnType
import org.jetbrains.exposed.v1.core.DatabaseConfig
import org.jetbrains.exposed.v1.core.IntegerColumnType
import org.jetbrains.exposed.v1.core.LongColumnType
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.VarCharColumnType
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.count
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.isNotNull
import org.jetbrains.exposed.v1.core.max
import org.jetbrains.exposed.v1.core.min
import org.jetbrains.exposed.v1.core.statements.StatementType
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.SchemaUtils
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.insertIgnore
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import org.sqlite.SQLiteConfig
import org.sqlite.SQLiteDataSource
import org.sqlite.SQLiteOpenMode
import java.io.IOException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.sql.ResultSet
import java.sql.SQLException
import java.sql.Statement
import javax.sql.DataSource
import kotlin.time.Duration

/**
 * 一筆尚未封存的權威歷史事件。
 *
 * @property matchId 整場對局的穩定識別碼。
 * @property sequence 該場內由權威 store 指派的單調序號。
 * @property roundNumber 事件發生時的局數。
 * @property occurredAtEpochMillis 事件的 UTC 毫秒時間戳。不決定事件順序。
 * @property payloadVersion 原始事件 DTO 的格式版本。
 * @property payload 原始事件的版本化 JSON。只保存在伺服器側。
 */
data class PendingHistoryRecord(
    val matchId: String,
    val sequence: Long,
    val roundNumber: Int,
    val occurredAtEpochMillis: Long,
    val payloadVersion: Int,
    val payload: String,
)

/**
 * 一場待寫事件的序號彙總，不包含 payload。
 *
 * @property count 事件數。
 * @property first 最小序號。
 * @property last 最大序號。
 */
internal data class PendingSequenceSummary(val count: Long, val first: Long, val last: Long) {
    /** 序號是否正好是從 1 起連續的 1..[last]。 */
    val contiguousFromStart: Boolean get() = first == 1L && count == last
}

/**
 * 封存時由完整權威事件建立、與 Replay 一起提交的對局摘要。
 *
 * @property matchId 對局 ID。
 * @property tableId 牌桌 ID。
 * @property ruleId 開局規則模組 ID。
 * @property dimensionId 可證實的牌桌維度。位置登記已不存在時為 null。
 * @property startedAtEpochMillis 開局時間。
 * @property endedAtEpochMillis 終局時間。
 * @property participants 開局座位、玩家 ID 與 AI 策略 key。
 * @property rounds 各局起訖時間。
 * @property replayPayload 已完成並驗證的精簡 Replay JSON。
 * @property participantResults 可取得的最終分數與名次。無法取得時保持空集合。
 */
internal data class HistoryArchiveRecord(
    val matchId: String,
    val tableId: String,
    val ruleId: String,
    val dimensionId: String?,
    val startedAtEpochMillis: Long,
    val endedAtEpochMillis: Long,
    val participants: List<HistoryParticipantRecord>,
    val rounds: List<HistoryRoundRecord>,
    val replayPayload: String,
    val participantResults: List<HistoryParticipantResultRecord> = emptyList(),
)

/**
 * 單一參與者的封存結果投影。
 *
 * @property seatIndex 參與者的開局座位。
 * @property finalScore 最終分數。規則未提供時為 null。
 * @property finalRank 最終名次。無法依規則比較時為 null。
 */
internal data class HistoryParticipantResultRecord(
    val seatIndex: Int,
    val finalScore: Int?,
    val finalRank: Int?,
)

/**
 * 對局開始時的參與者摘要。
 *
 * @property seatIndex 開局座位。
 * @property playerId 玩家 ID。
 * @property aiStrategyId AI 策略 key。真人玩家為 null。
 * @property characterAppearance 當場固定的角色保存描述。沒有角色時為 null。
 */
internal data class HistoryParticipantRecord(
    val seatIndex: Int,
    val playerId: String,
    val aiStrategyId: String?,
    val characterAppearance: String? = null,
)

/**
 * 每局的起訖時間摘要。
 *
 * @property roundNumber 整場實際開局的連續序號，從 1 開始。連莊亦各占一個序號，不等同規則局號。
 * @property startedAtEpochMillis 開局時間。
 * @property endedAtEpochMillis 結束時間。未正常結束時為 null。
 */
internal data class HistoryRoundRecord(val roundNumber: Int, val startedAtEpochMillis: Long, val endedAtEpochMillis: Long?)

/** 受大小限制的 Replay 讀取結果。 */
internal sealed interface HistoryReplayPayloadRead {
    /** 查無已完成 Replay。 */
    data object Missing : HistoryReplayPayloadRead

    /** Replay 的存放大小或解壓後大小超過允許上限。 */
    data object TooLarge : HistoryReplayPayloadRead

    /**
     * 存放內容無法還原成文字：不是完整的 gzip 資料、CRC 不符，或解壓後不是有效 UTF-8。
     *
     * @property cause 還原失敗的原因，只供診斷記錄。
     */
    data class Unreadable(val cause: Exception) : HistoryReplayPayloadRead

    /**
     * 已解壓且尚未解析的 Replay JSON。
     *
     * @property payload 通過大小限制的 Replay JSON 文字。
     */
    data class Found(val payload: String) : HistoryReplayPayloadRead
}

/**
 * 權威狀態移除對局時寫入的終端摘要，不以載入時缺少對局推測中止。
 *
 * @property matchId 已結束對局的穩定識別碼。
 * @property tableId 原本所屬牌桌的識別碼。
 * @property endedAtEpochMillis 權威移除交易的 UTC 毫秒時間。
 * @property completed 移除時整場是否已正常結束。不單獨證明 Replay 完整。
 */
internal data class HistoryTerminalRecord(
    val matchId: String,
    val tableId: String,
    val endedAtEpochMillis: Long,
    val completed: Boolean,
)

/**
 * 單一伺服器存檔的 SQLite 歷史資料庫邊界。
 *
 * - 此 adapter 的操作會同步進行 JDBC I/O。呼叫端必須在專用 I/O dispatcher 執行。
 * - 每筆操作自行取得並關閉連線，資料庫物件不持有長期連線或檔案鎖。
 * - 連線一律由 SQLite 自己的 [DataSource] 建立，不經 JDBC 的 driver 查找，因為有的載入器把 mod 的函式庫放在 JDBC 查找不到的位置。
 * - 開啟時 Exposed 會在程序層登記這個資料庫；不再使用時必須呼叫 [close] 解除，否則每次開啟都在程序中留下一份參照。
 * - 每一次交易與直接連線都先取得使用權；[close] 之後不再給出新的使用權，等正在使用的操作全部結束才解除登記，
 *   不會在交易進行中解除。
 *
 * @property path 資料庫檔案的固定位置。
 * @property database 執行交易的 Exposed 連線設定。
 * @property dataSource 建立資料庫連線的來源。
 * @property measurementDataSource 量測檔案大小時使用的連線來源，只開啟既有資料庫，不建立新檔。
 */
internal class SqliteHistoryDatabase private constructor(
    val path: Path,
    private val database: Database,
    private val dataSource: DataSource,
    private val measurementDataSource: DataSource,
) {
    /** 記錄無法還原的 Replay 等讀取診斷的 logger。 */
    private val logger = mahjongCraftLogger(SqliteHistoryDatabase::class)

    /** 保護使用權計數與關閉狀態。 */
    private val lease = Any()

    /** 目前持有使用權的操作數。只在持有 [lease] 時讀寫。 */
    private var users = 0

    /** 是否已經要求關閉。只在持有 [lease] 時讀寫。 */
    private var closing = false

    /** 是否已經解除 Exposed 的登記。只在持有 [lease] 時讀寫。 */
    private var unregistered = false

    /** 最後一個使用權歸還、解除登記成功時完成；解除登記失敗時以那個例外完成。 */
    private val closedSignal = CompletableDeferred<Unit>()

    /**
     * 要求關閉：之後新的使用權請求拋出 [IllegalStateException]；已取得使用權的操作全部結束後，解除這個資料庫在 Exposed
     * 程序層的登記，不動其他資料庫的登記與全域預設。只解除一次，可從任何執行緒呼叫。
     */
    fun close() = synchronized(lease) {
        closing = true
        if (users == 0) unregister()
    }

    /**
     * 在使用權內執行一次交易。
     *
     * @param T 結果型別。
     * @param statement 交易內容。
     * @return 交易結果。
     */
    private fun <T> leasedTransaction(statement: JdbcTransaction.() -> T): T = withLease { transaction(database) { statement() } }

    /**
     * 取得使用權後執行 [action]，結束時歸還；歸還最後一個使用權時若已要求關閉，就解除登記。
     *
     * @param T 結果型別。
     * @param action 使用資料庫的操作。
     * @return [action] 的結果。
     * @throws IllegalStateException 已經要求關閉時拋出。
     */
    private inline fun <T> withLease(action: () -> T): T {
        synchronized(lease) {
            check(!closing) { "History database $path is closed" }
            users++
        }
        try {
            return action()
        } finally {
            synchronized(lease) {
                users--
                if (closing && users == 0) unregister()
            }
        }
    }

    /** 解除 Exposed 的登記一次。呼叫端持有 [lease]。 */
    private fun unregister() {
        if (unregistered) return
        unregistered = true
        try {
            TransactionManager.closeAndUnregister(database)
        } catch (failure: Throwable) {
            closedSignal.completeExceptionally(failure)
            throw failure
        }
        closedSignal.complete(Unit)
    }

    /**
     * 等這個資料庫真正關閉：已要求關閉、最後一個使用者已歸還使用權，而且解除登記成功。[close] 只提出要求，仍有使用者時會先返回。
     *
     * @param timeout 最多等待的時間。
     * @return 在 [timeout] 內解除登記成功時為 `true`；逾時或解除登記發生非取消的失敗時為 `false`。取消向呼叫端傳遞。
     */
    suspend fun awaitClosed(timeout: Duration): Boolean = try {
        withTimeoutOrNull(timeout) { closedSignal.await() } != null
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Throwable) {
        false
    }

    /**
     * 同鍵、同內容重送視為成功。同鍵、不同內容拒絕且不覆寫原事件。
     *
     * @param record 待寫入的歷史事件。
     */
    fun appendPending(record: PendingHistoryRecord) = appendPendingBatch(listOf(record))

    /**
     * 同一批事件在單一 SQLite 交易內處理。已清理場次的事件直接略過；其餘事件與既有同鍵事件內容不同時，整批回滾。
     *
     * @param records 待寫入的歷史事件批次。
     */
    fun appendPendingBatch(records: List<PendingHistoryRecord>) {
        records.forEach { record ->
            require(record.matchId.isNotBlank()) { "History match ID must not be blank" }
            require(record.sequence > 0L) { "History event sequence must be positive" }
            require(record.payloadVersion > 0) { "History payload version must be positive" }
        }
        if (records.isEmpty()) return
        leasedTransaction {
            records.forEach { record -> appendPendingInTransaction(record) }
        }
    }

    /**
     * 在呼叫端的 SQLite 交易中插入或核對單筆事件。
     *
     * @param record 待寫入的歷史事件。
     */
    private fun appendPendingInTransaction(record: PendingHistoryRecord) {
        if (isTombstoned(record.matchId)) return
        HistoryPendingEventTable.insertIgnore {
            it[matchId] = record.matchId
            it[sequence] = record.sequence
            it[roundNumber] = record.roundNumber
            it[occurredAtEpochMillis] = record.occurredAtEpochMillis
            it[payloadVersion] = record.payloadVersion
            it[payload] = record.payload
        }
        val existing = HistoryPendingEventTable.selectAll().where {
            (HistoryPendingEventTable.matchId eq record.matchId) and
                (HistoryPendingEventTable.sequence eq record.sequence)
        }.single()
        check(
            existing[HistoryPendingEventTable.roundNumber] == record.roundNumber &&
                existing[HistoryPendingEventTable.occurredAtEpochMillis] == record.occurredAtEpochMillis &&
                existing[HistoryPendingEventTable.payloadVersion] == record.payloadVersion &&
                existing[HistoryPendingEventTable.payload] == record.payload,
        ) { "History event identity conflicts with existing content" }
    }

    /**
     * 每場待寫事件的序號彙總。只讀主鍵，不讀取 payload。
     *
     * @return 以場次 ID 索引的彙總。
     */
    fun readPendingSequenceSummaries(): Map<String, PendingSequenceSummary> = leasedTransaction {
        val count = HistoryPendingEventTable.sequence.count()
        val first = HistoryPendingEventTable.sequence.min()
        val last = HistoryPendingEventTable.sequence.max()
        HistoryPendingEventTable.select(HistoryPendingEventTable.matchId, count, first, last)
            .groupBy(HistoryPendingEventTable.matchId)
            .associate { row ->
                row[HistoryPendingEventTable.matchId] to PendingSequenceSummary(
                    count = row[count],
                    first = checkNotNull(row[first]) { "Pending history group has no first sequence" },
                    last = checkNotNull(row[last]) { "Pending history group has no last sequence" },
                )
            }
    }

    /**
     * 一場待寫事件的序號，依序排列。只讀主鍵，不讀取 payload。
     *
     * @param matchId 場次 ID。
     * @return 由小到大的序號。
     */
    fun readPendingSequences(matchId: String): List<Long> = leasedTransaction {
        HistoryPendingEventTable.select(HistoryPendingEventTable.sequence)
            .where { HistoryPendingEventTable.matchId eq matchId }
            .orderBy(HistoryPendingEventTable.sequence)
            .map { it[HistoryPendingEventTable.sequence] }
    }

    /**
     * 一場序號大於 [afterSequence] 的待寫事件，依序排列。
     *
     * @param matchId 場次 ID。
     * @param afterSequence 只讀取大於這個序號的事件。
     * @return 由小到大的事件。
     */
    fun readPendingAfter(matchId: String, afterSequence: Long): List<PendingHistoryRecord> = leasedTransaction {
        HistoryPendingEventTable.selectAll()
            .where { (HistoryPendingEventTable.matchId eq matchId) and (HistoryPendingEventTable.sequence greater afterSequence) }
            .orderBy(HistoryPendingEventTable.sequence)
            .map { it.toPendingRecord() }
    }

    /**
     * 一場指定序號的待寫事件，依序排列。資料庫沒有的序號不出現在結果中。
     *
     * @param matchId 場次 ID。
     * @param sequences 要讀取的序號。
     * @return 由小到大的事件。
     */
    fun readPendingAt(matchId: String, sequences: Collection<Long>): List<PendingHistoryRecord> = leasedTransaction {
        if (sequences.isEmpty()) return@leasedTransaction emptyList()
        HistoryPendingEventTable.selectAll()
            .where { (HistoryPendingEventTable.matchId eq matchId) and (HistoryPendingEventTable.sequence inList sequences) }
            .orderBy(HistoryPendingEventTable.sequence)
            .map { it.toPendingRecord() }
    }

    /**
     * 已記錄終局時間的場次 ID，不讀取其他欄位。
     *
     * @return 場次 ID。
     */
    fun readTerminalIds(): Set<String> = leasedTransaction {
        HistoryTerminalTable.select(HistoryTerminalTable.matchId).mapTo(mutableSetOf()) { it[HistoryTerminalTable.matchId] }
    }

    /**
     * 讀取指定場次已保存的終點。
     *
     * @param matchIds 場次 ID。
     * @return 依場次 ID 分組的終點；沒有終點的場次不在結果中。
     */
    fun readTerminals(matchIds: Collection<String>): Map<String, List<HistoryTerminalRecord>> {
        if (matchIds.isEmpty()) return emptyMap()
        return leasedTransaction {
            HistoryTerminalTable.selectAll().where { HistoryTerminalTable.matchId inList matchIds }
                .map { row ->
                    HistoryTerminalRecord(
                        matchId = row[HistoryTerminalTable.matchId],
                        tableId = row[HistoryTerminalTable.tableId],
                        endedAtEpochMillis = row[HistoryTerminalTable.endedAtEpochMillis],
                        completed = row[HistoryTerminalTable.completed],
                    )
                }
                .groupBy { it.matchId }
        }
    }

    /**
     * 按權威序號讀取指定場次的原始暫存事件。
     *
     * @param matchId 對局穩定識別碼。
     * @return 依事件序號排序的暫存事件。
     */
    fun readPending(matchId: String): List<PendingHistoryRecord> = leasedTransaction {
        HistoryPendingEventTable.selectAll().where { HistoryPendingEventTable.matchId eq matchId }
            .orderBy(HistoryPendingEventTable.sequence)
            .map { it.toPendingRecord() }
    }

    /**
     * 讀取所有未封存事件，供啟動時與權威 outbox 對帳。
     *
     * @return 依場次及序號排序的待寫事件。
     */
    fun readAllPending(): List<PendingHistoryRecord> = leasedTransaction {
        HistoryPendingEventTable.selectAll()
            .orderBy(HistoryPendingEventTable.matchId to SortOrder.ASC, HistoryPendingEventTable.sequence to SortOrder.ASC)
            .map { it.toPendingRecord() }
    }

    /**
     * 讀取已確認缺口，不以無內容事件填補。
     *
     * @return 對局 ID 與最早缺少序號的對照。
     */
    fun readGaps(): Map<String, Long> = leasedTransaction {
        HistoryGapTable.selectAll().associate { it[HistoryGapTable.matchId] to it[HistoryGapTable.firstMissingSequence] }
    }

    /**
     * 保留每場最早缺口。重複對帳不會將缺口推後。
     *
     * @param gaps 對局 ID 與最早缺失序號的對照。
     */
    fun recordGaps(gaps: Map<String, Long>) {
        if (gaps.isEmpty()) return
        leasedTransaction {
            gaps.forEach { (matchId, sequence) ->
                if (isTombstoned(matchId)) return@forEach
                require(sequence > 0L) { "Missing history sequence must be positive" }
                HistoryGapTable.insertIgnore {
                    it[HistoryGapTable.matchId] = matchId
                    it[firstMissingSequence] = sequence
                }
                val existing = HistoryGapTable.selectAll().where { HistoryGapTable.matchId eq matchId }
                    .single()[HistoryGapTable.firstMissingSequence]
                HistoryGapTable.update({ HistoryGapTable.matchId eq matchId }) {
                    it[firstMissingSequence] = minOf(existing, sequence)
                }
            }
        }
    }

    /**
     * 保存設定停止診斷。相同原因重送視為成功，不覆寫不同原因。
     *
     * @param stops 對局 UUID 字串與穩定停止原因的對照。
     */
    fun recordRecordingStops(stops: Map<String, String>) {
        if (stops.isEmpty()) return
        leasedTransaction {
            stops.forEach { (matchId, reason) ->
                if (isTombstoned(matchId)) return@forEach
                require(matchId.isNotBlank()) { "History match ID must not be blank" }
                require(reason.isNotBlank()) { "History recording stop reason must not be blank" }
                HistoryRecordingStopTable.insertIgnore {
                    it[HistoryRecordingStopTable.matchId] = matchId
                    it[HistoryRecordingStopTable.reason] = reason
                }
                val existing = HistoryRecordingStopTable.selectAll()
                    .where { HistoryRecordingStopTable.matchId eq matchId }
                    .single()[HistoryRecordingStopTable.reason]
                check(existing == reason) { "History recording stop reason conflicts with existing content" }
            }
        }
    }

    /**
     * 讀取設定停止診斷，供完整封存防護及記錄狀態確認。
     *
     * @return 對局 UUID 字串與穩定停止原因的對照。
     */
    fun readRecordingStops(): Map<String, String> = leasedTransaction {
        HistoryRecordingStopTable.selectAll().associate {
            it[HistoryRecordingStopTable.matchId] to it[HistoryRecordingStopTable.reason]
        }
    }

    /**
     * 已封存場次 ID。用於略過其原始事件的缺口推導。
     *
     * @return 已有 Replay 的對局 ID 集合。
     */
    fun readReplayIds(): Set<String> = leasedTransaction {
        HistoryReplayTable.select(HistoryReplayTable.matchId).mapTo(mutableSetOf()) { it[HistoryReplayTable.matchId] }
    }

    /**
     * 讀取並解壓單場 Replay。先在資料庫端檢查存放大小，不把超大內容載入 Kotlin 記憶體，解壓在交易結束後進行。
     *
     * - 上限指解壓後的 UTF-8 位元組數。gzip 存放大小不會明顯大於原文，存放大小超過同一上限時直接視為過大。
     * - 無法還原的內容（例如以未壓縮文字存下的牌譜）只讓該場 Replay 無法讀取並記錄警告。
     *   資料列不刪除，其他場次不受影響，也不會自動轉換。
     *
     * @param matchId 欲讀取的對局識別碼。
     * @param maximumBytes 允許載入與解析的解壓後 UTF-8 位元組上限。
     * @return 缺少、超過大小限制、無法還原，或受限的 Replay JSON。
     */
    fun readReplayPayload(matchId: String, maximumBytes: Int): HistoryReplayPayloadRead {
        require(matchId.isNotBlank()) { "History match ID must not be blank" }
        require(maximumBytes > 0) { "History replay size limit must be positive" }
        var stored = ByteArray(0)
        val rejected = leasedTransaction {
            val storedBytes = TransactionManager.current().exec(
                stmt = "SELECT length(CAST(payload AS BLOB)) FROM history_replay WHERE match_id = ?",
                args = listOf(VarCharColumnType() to matchId),
            ) { result ->
                if (result.next()) result.getLong(1) else null
            } ?: return@leasedTransaction HistoryReplayPayloadRead.Missing
            if (storedBytes > maximumBytes.toLong()) return@leasedTransaction HistoryReplayPayloadRead.TooLarge
            stored = HistoryReplayTable.select(HistoryReplayTable.payload)
                .where { HistoryReplayTable.matchId eq matchId }
                .single()[HistoryReplayTable.payload]
            null
        }
        if (rejected != null) return rejected
        val read = HistoryReplayPayloadCodec.decompress(stored, maximumBytes)
        if (read is HistoryReplayPayloadRead.Unreadable) {
            logger.warn("History replay payload for match {} cannot be restored", matchId, read.cause)
        }
        return read
    }

    /**
     * 讀取單場保存狀態所需的最小 SQL 證據，不載入 Replay payload。
     *
     * @param matchId 欲查詢的對局識別碼。
     * @return 單一交易內取得的保存證據。
     */
    fun readArchiveStatusEvidence(matchId: String): HistoryArchiveStatusEvidence = leasedTransaction {
        val replay = HistoryReplayTable.select(HistoryReplayTable.matchId).where { HistoryReplayTable.matchId eq matchId }.any()
        val tombstone = HistoryTombstoneTable.selectAll().where { HistoryTombstoneTable.matchId eq matchId }.any()
        val pending = HistoryPendingEventTable.select(HistoryPendingEventTable.matchId).where { HistoryPendingEventTable.matchId eq matchId }.any()
        val failed = HistoryGapTable.selectAll().where { HistoryGapTable.matchId eq matchId }.any() ||
            HistoryRecordingStopTable.selectAll().where { HistoryRecordingStopTable.matchId eq matchId }.any() ||
            HistoryTerminalTable.selectAll().where {
                (HistoryTerminalTable.matchId eq matchId) and (HistoryTerminalTable.completed eq false)
            }.any()
        val participants = HistoryParticipantTable.select(HistoryParticipantTable.playerId)
            .where { HistoryParticipantTable.matchId eq matchId }
            .mapTo(mutableSetOf()) { it[HistoryParticipantTable.playerId] }
        HistoryArchiveStatusEvidence(replay, tombstone, pending, failed, participants)
    }

    /**
     * 查詢至多一百個生成場次的封存及清理證據，不反序列化 Replay。
     *
     * @param matchIds 此批工作建立的場次 ID。
     * @return 仍存在的 Replay 存放位元組數（壓縮後）、已清理 ID、資料庫記下不會封存的 ID 及目前磁碟大小。
     */
    fun readGenerationReceipt(matchIds: Set<String>): HistoryGenerationReceipt {
        require(matchIds.size <= 100) { "History generation receipt is limited to 100 matches" }
        val sizes = mutableMapOf<String, Long>()
        val pruned = mutableSetOf<String>()
        val unarchivable = mutableSetOf<String>()
        if (matchIds.isNotEmpty()) {
            leasedTransaction {
                val placeholders = matchIds.joinToString(",") { "?" }
                val arguments = matchIds.map { VarCharColumnType() to it }
                TransactionManager.current().exec("SELECT match_id, length(CAST(payload AS BLOB)) FROM history_replay WHERE match_id IN ($placeholders)", arguments) { rows ->
                    while (rows.next()) sizes[rows.getString(1)] = rows.getLong(2)
                }
                TransactionManager.current().exec("SELECT match_id FROM history_tombstone WHERE match_id IN ($placeholders)", arguments) { rows ->
                    while (rows.next()) pruned += rows.getString(1)
                }
                val failed = "SELECT match_id FROM history_gap WHERE match_id IN ($placeholders) " +
                    "UNION SELECT match_id FROM history_recording_stop WHERE match_id IN ($placeholders) " +
                    "UNION SELECT match_id FROM history_terminal WHERE completed = 0 AND match_id IN ($placeholders)"
                TransactionManager.current().exec(failed, arguments + arguments + arguments) { rows ->
                    while (rows.next()) unarchivable += rows.getString(1)
                }
            }
        }
        return HistoryGenerationReceipt(sizes, pruned, unarchivable, measureDiskUsage())
    }

    /**
     * 在同一筆 SQLite 交易中寫入摘要與 Replay，並移除原始待寫事件。
     *
     * - 已記錄停止診斷的場次拒絕封存；有已知序號缺口時不建立新封存。
     *
     * - Replay 以 [HistoryReplayPayloadCodec] 壓縮後存放，壓縮在交易開始前完成。
     * - 同場已有 Replay 時比對解壓後的文字，不比對壓縮後的位元組。
     * - 既有內容無法還原，或解壓後超過 [HISTORY_REPLAY_QUERY_BYTES] 時，視為內容衝突。
     *
     * @param record 已驗證完整的封存資料。
     * @return 新封存成功時為 `true`。已清理或相同 Replay 已存在時為 `false`。
     */
    fun archive(record: HistoryArchiveRecord): Boolean {
        val compressedReplay = HistoryReplayPayloadCodec.compress(record.replayPayload)
        return leasedTransaction { archiveInTransaction(record, compressedReplay) }
    }

    /**
     * 在呼叫端的 SQLite 交易中寫入封存資料。
     *
     * @param record 已驗證完整的封存資料。
     * @param compressedReplay [HistoryArchiveRecord.replayPayload] 的存放位元組。
     * @return 新封存成功時為 `true`。已清理或相同 Replay 已存在時為 `false`。
     */
    private fun archiveInTransaction(record: HistoryArchiveRecord, compressedReplay: ByteArray): Boolean {
        if (isTombstoned(record.matchId)) return false
        check(
            HistoryRecordingStopTable.selectAll().where { HistoryRecordingStopTable.matchId eq record.matchId }.empty(),
        ) { "History replay cannot be archived after recording stopped" }
        val existing = HistoryReplayTable.selectAll().where { HistoryReplayTable.matchId eq record.matchId }.singleOrNull()
        if (existing != null) {
            val restored = HistoryReplayPayloadCodec.decompress(existing[HistoryReplayTable.payload], HISTORY_REPLAY_QUERY_BYTES)
            check(restored == HistoryReplayPayloadRead.Found(record.replayPayload)) { "History replay identity conflicts with existing content" }
            return false
        }
        check(HistoryGapTable.selectAll().where { HistoryGapTable.matchId eq record.matchId }.empty()) {
            "History replay cannot be archived with a known sequence gap"
        }
        HistoryReplayTable.insert {
            it[matchId] = record.matchId
            it[formatVersion] = 1
            it[createdAtEpochMillis] = record.endedAtEpochMillis
            it[payload] = compressedReplay
        }
        HistoryMatchTable.insert {
            it[matchId] = record.matchId
            it[tableId] = record.tableId
            it[ruleId] = record.ruleId
            it[dimensionId] = record.dimensionId
            it[status] = "COMPLETED"
            it[startedAtEpochMillis] = record.startedAtEpochMillis
            it[endedAtEpochMillis] = record.endedAtEpochMillis
        }
        record.participants.forEach { participant ->
            HistoryParticipantTable.insert {
                it[matchId] = record.matchId
                it[seatIndex] = participant.seatIndex
                it[playerId] = participant.playerId
                it[aiStrategyId] = participant.aiStrategyId
                it[characterAppearance] = participant.characterAppearance
            }
        }
        HistoryResultProjectionTable.insert {
            it[matchId] = record.matchId
            it[durationMillis] = (record.endedAtEpochMillis - record.startedAtEpochMillis).takeIf { duration -> duration >= 0L }
        }
        record.participantResults.forEach { result ->
            HistoryParticipantResultTable.insert {
                it[matchId] = record.matchId
                it[seatIndex] = result.seatIndex
                it[finalScore] = result.finalScore
                it[finalRank] = result.finalRank
            }
        }
        record.rounds.forEach { round ->
            HistoryRoundTable.insert {
                it[matchId] = record.matchId
                it[roundNumber] = round.roundNumber
                it[startedAtEpochMillis] = round.startedAtEpochMillis
                it[endedAtEpochMillis] = round.endedAtEpochMillis
            }
        }
        HistoryPendingEventTable.deleteWhere { HistoryPendingEventTable.matchId eq record.matchId }
        return true
    }

    /**
     * 寫入終局摘要。已清理場次的延遲訊息會被安全忽略。
     *
     * @param terminals 權威狀態移除交易產生的終端摘要。
     */
    fun recordTerminals(terminals: List<HistoryTerminalRecord>) {
        if (terminals.isEmpty()) return
        terminals.forEach {
            require(it.matchId.isNotBlank()) { "History match ID must not be blank" }
            require(it.tableId.isNotBlank()) { "History table ID must not be blank" }
        }
        leasedTransaction {
            terminals.forEach { terminal ->
                if (isTombstoned(terminal.matchId)) return@forEach
                HistoryTerminalTable.insertIgnore {
                    it[matchId] = terminal.matchId
                    it[tableId] = terminal.tableId
                    it[endedAtEpochMillis] = terminal.endedAtEpochMillis
                    it[completed] = terminal.completed
                }
                val existing = HistoryTerminalTable.selectAll().where {
                    (HistoryTerminalTable.matchId eq terminal.matchId) and
                        (HistoryTerminalTable.tableId eq terminal.tableId)
                }.single()
                check(
                    existing[HistoryTerminalTable.endedAtEpochMillis] == terminal.endedAtEpochMillis &&
                        existing[HistoryTerminalTable.completed] == terminal.completed,
                ) { "History terminal identity conflicts with existing content" }
            }
        }
    }

    /**
     * 讀取清理墓碑，供啟動時過濾延遲 outbox 訊息。
     *
     * @return 已清理對局的穩定 ID 集合。
     */
    fun readTombstones(): Set<String> = leasedTransaction {
        HistoryTombstoneTable.selectAll().mapTo(mutableSetOf()) { it[HistoryTombstoneTable.matchId] }
    }

    /**
     * 讀取已有終止證據及部分紀錄診斷的 ID，不載入事件或 Replay payload。
     *
     * @return 已由 SQL 保存、可精確確認權威 metadata 的部分場次。
     */
    fun readTerminalPartialIds(): Set<String> = leasedTransaction {
        val diagnosed = HistoryGapTable.select(HistoryGapTable.matchId).mapTo(mutableSetOf()) { it[HistoryGapTable.matchId] } +
            HistoryRecordingStopTable.select(HistoryRecordingStopTable.matchId).map { it[HistoryRecordingStopTable.matchId] }
        HistoryTerminalTable.select(HistoryTerminalTable.matchId, HistoryTerminalTable.completed)
            .filter { !it[HistoryTerminalTable.completed] || it[HistoryTerminalTable.matchId] in diagnosed }
            .mapTo(mutableSetOf()) { it[HistoryTerminalTable.matchId] }
    }

    /**
     * 以資料表識別欄位讀取保存分類與列數，不載入任何事件或 Replay 內容。
     *
     * @return 單一交易內取得的資料庫統計。
     */
    fun readStatistics(): HistoryDatabaseStatistics = leasedTransaction {
        val tombstones = HistoryTombstoneTable.select(HistoryTombstoneTable.matchId)
            .mapTo(mutableSetOf()) { it[HistoryTombstoneTable.matchId] }
        val ids = mutableSetOf<String>().apply {
            addAll(HistoryMatchTable.select(HistoryMatchTable.matchId).map { it[HistoryMatchTable.matchId] })
            addAll(HistoryReplayTable.select(HistoryReplayTable.matchId).map { it[HistoryReplayTable.matchId] })
            addAll(HistoryPendingEventTable.select(HistoryPendingEventTable.matchId).withDistinct().map { it[HistoryPendingEventTable.matchId] })
            addAll(HistoryGapTable.select(HistoryGapTable.matchId).map { it[HistoryGapTable.matchId] })
            addAll(HistoryRecordingStopTable.select(HistoryRecordingStopTable.matchId).map { it[HistoryRecordingStopTable.matchId] })
            addAll(HistoryTerminalTable.select(HistoryTerminalTable.matchId).map { it[HistoryTerminalTable.matchId] })
            addAll(HistoryParticipantTable.select(HistoryParticipantTable.matchId).withDistinct().map { it[HistoryParticipantTable.matchId] })
            addAll(HistoryRoundTable.select(HistoryRoundTable.matchId).withDistinct().map { it[HistoryRoundTable.matchId] })
        }
        val complete = HistoryMatchTable.select(HistoryMatchTable.matchId).where {
            (HistoryMatchTable.status eq "COMPLETED") and HistoryMatchTable.endedAtEpochMillis.isNotNull()
        }.mapTo(mutableSetOf()) { it[HistoryMatchTable.matchId] }
        val replay = HistoryReplayTable.select(HistoryReplayTable.matchId).mapTo(mutableSetOf()) {
            it[HistoryReplayTable.matchId]
        }
        val interrupted = HistoryTerminalTable.select(HistoryTerminalTable.matchId).where { HistoryTerminalTable.completed eq false }
            .mapTo(mutableSetOf()) { it[HistoryTerminalTable.matchId] }
        val terminalIds = HistoryTerminalTable.select(HistoryTerminalTable.matchId).mapTo(mutableSetOf()) { it[HistoryTerminalTable.matchId] }
        val diagnosed = (
            HistoryGapTable.select(HistoryGapTable.matchId).map { it[HistoryGapTable.matchId] } +
                HistoryRecordingStopTable.select(HistoryRecordingStopTable.matchId).map { it[HistoryRecordingStopTable.matchId] }
            ).toSet()
        val states = ids.filterNot { it in tombstones }.associateWith { matchId ->
            when {
                matchId in complete && matchId in replay -> HistoryStoredMatchState.COMPLETED
                matchId in interrupted || (matchId in terminalIds && matchId in diagnosed) -> HistoryStoredMatchState.PARTIAL
                else -> HistoryStoredMatchState.UNKNOWN
            }
        }
        HistoryDatabaseStatistics(
            matchStates = states,
            pendingEventCount = HistoryPendingEventTable.selectAll().count(),
            tombstoneCount = HistoryTombstoneTable.selectAll().count(),
        )
    }

    /**
     * 以結束時間與對局 ID 執行有界 keyset 分頁，不載入未回傳的摘要列。
     *
     * @param limit 單頁筆數，會限制在 1 至 100。
     * @param cursor 上一頁最後一列的排序游標。
     * @param excludedMatchIds 應在 SQL 限制與分頁前排除的對局 ID。
     * @return 完整或已確認部分場次的摘要頁。
     */
    fun readSummaryPage(
        limit: Int = 20,
        cursor: HistorySummaryCursor? = null,
        excludedMatchIds: Set<String> = emptySet(),
    ): HistorySummaryPage = leasedTransaction {
        val boundedLimit = limit.coerceIn(1, 100)
        val excluded = excludedMatchIds.joinToString(",") { "?" }
        val exclusionSql = if (excluded.isEmpty()) "" else "AND match_id NOT IN ($excluded)"
        val cursorSql = if (cursor == null) {
            ""
        } else {
            "AND (ended_at_epoch_millis > ? OR (ended_at_epoch_millis = ? AND match_id > ?))"
        }
        val sql = """
            WITH terminals AS (
                SELECT *, ROW_NUMBER() OVER (PARTITION BY match_id ORDER BY ended_at_epoch_millis DESC, table_id ASC) AS row_rank
                FROM history_terminal
            ), candidates AS (
                SELECT m.match_id, 'COMPLETED' AS state, m.started_at_epoch_millis,
                    m.ended_at_epoch_millis, m.rule_id, m.table_id, m.dimension_id
                FROM history_match m
                JOIN history_replay r ON r.match_id = m.match_id
                WHERE m.status = 'COMPLETED' AND m.ended_at_epoch_millis IS NOT NULL
                    AND NOT EXISTS (SELECT 1 FROM history_tombstone z WHERE z.match_id = m.match_id)
                UNION ALL
                SELECT t.match_id, 'PARTIAL', m.started_at_epoch_millis,
                    COALESCE(m.ended_at_epoch_millis, t.ended_at_epoch_millis),
                    m.rule_id, COALESCE(m.table_id, t.table_id), m.dimension_id
                FROM terminals t
                LEFT JOIN history_match m ON m.match_id = t.match_id
                WHERE t.row_rank = 1
                    AND NOT EXISTS (SELECT 1 FROM history_replay r JOIN history_match c ON c.match_id = r.match_id
                        WHERE r.match_id = t.match_id AND c.status = 'COMPLETED' AND c.ended_at_epoch_millis IS NOT NULL)
                    AND (EXISTS (SELECT 1 FROM history_terminal i WHERE i.match_id = t.match_id AND i.completed = 0)
                        OR EXISTS (SELECT 1 FROM history_gap g WHERE g.match_id = t.match_id)
                        OR EXISTS (SELECT 1 FROM history_recording_stop s WHERE s.match_id = t.match_id))
                    AND NOT EXISTS (SELECT 1 FROM history_tombstone z WHERE z.match_id = t.match_id)
            )
            SELECT match_id, state, started_at_epoch_millis, ended_at_epoch_millis, rule_id, table_id, dimension_id
            FROM candidates
            WHERE 1 = 1 $exclusionSql $cursorSql
            ORDER BY ended_at_epoch_millis ASC, match_id ASC
            LIMIT ${boundedLimit + 1}
        """.trimIndent()
        val rows = mutableListOf<HistoryStoredMatchSummary>()
        val arguments = excludedMatchIds.map { VarCharColumnType() to it } + if (cursor == null) {
            emptyList()
        } else {
            listOf(
                LongColumnType() to cursor.endedAtEpochMillis,
                LongColumnType() to cursor.endedAtEpochMillis,
                VarCharColumnType() to cursor.matchId,
            )
        }
        exec(sql, arguments, explicitStatementType = StatementType.SELECT) { result ->
            while (result.next()) rows += result.toStoredMatchSummary()
        }
        val hasNext = rows.size > boundedLimit
        val entries = rows.take(boundedLimit)
        HistorySummaryPage(
            entries = entries,
            nextCursor = if (hasNext) {
                entries.lastOrNull()?.let {
                    HistorySummaryCursor(it.endedAtEpochMillis, it.matchId)
                }
            } else {
                null
            },
        )
    }

    /**
     * 依已驗證的 Flow 查詢要求讀取安全摘要，不解碼 Replay 內容。
     *
     * 往前取一頁時以相反順序查詢再反轉，回傳的列一律依顯示順序排列。另以相同篩選條件計算總列數。
     * 游標那一側已經沒有符合的列、但仍有其他符合的列時（例如翻頁途中舊牌譜被清理），往後翻改回最後一頁，往前翻改回第一頁。
     *
     * @param query 已完成權限驗證、範圍限制與游標驗證的查詢。
     * @return 有界 keyset 摘要頁。
     */
    fun readHistoryQueryPage(query: SqliteHistoryQuery): SqliteHistoryQueryPage = leasedTransaction {
        require(query.pageSize in 1..50) { "History query page size is out of range" }
        val arguments = mutableListOf<Pair<ColumnType<*>, Any?>>()

        /**
         * 將識別碼作為參數綁定，不將外部字串插入 SQL。
         *
         * @param value 識別碼或穩定狀態字串。
         */
        fun bindString(value: String) {
            arguments += VarCharColumnType() to value
        }

        /**
         * 將時間與游標值作為參數綁定。
         *
         * @param value 時間或排序界限。
         */
        fun bindLong(value: Long) {
            arguments += LongColumnType() to value
        }

        /**
         * 將名次界限作為參數綁定。
         *
         * @param value 名次界限。
         */
        fun bindInt(value: Int) {
            arguments += IntegerColumnType() to value
        }
        val endedExpression = "COALESCE(m.ended_at_epoch_millis, (SELECT MAX(t.ended_at_epoch_millis) FROM history_terminal t WHERE t.match_id = m.match_id))"
        val durationExpression = "CASE WHEN $endedExpression IS NULL OR m.started_at_epoch_millis IS NULL OR $endedExpression < m.started_at_epoch_millis THEN NULL ELSE $endedExpression - m.started_at_epoch_millis END"
        val outcomeExpression = "CASE WHEN (m.status = 'COMPLETED' AND EXISTS (SELECT 1 FROM history_replay r WHERE r.match_id = m.match_id)) OR EXISTS (SELECT 1 FROM history_terminal t WHERE t.match_id = m.match_id AND t.completed = 1) THEN 'COMPLETED' WHEN EXISTS (SELECT 1 FROM history_terminal t WHERE t.match_id = m.match_id AND t.completed = 0) THEN 'INTERRUPTED' ELSE NULL END"
        val conditions = mutableListOf<String>()
        conditions += "NOT EXISTS (SELECT 1 FROM history_tombstone z WHERE z.match_id = m.match_id)"
        if (!query.includeAll) {
            conditions += "EXISTS (SELECT 1 FROM history_participant member WHERE member.match_id = m.match_id)"
        }
        conditions += "((m.status = 'COMPLETED' AND m.ended_at_epoch_millis IS NOT NULL AND EXISTS (SELECT 1 FROM history_replay r WHERE r.match_id = m.match_id)) OR EXISTS (SELECT 1 FROM history_terminal t WHERE t.match_id = m.match_id))"
        query.excludedMatchIds.takeIf { it.isNotEmpty() }?.let { ids ->
            conditions += "m.match_id NOT IN (${ids.joinToString(",") { "?" }})"
            ids.forEach(::bindString)
        }
        query.matchId?.let {
            conditions += "m.match_id = ?"
            bindString(it)
        }
        query.participantIds?.let { participantIds ->
            if (participantIds.isEmpty()) {
                conditions += "1 = 0"
            } else {
                conditions += "EXISTS (SELECT 1 FROM history_participant named WHERE named.match_id = m.match_id AND named.player_id IN (${participantIds.joinToString(",") { "?" }}))"
                participantIds.forEach(::bindString)
            }
        }
        if (!query.includeAll) {
            val playerId = query.playerId ?: error("Own history query requires a player ID")
            conditions += "EXISTS (SELECT 1 FROM history_participant owner WHERE owner.match_id = m.match_id AND owner.player_id = ?)"
            bindString(playerId)
        }
        query.ruleId?.let {
            conditions += "m.rule_id = ?"
            bindString(it)
        }
        query.outcome?.let {
            conditions += "($outcomeExpression) = ?"
            bindString(if (it == SqliteHistoryOutcomeFilter.NORMAL_COMPLETED) "COMPLETED" else "INTERRUPTED")
        }
        query.aiFilter?.let {
            conditions += if (it == SqliteHistoryAiFilter.CONTAINS_AI) {
                "EXISTS (SELECT 1 FROM history_participant ai WHERE ai.match_id = m.match_id AND ai.ai_strategy_id IS NOT NULL)"
            } else {
                // 部分索引不能證明已列出所有參與者，因此不能由未見 AI 推論整場沒有 AI。
                "EXISTS (SELECT 1 FROM history_replay complete WHERE complete.match_id = m.match_id) AND " +
                    "EXISTS (SELECT 1 FROM history_participant known WHERE known.match_id = m.match_id) AND " +
                    "NOT EXISTS (SELECT 1 FROM history_participant ai WHERE ai.match_id = m.match_id AND ai.ai_strategy_id IS NOT NULL)"
            }
        }
        query.integrityFilter?.let {
            conditions += if (it == SqliteHistoryIntegrityFilter.COMPLETE) {
                "EXISTS (SELECT 1 FROM history_replay r WHERE r.match_id = m.match_id)"
            } else {
                "NOT EXISTS (SELECT 1 FROM history_replay r WHERE r.match_id = m.match_id)"
            }
        }
        query.endedAtLowerInclusive?.let {
            conditions += "$endedExpression >= ?"
            bindLong(it)
        }
        query.endedAtUpperExclusive?.let {
            conditions += "$endedExpression < ?"
            bindLong(it)
        }
        val resultJoin = "LEFT JOIN history_participant_result opr ON opr.match_id = m.match_id AND opr.seat_index = owner.seat_index"
        val ownRank = "opr.final_rank"
        val ownScore = "opr.final_score"
        query.minimumRank?.let {
            conditions += "$ownRank >= ?"
            bindInt(it)
        }
        query.maximumRank?.let {
            conditions += "$ownRank <= ?"
            bindInt(it)
        }
        val sortExpression = when (query.sortField) {
            SqliteHistorySortField.ENDED_AT -> endedExpression
            SqliteHistorySortField.DURATION -> durationExpression
            SqliteHistorySortField.OWN_RANK -> ownRank
            SqliteHistorySortField.OWN_SCORE -> ownScore
        }
        val filterConditions = conditions.toList()
        val filterArguments = arguments.toList()
        val backward = query.direction == SqliteHistoryPageDirection.BEFORE
        val ascending = query.sortDirection == SqliteHistorySortDirection.ASC

        /**
         * 建立游標一側的條件。讀頁與計算第一筆的位置共用相同的排序比較。
         *
         * @param cursor 排序值及對局 ID。
         * @param before 是否篩選顯示順序中在游標之前的列。
         * @return 條件與其參數。
         */
        fun cursorPredicate(cursor: SqliteHistoryCursor, before: Boolean): Pair<String, List<Pair<ColumnType<*>, Any?>>> {
            require(cursor.nullBucket == (cursor.sortValue == null)) { "History cursor null bucket does not match sort value" }
            val matchId = VarCharColumnType() to cursor.matchId
            val value = cursor.sortValue
            if (value == null) {
                val condition = if (before) "($sortExpression IS NOT NULL OR m.match_id < ?)" else "($sortExpression IS NULL AND m.match_id > ?)"
                return condition to listOf(matchId)
            }
            val comparator = if (ascending != before) ">" else "<"
            val idComparator = if (before) "<" else ">"
            val comparison = "$sortExpression $comparator ? OR ($sortExpression = ? AND m.match_id $idComparator ?)"
            val condition = if (before) "($sortExpression IS NOT NULL AND ($comparison))" else "($sortExpression IS NULL OR $comparison)"
            val sortValue = LongColumnType() to value
            return condition to listOf(sortValue, sortValue, matchId)
        }
        query.cursor?.let { cursor ->
            val (predicate, bindings) = cursorPredicate(cursor, before = backward)
            conditions += predicate
            arguments += bindings
        }
        val nullOrder = "CASE WHEN $sortExpression IS NULL THEN 1 ELSE 0 END ${if (backward) "DESC" else "ASC"}"
        val valueOrder = "$sortExpression ${if (ascending != backward) "ASC" else "DESC"}"
        val idOrder = "m.match_id ${if (backward) "DESC" else "ASC"}"
        val source = """
            FROM (
                SELECT match_id, table_id, rule_id, dimension_id, status,
                    started_at_epoch_millis, ended_at_epoch_millis
                FROM history_match
                UNION ALL
                SELECT t.match_id, MIN(t.table_id) AS table_id, NULL AS rule_id, NULL AS dimension_id,
                    CASE WHEN MAX(t.completed) = 1 THEN 'COMPLETED' ELSE 'INTERRUPTED' END AS status,
                    NULL AS started_at_epoch_millis, MAX(t.ended_at_epoch_millis) AS ended_at_epoch_millis
                FROM history_terminal t
                WHERE NOT EXISTS (SELECT 1 FROM history_match existing WHERE existing.match_id = t.match_id)
                GROUP BY t.match_id
            ) m
            LEFT JOIN history_participant owner ON owner.match_id = m.match_id
                ${if (query.includeAll) "AND owner.seat_index = (SELECT MIN(seat_index) FROM history_participant first_owner WHERE first_owner.match_id = m.match_id)" else "AND owner.player_id = ?"}
            $resultJoin
        """.trimIndent()
        val ownerArguments = if (query.includeAll) emptyList() else listOf(VarCharColumnType() to (query.playerId ?: error("Own history query requires a player ID")))

        /**
         * 計算這次資料庫交易中符合篩選及額外位置條件的筆數。
         *
         * @param extraPredicate 選擇性的位置條件與參數。
         * @return 符合條件的筆數。
         */
        fun countMatching(extraPredicate: Pair<String, List<Pair<ColumnType<*>, Any?>>>? = null): Int {
            val predicates = filterConditions + listOfNotNull(extraPredicate?.first)
            var count = 0
            exec(
                stmt = "SELECT COUNT(*) AS total $source WHERE ${predicates.joinToString(" AND ")}",
                args = ownerArguments + filterArguments + extraPredicate?.second.orEmpty(),
                explicitStatementType = StatementType.SELECT,
            ) { result ->
                if (result.next()) count = result.getInt("total")
            }
            return count
        }
        val totalCount = countMatching()
        val sql = """
            SELECT m.match_id, m.table_id, m.status, m.started_at_epoch_millis, m.ended_at_epoch_millis, m.rule_id,
                $endedExpression AS ended_value,
                $sortExpression AS sort_value,
                $durationExpression AS duration_value,
                $ownRank AS own_rank, $ownScore AS own_score,
                CASE WHEN EXISTS (SELECT 1 FROM history_replay r WHERE r.match_id = m.match_id)
                    THEN 'COMPLETE' ELSE 'INCOMPLETE' END AS integrity,
                $outcomeExpression AS outcome,
                owner.player_id AS owner_player_id, owner.seat_index AS owner_seat_index
            $source
            WHERE ${conditions.joinToString(" AND ")}
            ORDER BY $nullOrder, $valueOrder, $idOrder
            LIMIT ${query.pageSize}
        """.trimIndent()
        val rows = mutableListOf<SqliteHistoryQueryEntry>()
        exec(sql, ownerArguments + arguments, explicitStatementType = StatementType.SELECT) { result ->
            while (result.next()) {
                val matchId = result.getString("match_id")
                val participants = queryParticipants(matchId)
                val rounds = HistoryRoundTable.selectAll().where { HistoryRoundTable.matchId eq matchId }
                    .orderBy(HistoryRoundTable.roundNumber)
                    .map {
                        HistoryQueryRound(
                            roundNumber = it[HistoryRoundTable.roundNumber],
                            startedAtEpochMillis = it[HistoryRoundTable.startedAtEpochMillis],
                            endedAtEpochMillis = it[HistoryRoundTable.endedAtEpochMillis],
                        )
                    }
                val ended = result.getLong("ended_value").let { if (result.wasNull()) null else it }
                val started = result.getLong("started_at_epoch_millis").let { if (result.wasNull()) null else it }
                rows += SqliteHistoryQueryEntry(
                    matchId = matchId,
                    tableId = result.getString("table_id"),
                    state = if (result.getString("integrity") == "COMPLETE") HistoryStoredMatchState.COMPLETED else HistoryStoredMatchState.PARTIAL,
                    outcome = SqliteHistoryMatchOutcome.valueOf(result.getString("outcome")),
                    startedAtEpochMillis = started,
                    endedAtEpochMillis = ended,
                    ruleId = result.getString("rule_id"),
                    durationMillis = result.getLong("duration_value").let { if (result.wasNull()) null else it },
                    participants = participants,
                    ownFinalScore = result.getInt("own_score").let { if (result.wasNull()) null else it },
                    ownFinalRank = result.getInt("own_rank").let { if (result.wasNull()) null else it },
                    rounds = rounds,
                )
            }
        }
        val entries = if (backward) rows.asReversed().toList() else rows
        if (entries.isEmpty() && query.cursor != null && totalCount > 0) {
            // 游標一側的列都已被清理時，改回最接近的有效頁：往後翻改回最後一頁，往前翻改回第一頁。
            val nearest = if (backward) SqliteHistoryPageDirection.AFTER else SqliteHistoryPageDirection.BEFORE
            return@leasedTransaction readHistoryQueryPage(query.copy(cursor = null, direction = nearest))
        }

        /**
         * 取得一列在排序中的位置。
         *
         * @param entry 本頁的一列。
         * @return 可從這一列往前或往後接續的游標。
         */
        fun positionOf(entry: SqliteHistoryQueryEntry): SqliteHistoryCursor {
            val sortValue = when (query.sortField) {
                SqliteHistorySortField.ENDED_AT -> entry.endedAtEpochMillis
                SqliteHistorySortField.DURATION -> entry.durationMillis
                SqliteHistorySortField.OWN_RANK -> entry.ownFinalRank?.toLong()
                SqliteHistorySortField.OWN_SCORE -> entry.ownFinalScore?.toLong()
            }
            return SqliteHistoryCursor(sortValue, entry.matchId, sortValue == null)
        }
        val firstEntryIndex = when {
            entries.isEmpty() -> 0
            query.cursor == null -> if (backward) totalCount - entries.size + 1 else 1
            else -> countMatching(cursorPredicate(positionOf(entries.first()), before = true)) + 1
        }
        // 兩側是否還有資料只看本頁在排序中的位置：前面有列才有上一頁，後面有列才有下一頁，不看翻頁的方向。
        val hasEntriesBefore = entries.isNotEmpty() && firstEntryIndex > 1
        val hasEntriesAfter = entries.isNotEmpty() && firstEntryIndex + entries.size - 1 < totalCount
        SqliteHistoryQueryPage(
            entries = entries,
            firstEntryIndex = firstEntryIndex,
            nextCursor = if (hasEntriesAfter) positionOf(entries.last()) else null,
            previousCursor = if (hasEntriesBefore) positionOf(entries.first()) else null,
            totalCount = totalCount,
        )
    }

    /**
     * 只讀已授權歷史內容涉及場次的角色描述，供平台回覆附帶外觀。
     *
     * 呼叫端必須先通過同場歷史查詢。此方法不是公開 UUID／場次探查入口。
     *
     * @param matchId 已授權的封存場次。
     * @return 最多四位參與者的固定外觀保存文字。
     */
    fun readCharacterAppearances(matchId: String): Map<String, String> = leasedTransaction {
        TransactionManager.current().exec(
            stmt = "SELECT player_id, CASE WHEN length(CAST(character_appearance AS BLOB)) <= ? THEN character_appearance ELSE NULL END " +
                "FROM history_participant WHERE match_id = ? AND character_appearance IS NOT NULL LIMIT 4",
            args = listOf(IntegerColumnType() to MAX_CHARACTER_APPEARANCE_BYTES, VarCharColumnType() to matchId),
        ) { rows ->
            buildMap {
                while (rows.next()) {
                    val encoded = rows.getString(2)
                    if (encoded != null) put(rows.getString(1), encoded)
                }
            }
        }.orEmpty()
    }

    /**
     * 在目前交易中讀取單一對局的參與者摘要。
     *
     * @param matchId 已通過查詢範圍與公開條件的對局 ID。
     * @return 依開局座位排序的參與者及可證實結果。
     */
    private fun queryParticipants(matchId: String): List<HistoryQueryParticipant> = HistoryParticipantTable.selectAll().where { HistoryParticipantTable.matchId eq matchId }
        .orderBy(HistoryParticipantTable.seatIndex)
        .map {
            val result = HistoryParticipantResultTable.selectAll().where {
                (HistoryParticipantResultTable.matchId eq matchId) and
                    (HistoryParticipantResultTable.seatIndex eq it[HistoryParticipantTable.seatIndex])
            }.singleOrNull()
            HistoryQueryParticipant(
                seatIndex = it[HistoryParticipantTable.seatIndex],
                playerId = it[HistoryParticipantTable.playerId],
                aiStrategyId = it[HistoryParticipantTable.aiStrategyId],
                finalScore = result?.get(HistoryParticipantResultTable.finalScore),
                finalRank = result?.get(HistoryParticipantResultTable.finalRank),
            )
        }

    /**
     * 以 SQLite BLOB 長度計算指定對局的邏輯 payload 大小。
     *
     * @param matchIds 要計算的對局 ID 集合。
     * @return 指定對局的 Replay 存放位元組數（壓縮後），加上暫存事件及角色外觀的 UTF-8 位元組總數。
     */
    fun logicalPayloadBytes(matchIds: Collection<String>): Long = leasedTransaction {
        logicalPayloadBytesInTransaction(matchIds)
    }

    /**
     * 讀取可供權威 outbox 對帳的清理確認。墓碑 ID 格式錯誤時拒絕啟動對帳。
     *
     * @return 已提交的清理確認清單。
     */
    fun readPruningConfirmations(): List<HistoryPruningConfirmation> = leasedTransaction {
        HistoryTombstoneTable.selectAll().map { row ->
            val matchId = row[HistoryTombstoneTable.matchId]
            HistoryPruningConfirmation(
                matchId = runCatching { parseCanonicalUuid(matchId) }
                    .getOrElse { throw IllegalStateException("History tombstone has malformed match ID", it) },
                prunedAtEpochMillis = row[HistoryTombstoneTable.prunedAtEpochMillis],
                reason = row[HistoryTombstoneTable.reason],
            )
        }
    }

    /**
     * 在同一次交易中分類一批待寫候選場次：哪些已清理、哪些已有 Replay。只查給定的場次；沒有場次時不開交易。
     *
     * @param matchIds 候選場次 ID。
     * @return 分類。
     */
    fun classifyPendingMatches(matchIds: Collection<String>): HistoryPendingClassification {
        if (matchIds.isEmpty()) return HistoryPendingClassification(tombstoned = emptySet(), archived = emptySet())
        return leasedTransaction {
            HistoryPendingClassification(
                tombstoned = HistoryTombstoneTable.select(HistoryTombstoneTable.matchId)
                    .where { HistoryTombstoneTable.matchId inList matchIds }
                    .mapTo(mutableSetOf()) { it[HistoryTombstoneTable.matchId] },
                archived = HistoryReplayTable.select(HistoryReplayTable.matchId)
                    .where { HistoryReplayTable.matchId inList matchIds }
                    .mapTo(mutableSetOf()) { it[HistoryReplayTable.matchId] },
            )
        }
    }

    /**
     * 讀取僅有可證實摘要或終端診斷的保留候選。
     *
     * @return 依終局時間排序的保留候選。
     */
    fun readRetentionCandidates(): List<HistoryRetentionCandidate> = leasedTransaction { retentionCandidatesInTransaction() }

    /**
     * 在目前 SQLite 交易中建立可供保留政策評估的場次候選。
     *
     * @return 目前交易中可供保留政策評估的完整或已確認部分場次。
     */
    private fun retentionCandidatesInTransaction(): List<HistoryRetentionCandidate> {
        val complete = HistoryMatchTable.selectAll().mapNotNull { summary ->
            val matchId = summary[HistoryMatchTable.matchId]
            val ended = summary[HistoryMatchTable.endedAtEpochMillis] ?: return@mapNotNull null
            if (summary[HistoryMatchTable.status] != "COMPLETED" ||
                HistoryReplayTable.select(HistoryReplayTable.matchId).where { HistoryReplayTable.matchId eq matchId }.empty()
            ) {
                return@mapNotNull null
            }
            val bytes = logicalPayloadBytesInTransaction(setOf(matchId))
            HistoryRetentionCandidate(matchId, summary[HistoryMatchTable.startedAtEpochMillis], ended, false, bytes)
        }
        val partial = HistoryTerminalTable.selectAll().mapNotNull { terminal ->
            val matchId = terminal[HistoryTerminalTable.matchId]
            if (HistoryReplayTable.select(HistoryReplayTable.matchId).where { HistoryReplayTable.matchId eq matchId }.any()) return@mapNotNull null
            val interrupted = !terminal[HistoryTerminalTable.completed] ||
                HistoryGapTable.selectAll().where { HistoryGapTable.matchId eq matchId }.any() ||
                HistoryRecordingStopTable.selectAll().where { HistoryRecordingStopTable.matchId eq matchId }.any()
            if (!interrupted) return@mapNotNull null
            val summary = HistoryMatchTable.selectAll().where { HistoryMatchTable.matchId eq matchId }.singleOrNull()
            val ended = terminal[HistoryTerminalTable.endedAtEpochMillis]
            val started = summary?.get(HistoryMatchTable.startedAtEpochMillis)
                ?: HistoryPendingEventTable.select(HistoryPendingEventTable.occurredAtEpochMillis).where { HistoryPendingEventTable.matchId eq matchId }
                    .minOfOrNull { it[HistoryPendingEventTable.occurredAtEpochMillis] }
                ?: ended
            HistoryRetentionCandidate(
                matchId = matchId,
                startedAtEpochMillis = started,
                endedAtEpochMillis = summary?.get(HistoryMatchTable.endedAtEpochMillis) ?: ended,
                interrupted = interrupted,
                logicalBytes = logicalPayloadBytesInTransaction(setOf(matchId)),
            )
        }
        return (complete + partial).distinctBy { it.matchId }.sortedBy { it.endedAtEpochMillis }
    }

    /**
     * 在目前 SQLite 交易中計算 payload 的存放位元組數，不載入內容。
     *
     * @param matchIds 要計算的場次，同一 ID 只計一次。
     * @return Replay 壓縮後的存放大小，加上 SQL 暫存事件與角色外觀的 UTF-8 位元組數。
     */
    private fun logicalPayloadBytesInTransaction(matchIds: Collection<String>): Long {
        if (matchIds.isEmpty()) return 0L
        var total = 0L
        matchIds.distinct().chunked(PAYLOAD_QUERY_BATCH_SIZE).forEach { batch ->
            val ids = batch.joinToString(",") { "?" }
            val arguments = batch.map { VarCharColumnType() to it }
            TransactionManager.current().exec("SELECT COALESCE(SUM(length(CAST(payload AS BLOB))), 0) FROM history_replay WHERE match_id IN ($ids)", arguments) { result ->
                if (result.next()) total = Math.addExact(total, result.getLong(1))
            }
            TransactionManager.current().exec("SELECT COALESCE(SUM(length(CAST(payload AS BLOB))), 0) FROM history_pending_event WHERE match_id IN ($ids)", arguments) { result ->
                if (result.next()) total = Math.addExact(total, result.getLong(1))
            }
            TransactionManager.current().exec("SELECT COALESCE(SUM(length(CAST(character_appearance AS BLOB))), 0) FROM history_participant WHERE match_id IN ($ids)", arguments) { result ->
                if (result.next()) total = Math.addExact(total, result.getLong(1))
            }
        }
        return total
    }

    /**
     * 將摘要查詢列轉為保存場次摘要模型。
     *
     * @return 保留未知 metadata 的摘要。
     */
    private fun ResultSet.toStoredMatchSummary(): HistoryStoredMatchSummary = HistoryStoredMatchSummary(
        matchId = getString("match_id"),
        state = HistoryStoredMatchState.valueOf(getString("state")),
        startedAtEpochMillis = getLong("started_at_epoch_millis").let { if (wasNull()) null else it },
        endedAtEpochMillis = getLong("ended_at_epoch_millis"),
        ruleId = getString("rule_id"),
        tableId = getString("table_id"),
        dimensionId = getString("dimension_id"),
    )

    /**
     * 原子地重新確認可清理條件、刪除場次資料並寫入墓碑。
     *
     * @param reasons 對局 ID 與清理原因名稱的對照。
     * @param prunedAtEpochMillis 清理交易的 UTC 毫秒時間。
     * @return 實際寫入清理墓碑的場次數量。
     */
    fun pruneMatches(reasons: Map<String, String>, prunedAtEpochMillis: Long): Int = leasedTransaction {
        require(prunedAtEpochMillis >= 0L) { "History prune timestamp must not be negative" }
        val eligible = retentionCandidatesInTransaction().mapTo(mutableSetOf()) { it.matchId }
        var count = 0
        reasons.forEach { (matchId, reason) ->
            require(matchId.isNotBlank()) { "History match ID must not be blank" }
            require(reason.isNotBlank()) { "History prune reason must not be blank" }
            if (HistoryTombstoneTable.selectAll().where { HistoryTombstoneTable.matchId eq matchId }.any()) return@forEach
            if (matchId !in eligible) return@forEach
            HistoryReplayTable.deleteWhere { HistoryReplayTable.matchId eq matchId }
            HistoryParticipantResultTable.deleteWhere { HistoryParticipantResultTable.matchId eq matchId }
            HistoryResultProjectionTable.deleteWhere { HistoryResultProjectionTable.matchId eq matchId }
            HistoryParticipantTable.deleteWhere { HistoryParticipantTable.matchId eq matchId }
            HistoryRoundTable.deleteWhere { HistoryRoundTable.matchId eq matchId }
            HistoryPendingEventTable.deleteWhere { HistoryPendingEventTable.matchId eq matchId }
            HistoryGapTable.deleteWhere { HistoryGapTable.matchId eq matchId }
            HistoryRecordingStopTable.deleteWhere { HistoryRecordingStopTable.matchId eq matchId }
            HistoryTerminalTable.deleteWhere { HistoryTerminalTable.matchId eq matchId }
            HistoryMatchTable.deleteWhere { HistoryMatchTable.matchId eq matchId }
            HistoryTombstoneTable.insert {
                it[HistoryTombstoneTable.matchId] = matchId
                it[HistoryTombstoneTable.prunedAtEpochMillis] = prunedAtEpochMillis
                it[HistoryTombstoneTable.reason] = reason
            }
            count++
        }
        count
    }

    /**
     * 取得主資料庫與 SQLite sidecar 檔案的實際大小。
     *
     * - 量測期間開著一條讀過資料庫的連線，其他連線關閉時就不會是最後一條，SQLite 不會在量測途中刪除 sidecar。
     * - 結果包含量測當下存在的 WAL 與 SHM，其中可能有量測連線自己建立或維持的部分。
     * - 三個檔案依序讀取，並行的寫入或 checkpoint 仍可能讓各檔長度來自不同時點。
     *
     * - 讀取時找不到的 WAL 或 SHM 計為零。
     *
     * @return 三個檔案的大小摘要。
     * @throws IllegalStateException 資料庫已關閉時拋出。主檔大小讀不到，或 WAL、SHM 存在但讀不到大小時也拋出，訊息含檔案路徑，
     *   原因保留讀取時的原始例外。
     * @throws SQLException 量測連線無法開啟或讀取資料庫時拋出，例如主檔已被移除。
     */
    fun measureDiskUsage(): HistoryDiskUsage = measureDiskUsage(Files::size)

    /**
     * 以指定的讀取方式量測三個檔案的大小，其餘行為同 [measureDiskUsage]。
     *
     * @param readSize 讀取檔案位元組數的方式。
     * @return 三個檔案的大小摘要。
     */
    internal fun measureDiskUsage(readSize: (Path) -> Long): HistoryDiskUsage = withLease {
        measurementDataSource.connection.use { connection ->
            connection.createStatement().use { statement ->
                statement.executeQuery("PRAGMA main.schema_version").use { result ->
                    check(result.next()) { "History database schema version is unavailable" }
                }
            }
            HistoryDiskUsage(
                dbBytes = fileSize(path, readSize),
                walBytes = sidecarSize(Path.of("$path-wal"), readSize),
                shmBytes = sidecarSize(Path.of("$path-shm"), readSize),
            )
        }
    }

    /**
     * 先截斷 WAL，再以有界 incremental vacuum 回收一批空頁，最後再截斷一次 WAL 讓主檔縮小。
     *
     * @return 回收是否因資料庫忙碌而延後、是否支援 incremental vacuum，以及這次回收前後的空頁數。
     */
    fun recoverDiskSpace(): HistoryDiskRecovery = withLease { recoverDiskSpaceInLease() }

    /**
     * 在使用權內回收空間，見 [recoverDiskSpace]。
     *
     * @return 回收結果。
     */
    private fun recoverDiskSpaceInLease(): HistoryDiskRecovery {
        var busy = false
        var supported = false
        var freePagesBefore = 0L
        var freePagesAfter = 0L
        dataSource.connection.use { connection ->
            try {
                connection.createStatement().use { statement ->
                    statement.executeQuery("PRAGMA auto_vacuum").use { result ->
                        check(result.next()) { "History auto-vacuum mode is unavailable" }
                        supported = result.getInt(1) == INCREMENTAL_AUTO_VACUUM_MODE
                    }
                    busy = !checkpoint(statement)
                    freePagesBefore = freePageCount(statement)
                    freePagesAfter = freePagesBefore
                    if (!busy && supported && freePagesBefore > 0) {
                        // execute 只推進一步、只回收一頁；executeUpdate 執行到結束，回收整批。
                        statement.executeUpdate("PRAGMA incremental_vacuum($VACUUM_PAGE_BATCH)")
                        freePagesAfter = freePageCount(statement)
                        // 回收的頁面先寫進 WAL，checkpoint 後主檔才會縮小。
                        busy = !checkpoint(statement)
                    }
                }
            } catch (error: SQLException) {
                if (error.errorCode != SQLITE_BUSY && error.errorCode != SQLITE_LOCKED) throw error
                busy = true
            }
        }
        return HistoryDiskRecovery(
            busy = busy,
            incrementalSupported = supported,
            freePagesBefore = freePagesBefore,
            freePagesAfter = freePagesAfter,
        )
    }

    /**
     * 把 WAL 寫回主檔並截斷 WAL。
     *
     * @param statement 同一連線上的查詢。
     * @return 完成時為 `true`。有其他連線占用而無法完成時為 `false`。
     */
    private fun checkpoint(statement: Statement): Boolean = statement.executeQuery("PRAGMA wal_checkpoint(TRUNCATE)").use { result ->
        check(result.next()) { "History checkpoint result is unavailable" }
        result.getInt(1) == 0
    }

    /**
     * 讀取資料庫目前未使用、可回收的頁數。
     *
     * @param statement 同一連線上的查詢。
     * @return 空頁數。
     */
    private fun freePageCount(statement: Statement): Long = statement.executeQuery("PRAGMA freelist_count").use { result ->
        check(result.next()) { "History free page count is unavailable" }
        result.getLong(1)
    }

    /**
     * 判斷場次是否已有清理墓碑。須在同一交易中呼叫。
     *
     * @param matchId 對局識別字串。
     * @return 已存在清理收據時為 `true`。
     */
    private fun isTombstoned(matchId: String): Boolean = HistoryTombstoneTable.selectAll()
        .where { HistoryTombstoneTable.matchId eq matchId }.any()

    /**
     * 讀取檔案大小。主資料庫大小未知時不得回報零。
     *
     * @param file 要量測的檔案。
     * @param readSize 讀取檔案位元組數的方式。
     * @return 檔案位元組數。
     * @throws IllegalStateException 無法量測時拋出，保留原因與路徑。
     */
    private fun fileSize(file: Path, readSize: (Path) -> Long): Long = try {
        readSize(file)
    } catch (failure: IOException) {
        throw IllegalStateException("History database size is unavailable: $file", failure)
    }

    /**
     * 讀取 SQLite sidecar 的大小。
     *
     * - 讀取時檔案不存在，大小計為 0。
     * - 檔案存在但讀不到大小時，拋出 [IllegalStateException]。
     *
     * @param file sidecar 檔案路徑。
     * @param readSize 讀取檔案位元組數的方式。
     * @return sidecar 位元組數。
     */
    private fun sidecarSize(file: Path, readSize: (Path) -> Long): Long = try {
        readSize(file)
    } catch (_: NoSuchFileException) {
        0L
    } catch (failure: IOException) {
        throw IllegalStateException("History database size is unavailable: $file", failure)
    }

    companion object {
        /** 單次大小查詢的參數數量上限，避免不限場數時超出 SQLite bind 限制。 */
        private const val PAYLOAD_QUERY_BATCH_SIZE = 500

        /** SQLite incremental auto-vacuum 模式。 */
        private const val INCREMENTAL_AUTO_VACUUM_MODE = 2

        /** 單次最多回收的頁面數，避免全量重建。 */
        private const val VACUUM_PAGE_BATCH = 256

        /** SQLite 有其他連線占用的錯誤碼。 */
        private const val SQLITE_BUSY = 5

        /** SQLite 表或資料庫被鎖定的錯誤碼。 */
        private const val SQLITE_LOCKED = 6

        /** 此 SQLite schema 的版本。與 Replay 文件及 Minecraft 權威存檔版本分離。 */
        const val SCHEMA_VERSION: Int = 1

        /**
         * 開啟既有資料庫或建立全新的 schema v1。
         *
         * 既有檔案若損壞、缺少必要結構或版本不符，保留原檔並回報失敗，不猜測或自動修復。
         *
         * @param path 歷史資料庫檔案位置。
         * @return 已驗證並準備交易的資料庫邊界。
         */
        fun open(path: Path): SqliteHistoryDatabase {
            val normalized = path.toAbsolutePath().normalize()
            val existed = Files.exists(normalized)
            if (!existed) Files.createDirectories(normalized.parent)
            val dataSource = SQLiteDataSource().apply { url = "jdbc:sqlite:$normalized" }
            dataSource.connection.use { connection ->
                connection.createStatement().use { statement ->
                    statement.executeQuery("PRAGMA integrity_check").use { result ->
                        check(result.next() && result.getString(1) == "ok") { "History database integrity check failed" }
                    }
                    if (existed) {
                        val present = mutableSetOf<String>()
                        statement.executeQuery("SELECT name FROM sqlite_master WHERE type = 'table'").use { result ->
                            while (result.next()) present += result.getString(1)
                        }
                        val missingTables = historySchemaV1Tables.map { it.tableName }.filterNot { it in present }.sorted()
                        check(missingTables.isEmpty()) {
                            "History database is missing required schema tables: ${missingTables.joinToString(", ")}"
                        }
                        historySchemaV1Tables.forEach { table ->
                            val columns = mutableSetOf<String>()
                            var dimensionIsNullable = false
                            statement.executeQuery("PRAGMA table_info('${table.tableName}')").use { result ->
                                while (result.next()) {
                                    val name = result.getString("name")
                                    columns += name
                                    if (table == HistoryMatchTable && name == "dimension_id") {
                                        dimensionIsNullable = result.getInt("notnull") == 0
                                    }
                                }
                            }
                            check(columns.containsAll(table.columns.map { it.name })) {
                                "History database is missing required schema columns"
                            }
                            if (table == HistoryMatchTable) {
                                check(dimensionIsNullable) { "History database has an incompatible dimension column" }
                            }
                        }
                    } else {
                        statement.execute("PRAGMA auto_vacuum = INCREMENTAL")
                    }
                    statement.executeQuery("PRAGMA journal_mode = WAL").use { result ->
                        check(result.next() && result.getString(1).equals("wal", ignoreCase = true)) {
                            "History database cannot use write-ahead logging"
                        }
                    }
                }
            }
            val database = Database.connect(datasource = dataSource, databaseConfig = DatabaseConfig { sqlLogger = HistorySqlLogger })
            try {
                validateOrCreateSchema(database, existed)
            } catch (failure: Throwable) {
                TransactionManager.closeAndUnregister(database)
                throw failure
            }
            val measurementDataSource = SQLiteDataSource(SQLiteConfig().apply { resetOpenMode(SQLiteOpenMode.CREATE) }).apply {
                url = "jdbc:sqlite:$normalized"
            }
            return SqliteHistoryDatabase(
                path = normalized,
                database = database,
                dataSource = dataSource,
                measurementDataSource = measurementDataSource,
            )
        }

        /**
         * 新檔建立 schema v1，既有檔確認 schema 版本。
         *
         * @param database 剛連上的資料庫。
         * @param existed 開啟前檔案是否已存在。
         */
        private fun validateOrCreateSchema(database: Database, existed: Boolean) {
            transaction(database) {
                if (!existed) {
                    SchemaUtils.create(*historySchemaV1Tables)
                    HistorySchemaVersionTable.insert {
                        it[id] = 1
                        it[version] = SCHEMA_VERSION
                    }
                } else {
                    val versions = HistorySchemaVersionTable.selectAll().toList()
                    check(versions.size == 1 && versions.single()[HistorySchemaVersionTable.id] == 1) {
                        "History database has invalid schema metadata"
                    }
                    check(versions.single()[HistorySchemaVersionTable.version] == SCHEMA_VERSION) {
                        "History database schema version is unsupported"
                    }
                }
            }
        }
    }
}

/**
 * 把待寫事件資料列轉成 [PendingHistoryRecord]。
 *
 * @return 對應的待寫事件資料。
 */
private fun ResultRow.toPendingRecord(): PendingHistoryRecord = PendingHistoryRecord(
    matchId = this[HistoryPendingEventTable.matchId],
    sequence = this[HistoryPendingEventTable.sequence],
    roundNumber = this[HistoryPendingEventTable.roundNumber],
    occurredAtEpochMillis = this[HistoryPendingEventTable.occurredAtEpochMillis],
    payloadVersion = this[HistoryPendingEventTable.payloadVersion],
    payload = this[HistoryPendingEventTable.payload],
)

/**
 * 讀取時接受的單一角色外觀最大位元組數；超過時視為沒有外觀，不載入。
 *
 * 外觀文字由承載平台編碼，這個上限必須容納平台允許的最長外觀，例如 Minecraft 的角色快照最多 131,072 個字元，
 * 以 UTF-8 計最多 393,216 位元組。
 */
internal const val MAX_CHARACTER_APPEARANCE_BYTES: Int = 393_216
