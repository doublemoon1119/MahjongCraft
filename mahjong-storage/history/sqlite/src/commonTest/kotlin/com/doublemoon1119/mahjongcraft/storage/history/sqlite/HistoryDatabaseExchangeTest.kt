package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryQueryAccess
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryQueryResult
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryQueryScope
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryReplayIdentity
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundPosition
import com.doublemoon1119.mahjongcraft.format.persistence.core.persistenceJson
import com.doublemoon1119.mahjongcraft.format.persistence.history.HistoryRecordingPersistenceMapper
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.CompactReplayRoundReader
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayReadResult
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.parseBoundedReplayJson
import com.doublemoon1119.mahjongcraft.format.testing.FormatContractFiles
import com.doublemoon1119.mahjongcraft.rules.testing.bundledPersistenceRegistries
import com.doublemoon1119.mahjongcraft.storage.common.testing.createTestDirectory
import com.doublemoon1119.mahjongcraft.storage.common.testing.resolve
import com.doublemoon1119.mahjongcraft.storage.common.testing.writeFile
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.uuid.Uuid

/** 驗證牌譜資料庫可以在平台之間交換：每個平台都打得開 JVM 與 Node 寫出的資料庫。 */
class HistoryDatabaseExchangeTest {
    /** JVM 寫出的資料庫：封存的牌譜每一局都讀得到，另一場對局的待寫事件也能還原。 */
    @Test
    fun `a database written on the JVM opens on every platform`() = runTest {
        val database = openSample("samples/history-database.sqlite")
        assertReplayReadable(database, roundCount = 4)

        val pending = database.readAllPending()
        assertEquals(1, pending.map { it.matchId }.distinct().size)
        val mapper = HistoryRecordingPersistenceMapper(bundledPersistenceRegistries())
        pending.forEach { PendingHistoryEvents().decode(it, mapper) }
        database.close()
    }

    /** Node 寫出的資料庫：封存的牌譜每一局都讀得到，沒有殘留的待寫事件。 */
    @Test
    fun `a database written on Node opens on every platform`() = runTest {
        val database = openSample(NODE_DATABASE)
        assertReplayReadable(database, roundCount = 2)

        assertEquals(emptyList(), database.readAllPending())
        database.close()
    }

    /**
     * 以這個平台的正式連線開啟一份範例的複本。
     *
     * @param sample 範例相對於格式檔資料夾的路徑。
     * @return 已開啟的資料庫。
     */
    private suspend fun openSample(sample: String): SqliteHistoryStore {
        val path = createTestDirectory("mahjongcraft-history-exchange-").resolve("history.sqlite")
        writeFile(path, FormatContractFiles.read(sample))
        return openHistory(path)
    }

    /**
     * 資料庫唯一的牌譜可以經由公開的查詢讀出每一局的事件與最後的桌況，每個位置也都讀得回來。
     *
     * @param database 已開啟的資料庫。
     * @param roundCount 牌譜的局數。
     */
    private suspend fun assertReplayReadable(database: SqliteHistoryStore, roundCount: Int) {
        val matchId = database.readReplayIds().single()
        val payload = assertIs<HistoryReplayPayloadRead.Found>(database.readReplayPayload(matchId, HISTORY_REPLAY_QUERY_BYTES)).payload
        val document = persistenceJson.decodeFromString(JsonObject.serializer(), payload)
        val reader = CompactReplayRoundReader(bundledPersistenceRegistries().componentViews)
        val id = Uuid.parse(matchId)
        (1..roundCount).forEach { round ->
            val events = database.query(id, read = { reader.readEvents(it, id, round, 0, 1) }, identity = { it.identity })
            val last = HistoryRoundPosition.AfterTransaction(events.transactionCount - 1)
            val state = database.query(id, read = { reader.readState(it, id, round, last) }, identity = { it.identity })
            assertEquals(last, state.position)
        }
        assertIs<ReplayReadResult.Success<*>>(reader.readAll(document, id))
    }

    /**
     * 以管理員身分經由公開查詢的檢查與上限讀取一局。
     *
     * @param matchId 對局識別碼。
     * @param read 要讀取的內容。
     * @param identity 讀到的內容所屬的對局與參與者。
     * @return 讀到的內容。
     */
    private suspend fun <T> SqliteHistoryStore.query(matchId: Uuid, read: suspend (JsonObject) -> ReplayReadResult<T>, identity: (T) -> HistoryReplayIdentity): T {
        val result = readAuthorizedHistoryRound(
            database = this,
            access = HistoryQueryAccess(Uuid.random(), isAdministrator = true),
            policy = historySettings().query,
            matchId = matchId,
            scope = HistoryQueryScope.ALL,
            excluded = emptySet(),
            parse = { parseBoundedReplayJson(it) },
            read = read,
            identity = identity,
        )
        return assertIs<HistoryQueryResult.Success<T>>(result).value
    }
}

/** Node 寫出的資料庫範例。 */
internal const val NODE_DATABASE: String = "samples/node-history-database.sqlite"
