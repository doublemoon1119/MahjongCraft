package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryOutboxEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryQueryAccess
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryQueryErrorCode
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryQueryLimits
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryQueryResult
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryQueryScope
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundPosition
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundState
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryManagementResult
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryRetentionCoordinator
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.format.persistence.history.HistoryRecordingPersistenceMapper
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.CompactReplayCodec
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayPresentationNotes
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDiscardPile
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.testing.bundledPersistenceRegistries
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.Slf4jStorageLog
import com.doublemoon1119.mahjongcraft.testing.flow.time.ManualTimeSource
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import java.nio.file.Path
import java.sql.DriverManager
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Duration
import kotlin.uuid.Uuid

/** 以正式 encoder、SQLite、writer 與 reader 驗證單局查詢接線及 session 失效。 */
class HistoryRoundQueryIntegrationTest {
    /** 真實 compact Replay 能查閱事件與初始桌況，detach 後舊 session 不再讀取。 */
    @Test
    fun `formal writer reads encoded rounds and rejects detached session`() = withArchivedMatch { writer, path, matchId, table, payload ->
        val session = writer.currentSessionId
        val access = HistoryQueryAccess(table.players.first().id, false)
        val page = assertIs<HistoryManagementResult.Success<*>>(writer.queryRoundEvents(access, matchId, HistoryQueryScope.OWN, 1, 0, 20, session))
        assertIs<HistoryQueryResult.Success<*>>(page.value)
        val state = writer.queryRoundStates(access, matchId, HistoryQueryScope.OWN, 1, HistoryRoundPosition.Initial, 1, session)
        val value = assertIs<HistoryQueryResult.Success<*>>(assertIs<HistoryManagementResult.Success<*>>(state).value)
        assertEquals(table.players.size, assertIs<List<*>>(value.value).filterIsInstance<HistoryRoundState>().single().players.size)
        assertIs<HistoryQueryResult.Success<*>>(
            value = assertIs<HistoryManagementResult.Success<*>>(writer.confirmRoundPublication(access, matchId, HistoryQueryScope.OWN, session)).value,
        )
        // 封存時只確認過上限內的數量，超出範圍的要求不讀取。
        listOf(0, HistoryQueryLimits.MAX_ROUND_STATES + 1).forEach { count ->
            val result = assertIs<HistoryManagementResult.Success<*>>(writer.queryRoundStates(access, matchId, HistoryQueryScope.OWN, 1, HistoryRoundPosition.Initial, count, session))
            assertEquals(HistoryQueryErrorCode.INVALID_REQUEST, assertIs<HistoryQueryResult.Failure>(result.value).error.code)
        }
        listOf(0, HistoryQueryLimits.MAX_REPLAY_PAGE_SIZE + 1).forEach { limit ->
            val result = assertIs<HistoryManagementResult.Success<*>>(writer.queryRoundEvents(access, matchId, HistoryQueryScope.OWN, 1, 0, limit, session))
            assertEquals(HistoryQueryErrorCode.INVALID_REQUEST, assertIs<HistoryQueryResult.Failure>(result.value).error.code)
        }
        // 同一場只改存放版本：每個讀取入口都回報讀不到，資料列保留。
        setReplayVersion(path, matchId, HistoryReplayPayloadCodec.FORMAT_VERSION + 1)
        val unsupportedEvents = assertIs<HistoryManagementResult.Success<*>>(writer.queryRoundEvents(access, matchId, HistoryQueryScope.OWN, 1, 0, 20, session))
        assertEquals(HistoryQueryErrorCode.NOT_AVAILABLE, assertIs<HistoryQueryResult.Failure>(unsupportedEvents.value).error.code)
        val unsupportedState = assertIs<HistoryManagementResult.Success<*>>(
            value = writer.queryRoundStates(access, matchId, HistoryQueryScope.OWN, 1, HistoryRoundPosition.Initial, 1, session),
        )
        assertEquals(HistoryQueryErrorCode.NOT_AVAILABLE, assertIs<HistoryQueryResult.Failure>(unsupportedState.value).error.code)
        assertEquals(
            expected = HistoryReplayDocumentRead.Unsupported(HistoryReplayPayloadCodec.FORMAT_VERSION + 1),
            actual = assertIs<HistoryManagementResult.Success<*>>(writer.replayDocument(matchId, Int.MAX_VALUE, checkNotNull(session))).value,
        )
        assertIs<HistoryManagementResult.Failed>(writer.readRuleSettings(matchId, Int.MAX_VALUE, session))
        assertEquals(payload, readStoredReplay(path, matchId.toString()))
        setReplayVersion(path, matchId, HistoryReplayPayloadCodec.FORMAT_VERSION)
        // 讀取完成後出現清理收據，最後公開確認必須拒絕先前已讀入的內容。
        DriverManager.getConnection("jdbc:sqlite:$path").use { connection ->
            connection.prepareStatement("INSERT INTO history_tombstone(match_id, pruned_at_epoch_millis, reason) VALUES (?, 3, 'test')").use {
                it.setString(1, matchId.toString())
                it.executeUpdate()
            }
        }
        val confirmation = assertIs<HistoryManagementResult.Success<*>>(writer.confirmRoundPublication(access, matchId, HistoryQueryScope.OWN, session))
        assertEquals(HistoryQueryErrorCode.NOT_AVAILABLE, assertIs<HistoryQueryResult.Failure>(confirmation.value).error.code)
        writer.detach()
        assertIs<HistoryManagementResult.SessionChanged>(writer.queryRoundStates(access, matchId, HistoryQueryScope.OWN, 1, HistoryRoundPosition.Initial, 1, session))
    }

    /** 每一種讀不到牌譜的原因各自回報，而且都沒有開局設定可用；內容完好時兩者都讀得到。 */
    @Test
    fun `each reason a stored replay cannot be read is reported on its own`() = withArchivedMatch { writer, path, matchId, table, payload ->
        val session = checkNotNull(writer.currentSessionId)

        suspend fun read(id: Uuid = matchId, maximumBytes: Int = Int.MAX_VALUE): Any? = assertIs<HistoryManagementResult.Success<*>>(writer.replayDocument(id, maximumBytes, session)).value

        assertEquals(HistoryReplayDocumentRead.Found(Json.parseToJsonElement(payload).jsonObject), read())
        assertEquals(table.config, assertIs<HistoryManagementResult.Success<GameConfig>>(writer.readRuleSettings(matchId, Int.MAX_VALUE, session)).value.ruleConfig)

        assertEquals(HistoryReplayDocumentRead.TooLarge, read(maximumBytes = 1))
        assertIs<HistoryManagementResult.Failed>(writer.readRuleSettings(matchId, 1, session))

        val unknownMatchId = Uuid.random()
        assertEquals(HistoryReplayDocumentRead.Missing, read(id = unknownMatchId))
        assertIs<HistoryManagementResult.Failed>(writer.readRuleSettings(unknownMatchId, Int.MAX_VALUE, session))

        setReplayPayload(path, matchId, payload.encodeToByteArray())
        assertEquals(HistoryReplayDocumentRead.Unreadable, read())
        assertIs<HistoryManagementResult.Failed>(writer.readRuleSettings(matchId, Int.MAX_VALUE, session))

        setReplayPayload(path, matchId, HistoryReplayPayloadCodec.compress("not a document"))
        assertEquals(HistoryReplayDocumentRead.Unparseable, read())
        assertIs<HistoryManagementResult.Failed>(writer.readRuleSettings(matchId, Int.MAX_VALUE, session))
    }

    /**
     * 以一場已封存的對局執行 [block]，結束後中斷 writer。
     *
     * @param block 依序收到已接上資料庫的 writer、資料庫檔案、場次、開局桌況與存入的牌譜文字。
     */
    private fun withArchivedMatch(block: suspend (HistoryOutboxWriter, Path, Uuid, TableState, String) -> Unit): Unit = runBlocking<Unit> {
        val registries = bundledPersistenceRegistries()
        val table = FakeRiichiTableStateFactory.create(players = List(2) { FakeMahjongPlayerFactory.create(discardPile = RiichiDiscardPile()) }, config = RiichiRuleConfig())
        val matchId = Uuid.random()
        val events = listOf(
            HistoryOutboxEvent(matchId, table.id, 1, 1L, 1L, 1L, null, HistoryFact.MatchStarted(table, GameFlowConfig(), emptyMap())),
            HistoryOutboxEvent(matchId, table.id, 1, 2L, 2L, 2L, null, HistoryFact.MatchCompleted("test:completed", table.players.associate { it.id to it.score }, emptyMap())),
        )
        val payload = CompactReplayCodec.encodeCompact(events, HistoryRecordingPersistenceMapper(registries), registries, ReplayPresentationNotes.NONE).toString()
        val path = createTempDirectory("history-round-integration-").resolve("history.sqlite")
        openHistory(path)
        insertStoredReplay(path = path, matchId = matchId.toString(), json = payload, createdAtEpochMillis = 2L)
        DriverManager.getConnection("jdbc:sqlite:$path").use { connection ->
            connection.prepareStatement("INSERT INTO history_match(match_id, table_id, rule_id, status, started_at_epoch_millis, ended_at_epoch_millis) VALUES (?, ?, 'mahjongcraft:riichi', 'COMPLETED', 1, 2)").use {
                it.setString(1, matchId.toString())
                it.setString(2, table.id.toString())
                it.executeUpdate()
            }
            table.players.forEach { player ->
                connection.prepareStatement("INSERT INTO history_participant(match_id, seat_index, player_id) VALUES (?, ?, ?)").use {
                    it.setString(1, matchId.toString())
                    it.setInt(2, player.initialSeatIndex)
                    it.setString(3, player.id.toString())
                    it.executeUpdate()
                }
            }
        }
        val writer = HistoryOutboxWriter(
            store = AuthoritativeStateStore(),
            registries = registries,
            dispatchers = QueryTestDispatchers,
            moduleRegistry = MahjongModuleRegistryImpl(),
            venueDimension = { null },
            presentationNotes = ReplayPresentationNotes.NONE,
            settings = { historySettings(retention = Duration.ZERO, includeAiMatches = true) },
            retentionCoordinator = HistoryRetentionCoordinator(historySettings().retention),
            log = Slf4jStorageLog,
            shutdownFlushTimeout = Duration.INFINITE,
            timeSource = ManualTimeSource(),
        )
        try {
            writer.attach(path)
            block(writer, path, matchId, table, payload)
        } finally {
            writer.detach()
        }
    }

    /**
     * 直接改寫一場 Replay 資料列存放的內容。
     *
     * @param path 歷史資料庫檔案位置。
     * @param matchId 對局 ID。
     * @param payload 新的存放內容。
     */
    private fun setReplayPayload(path: Path, matchId: Uuid, payload: ByteArray) {
        DriverManager.getConnection("jdbc:sqlite:$path").use { connection ->
            connection.prepareStatement("UPDATE history_replay SET payload = ? WHERE match_id = ?").use {
                it.setBytes(1, payload)
                it.setString(2, matchId.toString())
                check(it.executeUpdate() == 1) { "The replay row is missing" }
            }
        }
    }

    /**
     * 直接改寫一場 Replay 資料列記錄的存放版本。
     *
     * @param path 歷史資料庫檔案位置。
     * @param matchId 對局 ID。
     * @param version 新的存放版本。
     */
    private fun setReplayVersion(path: Path, matchId: Uuid, version: Int) {
        DriverManager.getConnection("jdbc:sqlite:$path").use { connection ->
            connection.prepareStatement("UPDATE history_replay SET format_version = ? WHERE match_id = ?").use {
                it.setInt(1, version)
                it.setString(2, matchId.toString())
                check(it.executeUpdate() == 1) { "The replay row is missing" }
            }
        }
    }

    /** 不依賴承載平台主迴圈的測試 dispatcher。 */
    private object QueryTestDispatchers : CoroutineDispatchers {
        /** 測試不操作平台物件，可直接接續主執行緒作業。 */
        override val main: CoroutineDispatcher = Dispatchers.Unconfined
        override val aiDecision: CoroutineDispatcher = Dispatchers.Unconfined
        override val aiDecisionParallelism = 1

        /** 使用正式背景 I/O 執行資料庫工作。 */
        override val io: CoroutineDispatcher = Dispatchers.IO

        /** 使用預設 dispatcher 執行計算。 */
        override val default: CoroutineDispatcher = Dispatchers.Default
    }
}
