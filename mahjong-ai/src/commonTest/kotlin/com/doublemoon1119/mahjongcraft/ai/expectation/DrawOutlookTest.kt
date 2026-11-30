package com.doublemoon1119.mahjongcraft.ai.expectation

import com.doublemoon1119.mahjongcraft.ai.api.expectation.ExpectationParameters
import com.doublemoon1119.mahjongcraft.ai.expectation.ExpectationFixtures.player
import com.doublemoon1119.mahjongcraft.ai.expectation.ExpectationFixtures.table
import com.doublemoon1119.mahjongcraft.logic.table.TableStateSnapshot
import com.doublemoon1119.mahjongcraft.logic.table.Wind
import com.doublemoon1119.mahjongcraft.testing.logic.rules.riichi.toRiichiSnapshotForTests
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證剩餘輪數的估計：扣除王牌後平分給仍在局中的玩家，最多 64 輪。 */
class DrawOutlookTest {
    /** 依座位順序排列的四位玩家。 */
    private val players = listOf(player(Wind.EAST), player(Wind.SOUTH), player(Wind.WEST), player(Wind.NORTH))

    /** 牌山扣除王牌後的張數平分給四位玩家。不扣王牌時會得到較多輪數。 */
    @Test
    fun `the live wall is split among the players`() {
        val snapshot = snapshot(liveTiles = 40)

        assertEquals(40 + snapshot.config.reservedTileCount, snapshot.tileWall.tiles.size)
        assertEquals(10, ownDraws(snapshot))
        assertEquals(9, ownDraws(snapshot(liveTiles = 39)))
    }

    /** 已結束的玩家不再摸牌，牌山只平分給仍在局中的玩家。所有人都結束時以一人計算。 */
    @Test
    fun `players who have finished do not share the wall`() {
        val snapshot = snapshot(liveTiles = 39)

        assertEquals(13, ownDraws(snapshot.copy(finishedPlayerIds = setOf(players[0].id))))
        assertEquals(39, ownDraws(snapshot.copy(finishedPlayerIds = players.mapTo(mutableSetOf()) { it.id })))
    }

    /** 每人可摸的次數超過 64 輪時以 64 輪計算，少於 64 輪時不受影響。 */
    @Test
    fun `the draws stop at sixty four`() {
        assertEquals(63, ownDraws(snapshot(liveTiles = 63 * 4 + 3)))
        assertEquals(64, ownDraws(snapshot(liveTiles = 64 * 4)))
        assertEquals(64, ownDraws(snapshot(liveTiles = 64 * 4 + 3)))
        assertEquals(64, ownDraws(snapshot(liveTiles = 100 * 4)))
    }

    /**
     * 東家視角的桌況快照。
     *
     * @param liveTiles 牌山中扣除王牌後還能摸的張數。
     * @return 以日麻設定建立的快照。
     */
    private fun snapshot(liveTiles: Int): TableStateSnapshot = table(players, liveTiles = liveTiles).toRiichiSnapshotForTests(players[0].id)

    /**
     * 以預設參數估計的剩餘輪數。
     *
     * @param snapshot 要估計的桌況快照。
     * @return 估計使用的剩餘輪數。
     */
    private fun ownDraws(snapshot: TableStateSnapshot): Int = DrawOutlook.from(snapshot, ExpectationParameters.DEFAULT).ownDraws
}
