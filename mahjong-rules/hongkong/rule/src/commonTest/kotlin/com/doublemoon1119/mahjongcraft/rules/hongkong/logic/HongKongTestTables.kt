package com.doublemoon1119.mahjongcraft.rules.hongkong.logic

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileTypeId
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.component.ComponentType
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.PlayerTileAreas
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TileWall
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongDiscardPile
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongPlayerTileAreaIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.scoring.meldOf
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.scoring.tilesOf
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory

/** 香港麻將測試共用的牌張與桌況。文字牌例的寫法與 [tilesOf] 相同。 */
internal object HongKongTestTables {
    /**
     * 建立多張牌。
     *
     * @param text 文字牌例。
     * @return 牌張。
     */
    fun tiles(text: String): List<IdentifiedTile> = tilesOf(text).map { FakeIdentifiedTileFactory.create(it) }

    /**
     * 建立一張牌。
     *
     * @param text 只有一張牌的文字牌例。
     * @return 牌張。
     */
    fun tile(text: String): IdentifiedTile = tiles(text).single()

    /**
     * 建立一張花牌。
     *
     * @param type 花牌的種類。
     * @return 牌張。
     */
    fun flower(type: TileTypeId): IdentifiedTile = FakeIdentifiedTileFactory.create(Tile.Extension(type))

    /**
     * 建立手牌。
     *
     * @param standing 立牌的文字牌例。
     * @param melds 副露的文字牌例。
     * @param drawn 摸牌位上的牌。
     * @return 手牌。
     */
    fun hand(
        standing: String,
        melds: List<String> = emptyList(),
        drawn: IdentifiedTile? = null,
    ): Hand = Hand(tiles = tiles(standing), melds = melds.map(::meldOf), lastDrawn = drawn)

    /**
     * 建立玩家。
     *
     * @param wind 座位。
     * @param hand 手牌。
     * @param discards 打出過的牌。
     * @param flowers 已亮出的花牌。
     * @param actions 本局做過的動作。
     * @return 玩家。
     */
    fun player(
        wind: Wind,
        hand: Hand = Hand(),
        discards: List<IdentifiedTile> = emptyList(),
        flowers: List<IdentifiedTile> = emptyList(),
        actions: List<GameAction> = emptyList(),
    ): MahjongPlayer = actions.fold(
        initial = FakeMahjongPlayerFactory.create(
            initialSeat = wind,
            hand = hand,
            discardPile = discards.fold(HongKongDiscardPile()) { pile, tile -> pile.discardTile(tile) },
            tileAreas = if (flowers.isEmpty()) PlayerTileAreas.EMPTY else PlayerTileAreas.EMPTY.withArea(HongKongPlayerTileAreaIds.FLOWERS, flowers),
        ),
    ) { player, action -> player.recordAction(action) }

    /**
     * 建立四人桌況，莊家坐東，沒有指定的座位手牌為空。
     *
     * @param players 指定的玩家。
     * @param config 規則設定。
     * @param wall 牌牆，依摸牌順序排列。
     * @param current 目前行動的座位。
     * @return 桌況。
     */
    fun table(
        vararg players: MahjongPlayer,
        config: HongKongRuleConfig = HongKongRuleConfig(),
        wall: List<IdentifiedTile> = tiles("99998888s"),
        current: Wind = Wind.EAST,
    ): TableState = FakeTableStateFactory.create(
        players = Wind.entries.map { wind -> players.firstOrNull { it.seatWind == wind } ?: player(wind) },
        config = config,
        tileWall = TileWall(wall),
        currentPlayerIndex = current.ordinal,
    )

    /**
     * 加上一項玩家組件。
     *
     * @param type 組件種類。
     * @param value 組件內容。
     * @return 帶有這項組件的玩家。
     */
    fun <T : Any> MahjongPlayer.with(type: ComponentType<T>, value: T): MahjongPlayer = copy(components = components.with(type, value))
}
