package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.format.persistence.history.HistoryRecordingPersistenceMapper
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayPresentationNotes
import com.doublemoon1119.mahjongcraft.format.testing.FormatContractFiles
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.rules.testing.bundledPersistenceRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.storage.common.testing.SilentStorageLog
import com.doublemoon1119.mahjongcraft.storage.common.testing.createTestDirectory
import com.doublemoon1119.mahjongcraft.storage.common.testing.querySql
import com.doublemoon1119.mahjongcraft.storage.common.testing.readFile
import com.doublemoon1119.mahjongcraft.storage.common.testing.resolve
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/**
 * Node 寫出的牌譜資料庫範例，供 [HistoryDatabaseExchangeTest] 在每個平台打開。
 *
 * 內容描述改變時，以環境變數 `MAHJONGCRAFT_FORMAT_CONTRACTS_UPDATE=true` 執行這個模組的 `wasmJsNodeTest`，重新產生範例。
 */
class NodeHistoryDatabaseSampleTest {
    /** 以正式流程封存一場對局後，資料庫的內容與範例相同。 */
    @Test
    fun `an archived match written on Node matches its sample`() = runTest {
        val registries = bundledPersistenceRegistries()
        val mapper = HistoryRecordingPersistenceMapper(registries)
        val service = HistoryArchiveService(
            mapper = mapper,
            registries = registries,
            moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules),
            venueDimension = { null },
            presentationNotes = ReplayPresentationNotes.NONE,
            log = SilentStorageLog,
        )
        val path = createTestDirectory("mahjongcraft-history-node-sample-").resolve("history.sqlite")
        val database = openHistory(path)
        database.appendPendingBatch(completeMatchEvents(MATCH_ID, TABLE_ID).map { service.pendingEvents.encode(it, mapper) })
        assertEquals(1, service.archiveReady(database, AuthoritativeStateSnapshot(), scanAllPending = true))
        database.close()

        val description = DESCRIBED_QUERIES.map { (sql, columns) ->
            querySql(path, sql) { row -> (0 until columns).joinToString("\t") { row.getString(it) ?: "NULL" } }.joinToString("\n", prefix = "$sql\n", postfix = "\n")
        }.joinToString("\n")
        FormatContractFiles.assertDescribedBytes(
            bytesPath = NODE_DATABASE,
            actualBytes = readFile(path),
            descriptionPath = "samples/node-history-database.txt",
            actualDescription = description,
        )
    }

    private companion object {
        /** 範例對局的 ID。 */
        val MATCH_ID: Uuid = Uuid.parse("00000000-0000-4000-8000-0000000000c1")

        /** 範例對局的牌桌。 */
        val TABLE_ID: Uuid = Uuid.parse("00000000-0000-4000-8000-0000000000c2")

        /** 描述範例內容的查詢與欄位數。玩家與牌的 ID 每次不同，不列入。 */
        val DESCRIBED_QUERIES: List<Pair<String, Int>> = listOf(
            "SELECT name, sql FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' ORDER BY name" to 2,
            "SELECT match_id, format_version, typeof(payload) FROM history_replay" to 3,
        )
    }
}
