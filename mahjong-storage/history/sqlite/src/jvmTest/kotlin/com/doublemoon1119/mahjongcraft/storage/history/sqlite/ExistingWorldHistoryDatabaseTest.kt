package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryStoredMatchState
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.archive.readReplayIds
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.query.SqliteHistoryMatchOutcome
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.query.SqliteHistoryQuery
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.query.SqliteHistorySortDirection
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.query.SqliteHistorySortField
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.query.readCharacterAppearances
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.query.readHistoryQueryPage
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.writer.readPending
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.nio.file.Files
import java.nio.file.Path
import java.util.Base64
import java.util.zip.GZIPInputStream
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 驗證既有世界存檔中的牌譜資料庫仍可讀取。
 *
 * 樣本是一個已封存一場完整對局的資料庫：對局 ID 為 [MATCH_ID]、牌桌 ID 為 [TABLE_ID]，第一位玩家由電腦控制，四位玩家都
 * 保存了角色外觀 [APPEARANCE]。資料庫檔案的格式、存檔中的相對位置與壓縮方式都必須與現行程式寫出的相同。
 */
class ExistingWorldHistoryDatabaseTest {
    /** 已封存的對局、統計、角色外觀與 Replay 都讀得到，沒有殘留的待寫事件。 */
    @Test
    fun `archived match of an existing world stays readable`() {
        val path = extractFixture()
        val database = SqliteHistoryStore.open(path)
        try {
            assertEquals(setOf(MATCH_ID), database.readReplayIds())
            assertEquals(HistoryStoredMatchState.COMPLETED, database.readStatistics().matchStates[MATCH_ID])
            assertEquals(List(4) { APPEARANCE }, database.readCharacterAppearances(MATCH_ID).values.toList())
            assertTrue(database.readPending(MATCH_ID).isEmpty())

            val page = database.readHistoryQueryPage(
                query = SqliteHistoryQuery(
                    playerId = null,
                    includeAll = true,
                    sortField = SqliteHistorySortField.ENDED_AT,
                    sortDirection = SqliteHistorySortDirection.DESC,
                    pageSize = 20,
                ),
            )
            assertEquals(1, page.totalCount)
            val entry = page.entries.single()
            assertEquals(MATCH_ID, entry.matchId)
            assertEquals(TABLE_ID, entry.tableId)
            assertEquals(SqliteHistoryMatchOutcome.COMPLETED, entry.outcome)
        } finally {
            database.close()
        }
        val replay = Json.parseToJsonElement(readStoredReplay(path, MATCH_ID))
        assertTrue(replay is JsonObject && replay.isNotEmpty())
    }

    /**
     * 把壓縮成 Base64 的樣本還原成世界存檔中的資料庫檔案。
     *
     * @return 暫存世界資料夾中的 `mahjongcraft/history.sqlite`。
     */
    private fun extractFixture(): Path {
        val resource = checkNotNull(javaClass.classLoader.getResourceAsStream(FIXTURE)) { "Missing fixture $FIXTURE" }
        val encoded = resource.bufferedReader().use { it.readText() }.filterNot(Char::isWhitespace)
        val bytes = GZIPInputStream(Base64.getDecoder().decode(encoded).inputStream()).use { it.readBytes() }
        val path = createTempDirectory("mahjongcraft-existing-world-").resolve("mahjongcraft").resolve("history.sqlite")
        Files.createDirectories(path.parent)
        Files.write(path, bytes)
        return path
    }

    private companion object {
        /** 樣本資料庫的 classpath 位置，內容先以 gzip 壓縮再轉成 Base64。 */
        const val FIXTURE = "existing-world/history.sqlite.gz.base64"

        /** 樣本中已封存的對局。 */
        const val MATCH_ID = "00000000-0000-4000-8000-0000000000b1"

        /** 樣本對局的牌桌。 */
        const val TABLE_ID = "00000000-0000-4000-8000-0000000000a1"

        /** 樣本中每位玩家保存的角色外觀文字。 */
        const val APPEARANCE = """{"character":"tile_mascot"}"""
    }
}
