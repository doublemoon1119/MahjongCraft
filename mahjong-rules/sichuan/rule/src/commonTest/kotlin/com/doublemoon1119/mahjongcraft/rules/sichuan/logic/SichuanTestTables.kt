package com.doublemoon1119.mahjongcraft.rules.sichuan.logic

import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.component.ComponentSet
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TileWall
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanDiscardPile
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory

/** 四川麻將測試共用的牌張與桌況。 */
internal object SichuanTestTables {
    /** 測試桌況牌牆的張數。 */
    const val LIVE_TILES: Int = 20

    /**
     * 建立數牌。
     *
     * @param suit 花色。
     * @param value 點數。
     * @return 牌張。
     */
    fun tile(suit: Tile.Suit, value: Int): IdentifiedTile = FakeIdentifiedTileFactory.create(Tile.Numeric(suit, value))

    /**
     * 建立多張萬子。
     *
     * @param values 點數。
     * @return 牌張。
     */
    fun characters(vararg values: Int): List<IdentifiedTile> = values.map { tile(Tile.Suit.Character, it) }

    /**
     * 建立指定座位的玩家。
     *
     * @param wind 座位。
     * @param hand 手牌。
     * @param components 玩家規則資料。
     * @return 玩家。
     */
    fun player(
        wind: Wind,
        hand: Hand = Hand(),
        components: ComponentSet = ComponentSet.EMPTY,
    ): MahjongPlayer = FakeMahjongPlayerFactory.create(wind, hand = hand, discardPile = SichuanDiscardPile(), components = components)

    /**
     * 建立四人桌況，第二位是受測玩家。
     *
     * @param subject 受測玩家。
     * @param config 規則設定。
     * @param wallSize 牌牆剩餘張數。
     * @return 桌況。
     */
    fun table(
        subject: MahjongPlayer,
        config: SichuanRuleConfig = SichuanRuleConfig(),
        wallSize: Int = LIVE_TILES,
    ): TableState = FakeTableStateFactory.create(
        players = listOf(player(Wind.EAST), subject, player(Wind.WEST), player(Wind.NORTH)),
        config = config,
        tileWall = TileWall(List(wallSize) { tile(Tile.Suit.Dot, 9) }),
    )
}
