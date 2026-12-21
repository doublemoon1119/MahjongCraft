package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryOutboxEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingState
import com.doublemoon1119.mahjongcraft.flow.server.game.history.HistoryResultProjector
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.format.persistence.core.persistenceJson
import com.doublemoon1119.mahjongcraft.format.persistence.history.HistoryRecordingPersistenceMapper
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.CompactReplayCodec
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.CompactReplayRoundReader
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.DecodedReplayTransaction
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayPresentationNotes
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayReadError
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayReadLimits
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayReadResult
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayRoundVisitor
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.parseBoundedReplayJson
import com.doublemoon1119.mahjongcraft.format.persistence.registry.PersistenceRegistries
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlin.concurrent.Volatile
import kotlin.coroutines.cancellation.CancellationException
import kotlin.uuid.Uuid

/**
 * 對帳權威 outbox 與 SQLite，並只在完整返回房間後封存同場的連續事件。
 *
 * @property mapper 權威事件與版本化 DTO 的轉換器。
 * @property registries 規則擴充的持久化登記表。
 * @property moduleRegistry 從開局規則設定解析規則 ID。
 * @property venueDimension 取得牌桌所在維度的 ID。沒有位置資料時為 null。
 * @property presentationNotes 為牌譜每份桌況附上擺放附註的來源。
 * @param log 接收封存與對帳診斷。
 * @property appearanceFor 從當場保存快照取得已編碼的角色外觀，不查詢目前世界實體。
 * @property replayReadLimits 查詢時讀取牌譜的上限，封存時用來判斷能否保存中間段落。
 * @property replayQueryBytes 查詢時讀取的牌譜位元組上限，封存時用來判斷能否保存中間段落。
 * @property pendingEvents 讀取、編碼與比較資料庫中的待寫事件。
 */
internal class HistoryArchiveService(
    private val mapper: HistoryRecordingPersistenceMapper,
    private val registries: PersistenceRegistries,
    private val moduleRegistry: MahjongModuleRegistry,
    private val venueDimension: (Uuid) -> String?,
    private val presentationNotes: ReplayPresentationNotes,
    log: HistoryLog,
    private val appearanceFor: (Uuid, Uuid) -> String? = { _, _ -> null },
    private val replayReadLimits: ReplayReadLimits = ReplayReadLimits(),
    private val replayQueryBytes: Int = HISTORY_REPLAY_QUERY_BYTES,
    internal val pendingEvents: PendingHistoryEvents = PendingHistoryEvents(),
) {
    /** 記錄封存與對帳診斷。 */
    private val logger = HistoryLogger(log, "HistoryArchiveService")

    /** 最近一次逐場封存失敗的安全摘要，不包含隱藏牌或 payload。 */
    @Volatile var lastArchiveError: String? = null
        private set

    /** 內容相衝或已損壞的場次不可再次寫入相同鍵。 */
    @Volatile var blockedMatchIds: Set<String> = emptySet()
        private set

    /** 最近一次對帳中已警告過的孤兒場次，避免重複記錄同一問題。 */
    private var warnedOrphanMatchIds: Set<String> = emptySet()

    /** 上一次對帳已記錄過的待寫事件問題（場次與序號）。問題持續存在時不重複記錄。 */
    private var reportedEventProblems: Set<Pair<String, Long>> = emptySet()

    /** 上一次同步已警告過、因資料庫已有 Replay 而略過存檔資料的場次。問題持續存在時不重複記錄。 */
    private var warnedSupersededMatchIds: Set<String> = emptySet()

    /**
     * 本次資料庫連線中，每場已解碼驗證且確認從 1 起連續的最高序號。只用來省略重複解碼，不影響完整性判定。
     *
     * 每次開啟資料庫時清空（[beginConnection]），因此每次連線的第一次對帳一定完整解碼。
     */
    private val validatedThrough = HashMap<String, Long>()

    /** 本次資料庫連線中，已確認牌譜是否損壞的場次。只用來省略重複解壓與重複警告，每次開啟資料庫時清空。 */
    private val damagedReplays = HashMap<String, Boolean>()

    /**
     * 本次資料庫連線中，已確認牌譜損壞、而事件能還原整場的場次。
     *
     * 確認之後，事件一批批從待寫佇列移進資料庫，兩邊合起來的內容不變，因此不再重新檢查。每次開啟資料庫時清空。
     */
    private val recoverableMatches = mutableSetOf<String>()

    /** 在開始另一個存檔 session 前清除錯誤與逐場對帳快取，不修改資料庫。 */
    fun resetSession() {
        lastArchiveError = null
        blockedMatchIds = emptySet()
        warnedOrphanMatchIds = emptySet()
        reportedEventProblems = emptySet()
        warnedSupersededMatchIds = emptySet()
        beginConnection()
    }

    /**
     * 記錄資料庫已有 Replay、因而略過存檔中不同的終點、停止原因、缺口或待寫事件的場次。只警告這次新出現的場次。
     *
     * 例如載入較舊的世界存檔後，已封存的對局又結束一次。
     *
     * @param matchIds 這次同步略過資料的全部場次。
     */
    fun reportSupersededByReplay(matchIds: Set<String>) {
        (matchIds - warnedSupersededMatchIds).forEach { matchId ->
            logger.warn("History match $matchId already has a saved replay; the save's differing end, stop reason, gap or pending events for it are ignored")
        }
        warnedSupersededMatchIds = matchIds
    }

    /**
     * 找出資料庫中的牌譜已經損壞，而待寫事件與資料庫合起來仍是完整一場的場次。例如載入較舊的世界存檔，存檔中還有整場的事件。
     *
     * - 這些場次的待寫事件是最後一份完整的紀錄，應該存進資料庫，不能以牌譜為準而移除。
     * - 只有內容無法還原或讀不成牌譜才算損壞。較新版本寫出的牌譜與超過讀取上限的牌譜仍算已經保存。
     * - 合起來的事件要通過和封存相同的檢查。缺少事件、有事件讀不懂，或與資料庫中同一序號的內容不同時，無法還原整場，不在結果中。
     *
     * @param database 目前連線的資料庫。
     * @param archived 資料庫已有牌譜的場次。
     * @param pending 全部待寫事件。
     * @return 需要保留待寫事件的場次。
     */
    suspend fun findRecoverable(database: SqliteHistoryStore, archived: Set<String>, pending: List<HistoryOutboxEvent>): Set<String> = pending
        .groupBy { it.matchId.toString() }
        .filterKeys { it in archived }
        .filterTo(mutableMapOf()) { (matchId, events) ->
            matchId in recoverableMatches || (isReplayDamaged(database, matchId) && completesMatch(database, matchId, events)).also { if (it) recoverableMatches += matchId }
        }
        .keys

    /**
     * 資料庫中的牌譜是否已經損壞。第一次發現時記錄警告。
     *
     * @param database 目前連線的資料庫。
     * @param matchId 場次識別字串。
     * @return 內容無法還原，或還原後不是這場對局的牌譜時為 true。
     */
    private suspend fun isReplayDamaged(database: SqliteHistoryStore, matchId: String): Boolean = damagedReplays.getOrPut(matchId) {
        when (val payload = database.readReplayPayload(matchId, replayQueryBytes)) {
            is HistoryReplayPayloadRead.Unreadable -> true
            is HistoryReplayPayloadRead.Found -> isInvalidReplay(payload.payload, Uuid.parse(matchId)).also { invalid ->
                if (invalid) logger.warn("The saved replay of history match $matchId is not a valid replay of that match")
            }
            else -> false
        }
    }

    /**
     * 判斷解壓後的內容是否不是這場對局的牌譜。版本較新或超過讀取上限的內容不算。
     *
     * @param payload 解壓後的文字。
     * @param matchId 對局 ID。
     * @return 內容損壞或屬於別場對局時為 true。
     */
    private suspend fun isInvalidReplay(payload: String, matchId: Uuid): Boolean {
        val read = when (val document = parseBoundedReplayJson(payload)) {
            is ReplayReadResult.Failure -> document
            is ReplayReadResult.Success -> readWholeReplay(document.value, matchId)
        }
        return read is ReplayReadResult.Failure && read.error == ReplayReadError.INVALID_DOCUMENT
    }

    /**
     * 待寫事件與資料庫中同場的待寫事件合起來是否能封存成完整的一場，而且重疊的序號內容相同。
     *
     * @param database 目前連線的資料庫。
     * @param matchId 場次識別字串。
     * @param events 這場的待寫事件。
     * @return 合起來通過和封存相同的檢查時為 true。
     */
    private suspend fun completesMatch(database: SqliteHistoryStore, matchId: String, events: List<HistoryOutboxEvent>): Boolean {
        if (events.maxBy { it.sequence }.fact !is HistoryFact.ReturnedToRoom) return false
        val staged = events.associateBy { it.sequence }
        return try {
            val stored = database.readPending(matchId)
            val sameContent = stored.all { record ->
                val event = staged[record.sequence] ?: return@all true
                compareStagedHistoryEvent(record, pendingEvents::sameEvent) { pendingEvents.encode(event, mapper) } == StagedHistoryEventComparison.Matches
            }
            if (sameContent) {
                val storedOnly = stored.filter { it.sequence !in staged }.map { pendingEvents.decode(it, mapper) }
                encodeVerifiedReplay((storedOnly + events).sortedBy { it.sequence })
            }
            sameContent
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            logger.warn("The saved replay of history match $matchId is damaged and its events cannot restore the match", error)
            false
        }
    }

    /** 開啟資料庫（包含重新連線）時清空已驗證的序號，讓接下來的對帳完整解碼這次連線的所有待寫事件。 */
    fun beginConnection() {
        validatedThrough.clear()
        damagedReplays.clear()
        recoverableMatches.clear()
    }

    /**
     * 對帳權威待寫佇列與 SQLite 的待寫事件，保留可證實的最早缺口。不從最高序號推導中間一定連續。
     *
     * 每次都完整判定四件事：
     *
     * 1. payload 能否解碼。略過本次連線已驗證過、從 1 起連續的事件。
     * 2. 序號缺口。
     * 3. 孤兒事件：資料庫的序號達到權威存檔的下一個序號（存檔回溯），不論待寫佇列是否還有事件。
     *    資料庫已有終局紀錄、且權威狀態已不再記錄其序號的場次是已結束的場次，不判為孤兒。權威狀態仍記錄序號時照樣判定。
     * 4. 待寫佇列與資料庫重疊的序號內容是否衝突。
     *
     * 第 1 與第 4 件讀不懂資料庫中的事件時，該場禁止寫入；只因版本讀不懂（例如較新的 MahjongCraft 寫入）時不記缺口，
     * 該場因此不會被當成中斷的場次清理，讀得懂的版本之後仍可封存。
     *
     * 序號與重疊判定只讀主鍵或重疊的那幾筆。
     *
     * @param database 目前連線的資料庫。
     * @param recording 權威狀態中的歷史記錄狀態。
     * @return 對帳後資料庫中各場的最早缺口。
     */
    suspend fun reconcile(database: SqliteHistoryStore, recording: HistoryRecordingState): Map<String, Long> {
        val summaries = database.readPendingSequenceSummaries()
        val outbox = recording.pendingEvents.groupBy { it.matchId.toString() }
        val nextSequences = recording.nextSequenceByMatchId.mapKeys { it.key.toString() }
        val archived = database.readReplayIds() + database.readTombstones()
        val ended = database.readTerminalIds()
        val candidates = (summaries.keys + outbox.keys + nextSequences.keys + recording.firstMissingSequenceByMatchId.keys.map { it.toString() }) - archived
        validatedThrough.keys.retainAll(candidates)
        val gaps = recording.firstMissingSequenceByMatchId
            .filterKeys { it.toString() !in archived }
            .mapKeys { it.key.toString() }
            .toMutableMap()
        val blocked = mutableSetOf<String>()
        val orphans = mutableSetOf<String>()
        val eventProblems = mutableSetOf<Pair<String, Long>>()
        candidates.forEach { matchId ->
            val summary = summaries[matchId]
            val staged = outbox[matchId].orEmpty()
            if (summary != null) validatePayloads(database, matchId, summary, gaps, blocked)
            val persistedSequences = when {
                summary == null -> emptyList()
                summary.contiguousFromStart -> null
                else -> database.readPendingSequences(matchId)
            }
            val nextSequence = nextSequences[matchId] ?: 1L
            val forgottenAfterEnding = matchId !in nextSequences && matchId in ended
            if (summary != null && summary.last >= nextSequence && !forgottenAfterEnding) {
                lastArchiveError = "History database contains events beyond the authoritative save"
                orphans += matchId
                if (matchId !in warnedOrphanMatchIds) {
                    logger.warn("History database has events beyond the authoritative sequence for match $matchId")
                }
            }
            val missing = firstMissingSequence(summary, persistedSequences, staged.map { it.sequence }, nextSequence)
            if (missing != null) gaps[matchId] = minOf(gaps[matchId] ?: missing, missing)
            val overlapping = staged.filter { event ->
                summary != null && event.sequence in summary.first..summary.last && (persistedSequences == null || event.sequence in persistedSequences)
            }
            if (overlapping.isEmpty()) return@forEach
            val bySequence = database.readPendingAt(matchId, overlapping.map { it.sequence }).associateBy(PendingHistoryRecord::sequence)
            overlapping.forEach { event ->
                val onDisk = bySequence[event.sequence] ?: return@forEach
                val comparison = compareStagedHistoryEvent(onDisk, pendingEvents::sameEvent) { pendingEvents.encode(event, mapper) }
                if (comparison == StagedHistoryEventComparison.Matches) return@forEach
                val versionUnreadable = comparison is StagedHistoryEventComparison.StoredUnreadable && pendingEvents.isVersionUnreadable(comparison.error)
                if (!versionUnreadable) gaps[matchId] = minOf(gaps[matchId] ?: event.sequence, event.sequence)
                blocked += matchId
                validatedThrough.remove(matchId)
                val problem = matchId to event.sequence
                eventProblems += problem
                val firstReport = problem !in reportedEventProblems
                when (comparison) {
                    is StagedHistoryEventComparison.EncodingFailed -> {
                        lastArchiveError = "History event could not be encoded for comparison with SQLite content"
                        if (firstReport) {
                            logger.error(
                                message = "History event could not be encoded for comparison with SQLite content for match $matchId at sequence ${event.sequence}",
                                cause = comparison.error,
                            )
                        }
                    }
                    is StagedHistoryEventComparison.StoredUnreadable -> {
                        lastArchiveError = "History event in SQLite could not be read for comparison"
                        if (firstReport) {
                            logger.error("History event in SQLite could not be read for comparison for match $matchId at sequence ${event.sequence}", comparison.error)
                        }
                    }
                    StagedHistoryEventComparison.Conflicts -> {
                        lastArchiveError = "History event identity conflicts with SQLite content"
                        if (firstReport) {
                            logger.error("History event identity conflicts with SQLite content for match $matchId at sequence ${event.sequence}")
                        }
                    }
                    StagedHistoryEventComparison.Matches -> Unit
                }
            }
        }
        database.recordGaps(gaps)
        blockedMatchIds = blocked
        warnedOrphanMatchIds = orphans
        reportedEventProblems = eventProblems
        return database.readGaps()
    }

    /**
     * 解碼驗證一場尚未驗證過的待寫事件。無法讀取的事件禁止寫入該場；內容損壞的記為缺口，只因版本讀不懂的不記缺口，讓讀得懂的版本
     * 之後仍可封存。
     *
     * 只讀取高於已驗證序號的事件。全部成功且從 1 起連續時推進已驗證的序號，否則移除該場的已驗證紀錄，下次重新完整解碼。
     *
     * @param database 目前連線的資料庫。
     * @param matchId 場次識別字串。
     * @param summary 該場待寫序號摘要。
     * @param gaps 收集每場最早缺口的可變索引。
     * @param blocked 收集不可安全繼續寫入的場次。
     */
    private suspend fun validatePayloads(
        database: SqliteHistoryStore,
        matchId: String,
        summary: PendingSequenceSummary,
        gaps: MutableMap<String, Long>,
        blocked: MutableSet<String>,
    ) {
        val validated = validatedThrough[matchId] ?: 0L
        if (summary.last <= validated) return
        var contiguousThrough = validated
        var failed = false
        database.readPendingAfter(matchId, validated).forEach { record ->
            try {
                pendingEvents.decode(record, mapper)
                if (!failed && record.sequence == contiguousThrough + 1) contiguousThrough = record.sequence
            } catch (error: Exception) {
                failed = true
                blocked += matchId
                if (pendingEvents.isVersionUnreadable(error)) {
                    lastArchiveError = "History event uses a version this MahjongCraft cannot read"
                    logger.error(
                        message = "History event for match $matchId at sequence ${record.sequence} uses a version this MahjongCraft cannot read; the match is kept and not recorded",
                        cause = error,
                    )
                } else {
                    gaps[matchId] = minOf(gaps[matchId] ?: record.sequence, record.sequence)
                    lastArchiveError = "History event payload validation failed"
                    logger.error("History event payload validation failed for match $matchId at sequence ${record.sequence}", error)
                }
            }
        }
        if (failed) validatedThrough.remove(matchId) else validatedThrough[matchId] = contiguousThrough
    }

    /**
     * 將已返回房間且無待寫事件的完整對局封存。單場失敗不阻止其他場次。
     *
     * @param database 目前連線的資料庫。
     * @param snapshot 權威狀態。
     * @param scanAllPending 為 true 時讀出資料庫所有待寫事件找出可封存的場次，用於開啟資料庫時。為 false 時只讀取已有
     *   終局紀錄（權威狀態或資料庫）的場次，用於連線期間。兩者的封存條件相同。
     * @param onArchived 接收每一場完成的封存。
     * @return 封存的場數。
     */
    suspend fun archiveReady(
        database: SqliteHistoryStore,
        snapshot: AuthoritativeStateSnapshot,
        scanAllPending: Boolean,
        onArchived: (HistoryArchiveRecord) -> Unit = {},
    ): Int {
        val staged = snapshot.historyRecordingState.pendingEvents.mapTo(mutableSetOf()) { it.matchId.toString() }
        val active = snapshot.games.values.mapTo(mutableSetOf()) { it.matchId.toString() } +
            snapshot.historyRecordingState.transfersByMatchId.keys.map { it.toString() }
        val gaps = database.readGaps().keys
        val stopped = database.readRecordingStops().keys
        val archived = database.readReplayIds() + database.readTombstones()
        var completed = 0
        val pendingByMatch = if (scanAllPending) {
            database.readAllPending().groupBy(PendingHistoryRecord::matchId)
        } else {
            val ended = database.readTerminalIds() + snapshot.historyRecordingState.terminalByMatchId.keys.map { it.toString() }
            buildSet {
                addAll(ended)
                removeAll(staged)
                removeAll(active)
                removeAll(gaps)
                removeAll(stopped)
                removeAll(archived)
            }.associateWith { database.readPending(it) }.filterValues { it.isNotEmpty() }
        }
        pendingByMatch.forEach { (matchId, records) ->
            if (matchId in staged || matchId in active || matchId in gaps || matchId in stopped || matchId in archived) return@forEach
            try {
                val events = records.map { record -> pendingEvents.decode(record, mapper) }
                if (events.lastOrNull()?.fact !is HistoryFact.ReturnedToRoom) return@forEach
                val archive = buildArchive(events, encodeVerifiedReplay(events))
                if (database.archive(archive)) {
                    completed++
                    onArchived(archive)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                lastArchiveError = error.message ?: "History archive validation failed"
                logger.error("History match $matchId could not be archived; original events were retained", error)
            }
        }
        return completed
    }

    /**
     * 把一場事件編碼成 Replay 文件，並確認事件完整、文件讀得回來。
     *
     * @param events 同一場對局依序號排列的事件。
     * @return 封存時寫入的 Replay 文件。
     * @throws IllegalStateException 事件不從第 1 筆起連續、沒有以返回房間結束，或文件讀不回來時。
     */
    private suspend fun encodeVerifiedReplay(events: List<HistoryOutboxEvent>): JsonObject {
        check(events.first().sequence == 1L && events.zipWithNext().all { (a, b) -> a.sequence + 1 == b.sequence }) { "History event sequence is incomplete" }
        check(events.last().fact is HistoryFact.ReturnedToRoom) { "History match does not end with the return to the room" }
        val replay = encodeReplay(events)
        CompactReplayCodec.decodeCompact(replay)
        requireReadable(replay, events.first().matchId)
        return replay
    }

    /**
     * 用查詢時的讀取方式重建整份牌譜，確認所有牌與座位參照都讀得回來。
     *
     * 封存前就找出編碼錯誤，不讓錯誤的參照留到有人查詢時才發現；讀不回來的場次保留原始事件。
     *
     * @param replay 準備封存的 Replay 文件。
     * @param matchId 對局 ID。
     * @throws IllegalStateException 讀不回來時。
     */
    private suspend fun requireReadable(replay: JsonObject, matchId: Uuid) {
        val result = readWholeReplay(replay, matchId)
        check(result is ReplayReadResult.Success) { "Replay cannot be read back: ${(result as ReplayReadResult.Failure).error}" }
    }

    /**
     * 用查詢時的讀取方式讀完整份牌譜。
     *
     * 一次讀完整份會累積每個位置的重建工作，所以不套用 [replayReadLimits] 的工作量上限，其餘上限照常檢查。
     *
     * @param replay Replay 文件。
     * @param matchId 文件應該屬於的對局 ID。
     * @return 讀得完時為成功，否則為失敗原因。
     */
    private suspend fun readWholeReplay(replay: JsonObject, matchId: Uuid): ReplayReadResult<Unit> = CompactReplayRoundReader(registries.componentViews, replayReadLimits.copy(maxWorkUnits = Long.MAX_VALUE)).readAll(replay, matchId)

    /**
     * 把一場完整的事件編碼成封存用的 Replay 文件。
     *
     * 交易中的中間段落可以捨棄：含中間段落的文件超過讀取上限（[replayReadLimits] 與查詢時讀取的位元組上限
     * [replayQueryBytes]）時，改存不含中間段落的文件，已結束的場次不會因為中間段落無法讀取。
     *
     * @param events 同一場對局依序號排列的完整事件。
     * @return 封存時寫入的 Replay 文件。
     */
    fun encodeReplay(events: List<HistoryOutboxEvent>): JsonObject {
        val withFrames = encodeReplay(events, includeStepFrames = true)
        val readable = persistenceJson.encodeToString(JsonObject.serializer(), withFrames).encodeToByteArray().size <= replayQueryBytes &&
            runCatching { CompactReplayCodec.visitRounds(withFrames, IgnoredRounds, replayReadLimits) }.isSuccess
        if (readable) return withFrames
        logger.warn("History match ${events.first().matchId} exceeds the replay read limits with its step frames; archiving it without them")
        return encodeReplay(events, includeStepFrames = false)
    }

    /**
     * 把一場完整的事件編碼成 Replay 文件。
     *
     * @param events 同一場對局依序號排列的完整事件。
     * @param includeStepFrames 是否保存交易中的中間段落。
     * @return Replay 文件。
     */
    private fun encodeReplay(events: List<HistoryOutboxEvent>, includeStepFrames: Boolean): JsonObject = CompactReplayCodec.encodeCompact(
        events = events,
        mapper = mapper,
        registries = registries,
        presentationNotes = presentationNotes,
        includeStepFrames = includeStepFrames,
    )

    /** 只檢查文件能否在讀取上限內走完，不保留內容。 */
    private object IgnoredRounds : ReplayRoundVisitor {
        override fun round(number: Int, openingTileTypes: List<Int>, initial: JsonElement) = Unit

        override fun transaction(transaction: DecodedReplayTransaction) = Unit
    }

    /**
     * 從開局、換局、終局事實建立可查閱摘要，不猜測不存在的維度位置。
     *
     * @param events 已驗證完整且依序排列的單場歷史事實。
     * @param replay 已完成編碼與解碼驗證的 Replay。
     * @return 包含規則排名投影與局級時間的原子封存資料。
     */
    private fun buildArchive(events: List<HistoryOutboxEvent>, replay: JsonObject): HistoryArchiveRecord {
        val start = events.first()
        val opening = start.fact as HistoryFact.MatchStarted
        val completion = events.first { it.fact is HistoryFact.MatchCompleted }
        val completionFact = completion.fact as HistoryFact.MatchCompleted
        val rounds = mutableListOf<HistoryRoundRecord>()
        events.forEach { event ->
            when (event.fact) {
                is HistoryFact.MatchStarted, is HistoryFact.RoundStarted -> rounds += HistoryRoundRecord(rounds.size + 1, event.occurredAtEpochMillis, null)
                is HistoryFact.RoundCompleted -> {
                    val last = rounds.last()
                    rounds[rounds.lastIndex] = last.copy(endedAtEpochMillis = event.occurredAtEpochMillis)
                }
                else -> Unit
            }
        }
        val players = opening.tableState.players.sortedBy { it.initialSeatIndex }.map {
            HistoryParticipantRecord(
                seatIndex = it.initialSeatIndex,
                playerId = it.id.toString(),
                aiStrategyId = opening.aiPlayerStrategyKeys[it.id],
                characterAppearance = appearanceFor(start.matchId, it.id),
            )
        }
        val projectedResults = HistoryResultProjector.project(events).associateBy { it.playerId.toString() }
        val participantResults = players.map { participant ->
            val projected = projectedResults[participant.playerId]
            HistoryParticipantResultRecord(
                seatIndex = participant.seatIndex,
                finalScore = projected?.finalScore ?: completionFact.finalScoresByPlayerId[parseCanonicalUuid(participant.playerId)],
                finalRank = projected?.finalRank,
            )
        }
        return HistoryArchiveRecord(
            matchId = start.matchId.toString(),
            tableId = start.venueId.toString(),
            ruleId = moduleRegistry.getModule(opening.tableState.config).id,
            dimensionId = venueDimension(start.venueId),
            startedAtEpochMillis = start.occurredAtEpochMillis,
            endedAtEpochMillis = completion.occurredAtEpochMillis,
            participants = players,
            rounds = rounds,
            replayPayload = persistenceJson.encodeToString(JsonObject.serializer(), replay),
            participantResults = participantResults,
        )
    }
}

/** 待寫佇列中的事件與資料庫中同一序號內容的比對結果。 */
internal sealed interface StagedHistoryEventComparison {
    /** 內容相同。 */
    data object Matches : StagedHistoryEventComparison

    /** 內容不同。 */
    data object Conflicts : StagedHistoryEventComparison

    /**
     * 待寫事件無法編碼，無法比對。
     *
     * @property error 編碼時的例外。
     */
    data class EncodingFailed(val error: Exception) : StagedHistoryEventComparison

    /**
     * 資料庫中的內容無法讀取，例如版本較新，無法比對。
     *
     * @property error 讀取時的例外。
     */
    data class StoredUnreadable(val error: Exception) : StagedHistoryEventComparison
}

/**
 * 把待寫事件編碼後與資料庫中同一序號的資料列比對。編碼失敗、資料庫內容無法讀取與內容不同分開回報。
 *
 * @param stored 資料庫中同一序號的資料列。
 * @param sameEvent 判斷兩筆資料列是否為同一事件，例如 [PendingHistoryEvents.sameEvent]。
 * @param encode 編碼待寫事件。
 * @return 比對結果。
 */
internal fun compareStagedHistoryEvent(
    stored: PendingHistoryRecord,
    sameEvent: (PendingHistoryRecord, PendingHistoryRecord) -> Boolean,
    encode: () -> PendingHistoryRecord,
): StagedHistoryEventComparison {
    val encoded = try {
        encode()
    } catch (error: Exception) {
        return StagedHistoryEventComparison.EncodingFailed(error)
    }
    return try {
        if (sameEvent(stored, encoded)) StagedHistoryEventComparison.Matches else StagedHistoryEventComparison.Conflicts
    } catch (error: Exception) {
        StagedHistoryEventComparison.StoredUnreadable(error)
    }
}

/**
 * 由資料庫事件與待寫佇列事件的序號聯集，推出一場的最早缺口。待寫事件可能剛好補足資料庫的缺口。
 *
 * - 彙總已證明資料庫序號正好是 1..最大序號時，不需要逐一列出資料庫序號。否則由 [persistedSequences] 提供完整清單。
 * - 缺口判定涵蓋到權威存檔已指派的最後一個序號為止。
 *
 * @param summary 資料庫序號彙總。資料庫沒有這場的事件時為 null。
 * @param persistedSequences 資料庫序號清單。[summary] 已證明從 1 起連續時為 null。
 * @param stagedSequences 待寫佇列中的序號。
 * @param nextSequence 權威存檔的下一個序號。
 * @return 最早缺少的序號。沒有缺口時為 null。
 */
internal fun firstMissingSequence(
    summary: PendingSequenceSummary?,
    persistedSequences: List<Long>?,
    stagedSequences: List<Long>,
    nextSequence: Long,
): Long? {
    val provenThrough = if (persistedSequences == null && summary != null) summary.last else 0L
    val listed = (persistedSequences.orEmpty() + stagedSequences).filter { it > provenThrough }.distinct().sorted()
    var expected = provenThrough + 1
    listed.forEach { sequence -> if (sequence == expected) expected++ }
    val highest = maxOf(summary?.last ?: 0L, stagedSequences.maxOrNull() ?: 0L, nextSequence - 1)
    return expected.takeIf { it <= highest }
}

/**
 * 把一筆待寫事件編碼成寫進資料庫的紀錄。
 *
 * @param event 權威待寫佇列中的事件。
 * @return 帶有目前版本內容的紀錄。
 */
fun HistoryRecordingPersistenceMapper.encodePendingRecord(event: HistoryOutboxEvent): PendingHistoryRecord = PendingHistoryEvents().encode(event, this)
