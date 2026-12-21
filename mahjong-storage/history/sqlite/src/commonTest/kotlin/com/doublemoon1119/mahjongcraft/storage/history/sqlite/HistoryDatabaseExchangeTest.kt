package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundPosition
import com.doublemoon1119.mahjongcraft.format.persistence.core.persistenceJson
import com.doublemoon1119.mahjongcraft.format.persistence.history.HistoryRecordingPersistenceMapper
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.CompactReplayRoundReader
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayReadLimits
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayReadResult
import com.doublemoon1119.mahjongcraft.format.testing.FormatContractFiles
import com.doublemoon1119.mahjongcraft.rules.testing.bundledPersistenceRegistries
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
        val path = createHistoryDirectory("mahjongcraft-history-exchange-").resolve("history.sqlite")
        writeFile(path, FormatContractFiles.read(sample))
        return openHistory(path)
    }

    /**
     * 資料庫唯一的牌譜可以照查詢的方式讀出每一局，每個位置也都讀得回來。
     *
     * @param database 已開啟的資料庫。
     * @param roundCount 牌譜的局數。
     */
    private suspend fun assertReplayReadable(database: SqliteHistoryStore, roundCount: Int) {
        val matchId = database.readReplayIds().single()
        val payload = assertIs<HistoryReplayPayloadRead.Found>(database.readReplayPayload(matchId, HISTORY_REPLAY_QUERY_BYTES)).payload
        val document = persistenceJson.decodeFromString(JsonObject.serializer(), payload)
        val reader = CompactReplayRoundReader(bundledPersistenceRegistries().componentViews)
        (1..roundCount).forEach { round ->
            assertIs<ReplayReadResult.Success<*>>(reader.readState(document, Uuid.parse(matchId), round, HistoryRoundPosition.Initial))
        }
        val wholeReader = CompactReplayRoundReader(bundledPersistenceRegistries().componentViews, ReplayReadLimits(maxWorkUnits = Long.MAX_VALUE))
        assertIs<ReplayReadResult.Success<*>>(wholeReader.readAll(document, Uuid.parse(matchId)))
    }
}

/** Node 寫出的資料庫範例。 */
internal const val NODE_DATABASE: String = "samples/node-history-database.sqlite"
