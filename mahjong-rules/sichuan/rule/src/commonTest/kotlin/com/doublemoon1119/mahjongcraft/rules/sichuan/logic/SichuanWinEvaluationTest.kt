package com.doublemoon1119.mahjongcraft.rules.sichuan.logic

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring.SichuanFanType
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 和牌當下情境的判斷：天和與地和只算每位玩家的第一次和牌。 */
class SichuanWinEvaluationTest {
    /** 莊家第一次摸牌就自摸是天和。 */
    @Test
    fun `the dealer's first self-draw is a heavenly win`() {
        assertTrue(SichuanFanType.HEAVENLY_WIN in openingFans(actions = listOf(GameAction.Draw)))
    }

    /** 血流成河自摸後繼續摸打，沒有捨牌就再自摸，不再算天和。 */
    @Test
    fun `a second self-draw after an earlier self-draw is not a heavenly win`() {
        val fans = openingFans(actions = listOf(GameAction.Draw, GameAction.Tsumo, GameAction.Draw))
        assertFalse(SichuanFanType.HEAVENLY_WIN in fans)
    }

    /** 搶先和了別人的牌之後才第一次自摸，也不算地和。 */
    @Test
    fun `a self-draw after an earlier ron is not an earthly win`() {
        val fans = openingFans(actions = listOf(GameAction.Ron(Uuid.random()), GameAction.Draw), dealer = false)
        assertFalse(SichuanFanType.EARTHLY_WIN in fans)
        assertFalse(SichuanFanType.HEAVENLY_WIN in fans)
    }

    /**
     * 開啟天和、地和時，受測玩家以 1112345678999 萬自摸 5 萬的番種。
     *
     * @param actions 受測玩家這張牌之前的動作。
     * @param dealer 受測玩家是不是莊家。
     * @return 和牌的番種。
     */
    private fun openingFans(actions: List<GameAction>, dealer: Boolean = true): List<SichuanFanType> {
        val subject: MahjongPlayer = SichuanTestTables.player(
            wind = Wind.SOUTH,
            hand = Hand(tiles = SichuanTestTables.characters(1, 1, 1, 2, 3, 4, 5, 6, 7, 8, 9, 9, 9)),
        ).copy(actionHistory = actions)
        val base = SichuanTestTables.table(subject)
        val table = base.copy(dealerPlayerId = if (dealer) subject.id else base.players.first().id)
        val result = SichuanWinEvaluation(SichuanRuleConfig(heavenlyAndEarthlyWins = true)).evaluate(
            tableState = table,
            player = subject,
            winningTile = SichuanTestTables.tile(Tile.Suit.Character, 5),
            discarderId = null,
            isRobbingKan = false,
        )
        assertTrue(result.isWinningHand)
        return result.fans.map { it.type }
    }
}
