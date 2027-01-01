package com.doublemoon1119.mahjongcraft.storage.statistics.sqlite

import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailValue
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.MatchStatisticsEnding
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.MatchStatisticsUpdate
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsQuery
import com.doublemoon1119.mahjongcraft.format.persistence.registry.emptyPersistenceRegistries
import com.doublemoon1119.mahjongcraft.format.testing.FormatContractFiles
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.storage.common.testing.SilentStorageLog
import com.doublemoon1119.mahjongcraft.storage.common.testing.fileConnections
import kotlinx.coroutines.runBlocking
import kotlin.io.path.createTempDirectory
import kotlin.io.path.writeBytes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.uuid.Uuid

/** 已發布版本寫出的對局數據資料庫仍能讀取。資料庫由當時發布的程式寫出，不隨目前的格式更新。 */
class ReleasedStatisticsDatabaseTest {
    /** 0.4.1 記下的台灣麻將最大和牌能讀回牌面與花牌；當時還沒打完的對局打完後，之前記下的和牌也能讀回。 */
    @Test
    fun `largest wins with flower tiles recorded by 0_4_1 are readable`() = runBlocking<Unit> {
        val file = createTempDirectory("mahjongcraft-statistics-released-").resolve("statistics.sqlite")
        file.writeBytes(FormatContractFiles.read("samples/v0.4.1/match-statistics.sqlite"))
        val store = SqliteMatchStatisticsStore.open(fileConnections(file.toString()), emptyPersistenceRegistries().componentViews, SilentStorageLog)

        assertFlowerWin(store)
        store.record(
            update = MatchStatisticsUpdate(
                matchId = UNFINISHED_MATCH,
                ruleModuleId = RULE,
                revision = 9,
                ending = MatchStatisticsEnding.Completed(
                    roundCount = 1,
                    finalRanksByPlayerId = mapOf(PLAYER to 1),
                    finalScoresByPlayerId = mapOf(PLAYER to 0),
                    itemKinds = emptyMap(),
                ),
            ),
            committedAtEpochMillis = 10L,
        )
        assertEquals(2, store.readStatistics(PLAYER, QUERY).wonRoundCount)
        assertFlowerWin(store)
        store.close()
    }

    /**
     * 最大和牌的和牌張與詳細內容都是原本的花牌。
     *
     * @param store 已開啟的資料庫。
     */
    private suspend fun assertFlowerWin(store: SqliteMatchStatisticsStore) {
        val hand = assertNotNull(store.readStatistics(PLAYER, QUERY).recentLargestWin)
        assertEquals(flowerId("spring"), assertIs<Tile.Extension>(hand.winningTile?.tile).typeId.toString())
        val faces = assertIs<WinSettlementDetailValue.TileFaces>(hand.detailFields.single().value).faces
        assertEquals(listOf(flowerId("plum"), flowerId("bamboo")), faces.map { assertIs<Tile.Extension>(it.tile).typeId.toString() })
    }

    /**
     * 讀回的花牌識別碼。
     *
     * @param name 花牌名稱。
     * @return 完整識別碼。
     */
    private fun flowerId(name: String): String = "mahjongcraft:taiwan/$name"

    private companion object {
        /** 範例中的規則。 */
        const val RULE: String = "mahjongcraft:taiwan"

        /** 範例中的玩家。 */
        val PLAYER: Uuid = Uuid.parse("00000000-0000-0000-0000-000000000003")

        /** 範例中還沒打完的對局。 */
        val UNFINISHED_MATCH: Uuid = Uuid.parse("00000000-0000-0000-0000-000000000002")

        /** 查詢範例規則的全部對局。 */
        val QUERY: PlayerStatisticsQuery = PlayerStatisticsQuery(ruleModuleId = RULE)
    }
}
