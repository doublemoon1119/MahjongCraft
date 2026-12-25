package com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.TableStep
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.TableStepEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.model.TileReplacementRemoval
import com.doublemoon1119.mahjongcraft.flow.common.game.model.TileReplacementRound
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.table.TileReplacementRounds
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證規則補牌時共用的順序、手牌整理與紀錄轉換。 */
class TileReplacementFlowTest {
    /** 四位玩家，每位手上一張牌，摸牌位也有一張。 */
    private val players = Wind.entries.map { wind ->
        FakeMahjongPlayerFactory.create(wind, hand = Hand(tiles = listOf(tile()), lastDrawn = tile()))
    }

    /** 莊家是第三位玩家的桌況。 */
    private val table = FakeTableStateFactory.create(players = players, dealerPlayerId = players[2].id)

    /** 莊家不是第一位時，從莊家開始並繞回前面的玩家。 */
    @Test
    fun `the opening order starts from the dealer and wraps around`() {
        assertEquals(listOf(2, 3, 0, 1).map { players[it].id }, TileReplacementFlow.openingOrder(table))
    }

    /** 閒家摸牌位的牌接到立牌最右邊，莊家的摸牌位不變。 */
    @Test
    fun `opening replacements join every hand except the dealer's`() {
        val settled = TileReplacementFlow.withOpeningReplacementsStanding(table)

        assertEquals(players[2].hand, settled.players[2].hand)
        listOf(0, 1, 3).forEach { index ->
            val before = players[index].hand
            assertEquals(before.copy(tiles = before.tiles + listOfNotNull(before.lastDrawn), lastDrawn = null), settled.players[index].hand)
        }
    }

    /** 每次移出宣告一次，不論移出幾張。補牌沒有宣告，順序與桌況都照原樣。 */
    @Test
    fun `each removal is declared once and replacements are not`() {
        val replacedTable = table.copy(comboCount = 1)
        val steps = listOf(
            TileReplacementRounds.Step.SetAside(players[2].id, listOf(tile(), tile()), table, round = 1),
            TileReplacementRounds.Step.Replaced(players[2].id, listOf(tile(), tile()), replacedTable, round = 1),
        )

        assertEquals(
            expected = listOf(
                TableStep(table, listOf(TableStepEvent.ActionDeclared(players[2].id, GameAction.Pass))),
                TableStep(replacedTable, emptyList()),
            ),
            actual = TileReplacementFlow.toTableSteps(steps, GameAction.Pass),
        )
    }

    /** 紀錄依輪次與處理順序排列，只列出移出的牌。 */
    @Test
    fun `history rounds list only the tiles set aside`() {
        val removed = List(4) { tile() }
        val steps = listOf(
            TileReplacementRounds.Step.SetAside(players[2].id, removed.take(2), table, round = 1),
            TileReplacementRounds.Step.Replaced(players[2].id, listOf(tile(), tile()), table, round = 1),
            TileReplacementRounds.Step.SetAside(players[0].id, listOf(removed[2]), table, round = 1),
            TileReplacementRounds.Step.SetAside(players[2].id, listOf(removed[3]), table, round = 2),
        )

        assertEquals(
            expected = listOf(
                TileReplacementRound(
                    round = 1,
                    removals = listOf(
                        TileReplacementRemoval(players[2].id, removed.take(2).map { it.id }),
                        TileReplacementRemoval(players[0].id, listOf(removed[2].id)),
                    ),
                ),
                TileReplacementRound(round = 2, removals = listOf(TileReplacementRemoval(players[2].id, listOf(removed[3].id)))),
            ),
            actual = TileReplacementFlow.toReplacementRounds(steps),
        )
        assertEquals(emptyList(), TileReplacementFlow.toReplacementRounds(steps.filterIsInstance<TileReplacementRounds.Step.Replaced>()))
    }

    /**
     * 建立一張一般牌。
     *
     * @return 一筒。
     */
    private fun tile(): IdentifiedTile = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 1))
}
