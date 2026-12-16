package com.doublemoon1119.mahjongcraft.ai.expectation

import com.doublemoon1119.mahjongcraft.ai.expectation.OpponentReading.Companion.BONUS_NEIGHBOR_FACTOR
import com.doublemoon1119.mahjongcraft.ai.expectation.OpponentReading.Companion.BONUS_TILE_FACTOR
import com.doublemoon1119.mahjongcraft.ai.expectation.OpponentReading.Companion.DECLARATION_NEIGHBOR_FACTOR
import com.doublemoon1119.mahjongcraft.ai.expectation.OpponentReading.Companion.FAR_OUTSIDE_FACTOR
import com.doublemoon1119.mahjongcraft.ai.expectation.OpponentReading.Companion.FLUSH_SUIT_FACTOR
import com.doublemoon1119.mahjongcraft.ai.expectation.OpponentReading.Companion.MIDDLE_FAR_OUTSIDE_FACTOR
import com.doublemoon1119.mahjongcraft.ai.expectation.OpponentReading.Companion.MIDDLE_NEAR_OUTSIDE_FACTOR
import com.doublemoon1119.mahjongcraft.ai.expectation.OpponentReading.Companion.NEAR_OUTSIDE_FACTOR
import com.doublemoon1119.mahjongcraft.ai.expectation.OpponentReading.Companion.OFF_SUIT_FACTOR
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTileSnapshot
import com.doublemoon1119.mahjongcraft.logic.base.Meld
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileFaceView
import com.doublemoon1119.mahjongcraft.logic.component.ComponentViewSet
import com.doublemoon1119.mahjongcraft.logic.module.PositionView
import com.doublemoon1119.mahjongcraft.logic.module.internal.NeutralPositionRules
import com.doublemoon1119.mahjongcraft.logic.table.DiscardPile.DiscardEntry
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayerSnapshot
import com.doublemoon1119.mahjongcraft.logic.table.TileWallSnapshot
import com.doublemoon1119.mahjongcraft.logic.table.Wind
import com.doublemoon1119.mahjongcraft.logic.table.toSnapshot
import com.doublemoon1119.mahjongcraft.logic.tile.internal.IdentityTileInterpretationPolicy
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDiscardComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDiscardPile
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.tile.RiichiTileComponentViews
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.tile.RiichiTileInterpretationPolicy
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.tile.RiichiTileValues
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.riichiDeclarationComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.riichiTableComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.toRiichiSnapshotForTests
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeMeldFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeDiscardPile
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** 驗證所有規則共用的讀牌：各種跡象的判斷與倍率。 */
class OpponentReadingTest {
    private val reading = OpponentReading(interpretation = IdentityTileInterpretationPolicy, rules = NeutralPositionRules)
    private val riichiRules = RiichiRuleModule(RiichiRuleModuleIds.RIICHI, RiichiRuleConfig()).createPositionRules()
    private val riichiReading = OpponentReading(interpretation = RiichiTileInterpretationPolicy, rules = riichiRules)

    /** 早打四萬時，緊鄰的三萬、二萬折扣較強，較遠的一萬折扣較弱。內側的五萬與四萬本身不受影響。 */
    @Test
    fun `tiles just outside an early discard get the strongest discount`() {
        val opponent = snapshotOf(player(discards = listOf(m(4))))

        assertEquals(NEAR_OUTSIDE_FACTOR, reading.earlyOutsideFactor(opponent, m(3)))
        assertEquals(NEAR_OUTSIDE_FACTOR, reading.earlyOutsideFactor(opponent, m(2)))
        assertEquals(FAR_OUTSIDE_FACTOR, reading.earlyOutsideFactor(opponent, m(1)))
        assertEquals(1.0, reading.earlyOutsideFactor(opponent, m(5)))
        assertEquals(1.0, reading.earlyOutsideFactor(opponent, m(4)))
    }

    /** 早打七萬時，外側是較大的八萬、九萬。 */
    @Test
    fun `the outside of a high early discard is toward nine`() {
        val opponent = snapshotOf(player(discards = listOf(m(7))))

        assertEquals(NEAR_OUTSIDE_FACTOR, reading.earlyOutsideFactor(opponent, m(8)))
        assertEquals(NEAR_OUTSIDE_FACTOR, reading.earlyOutsideFactor(opponent, m(9)))
        assertEquals(1.0, reading.earlyOutsideFactor(opponent, m(6)))
    }

    /** 早打五萬時兩側都是外側，但效果較弱。 */
    @Test
    fun `an early five discounts both sides more mildly`() {
        val opponent = snapshotOf(player(discards = listOf(m(5))))

        assertEquals(MIDDLE_NEAR_OUTSIDE_FACTOR, reading.earlyOutsideFactor(opponent, m(4)))
        assertEquals(MIDDLE_NEAR_OUTSIDE_FACTOR, reading.earlyOutsideFactor(opponent, m(6)))
        assertEquals(MIDDLE_FAR_OUTSIDE_FACTOR, reading.earlyOutsideFactor(opponent, m(1)))
        assertEquals(MIDDLE_FAR_OUTSIDE_FACTOR, reading.earlyOutsideFactor(opponent, m(9)))
    }

    /** 第 7 張以後打出的牌不算早巡。不同花色與字牌不受早外影響。 */
    @Test
    fun `late discards other suits and honors are not affected`() {
        val late = snapshotOf(player(discards = List(6) { Tile.Honor.North } + m(4)))
        val early = snapshotOf(player(discards = listOf(m(4))))

        assertEquals(1.0, reading.earlyOutsideFactor(late, m(3)))
        assertEquals(1.0, reading.earlyOutsideFactor(early, p(3)))
        assertEquals(1.0, reading.earlyOutsideFactor(early, Tile.Honor.East))
    }

    /** 多張早打的牌同時符合時只取最強的折扣，不連乘。 */
    @Test
    fun `several early discards do not compound`() {
        val opponent = snapshotOf(player(discards = listOf(m(4), m(3))))

        assertEquals(NEAR_OUTSIDE_FACTOR, reading.earlyOutsideFactor(opponent, m(2)))
        assertEquals(NEAR_OUTSIDE_FACTOR, reading.earlyOutsideFactor(opponent, m(1)))
    }

    /** 赤五筒的基本牌面就是五筒：早打赤五筒與早打五筒效果相同。 */
    @Test
    fun `red fives are read by their base face`() {
        val redDiscard = FakeIdentifiedTileFactory.create(RiichiTileValues.redFive(Tile.Suit.Dot))
        val opponent = snapshotOf(player(discards = emptyList()).copy(discardPile = FakeDiscardPile().discardTile(redDiscard)))

        assertEquals(MIDDLE_NEAR_OUTSIDE_FACTOR, riichiReading.earlyOutsideFactor(opponent, p(4)))
    }

    /** 副露都是筒子、牌河幾乎沒有筒子時：筒子較危險、其他花色較安全，副露沒有字牌時字牌不變。 */
    @Test
    fun `a one-suit hand makes its suit dangerous and other suits safe`() {
        val opponent = snapshotOf(
            player = player(
                discards = listOf(m(1), s(9), m(8), Tile.Honor.North, s(2), p(1), m(5)),
                melds = listOf(pon(p(3)), chi(p(5), p(6), p(7))),
            ),
        )

        assertEquals(OpponentReading.FlushSignal(suit = Tile.Suit.Dot, withHonors = false), reading.flushSignal(opponent))
        assertEquals(FLUSH_SUIT_FACTOR, reading.flushFactor(opponent, p(2)))
        assertEquals(OFF_SUIT_FACTOR, reading.flushFactor(opponent, m(2)))
        assertEquals(1.0, reading.flushFactor(opponent, Tile.Honor.East))
    }

    /** 副露含字牌時像在做混一色，字牌也較危險。 */
    @Test
    fun `an honor meld makes honors dangerous too`() {
        val opponent = snapshotOf(
            player = player(
                discards = listOf(m(1), s(9), m(8), s(2), m(5)),
                melds = listOf(pon(Tile.Honor.Red), pon(p(3))),
            ),
        )

        assertEquals(FLUSH_SUIT_FACTOR, reading.flushFactor(opponent, Tile.Honor.East))
    }

    /** 副露混了花色、牌河中那個花色太多、捨牌太少，或只有暗槓時都不算染手訊號。 */
    @Test
    fun `mixed melds suit discards few discards or only closed kans give no signal`() {
        val offSuitDiscards = listOf(m(1), s(9), m(8), Tile.Honor.North, s(2), m(5), s(4))
        val closedKan = FakeMeldFactory.create(
            type = MeldType.ClosedKan,
            tiles = List(4) { FakeIdentifiedTileFactory.create(p(3)) },
        )

        assertNull(reading.flushSignal(snapshotOf(player(discards = offSuitDiscards, melds = listOf(pon(p(3)), pon(m(7)))))))
        assertNull(reading.flushSignal(snapshotOf(player(discards = listOf(m(1), p(9), m(8), p(2), m(5), s(4), p(1)), melds = listOf(pon(p(3)))))))
        assertNull(reading.flushSignal(snapshotOf(player(discards = listOf(m(1), s(9), m(8), s(2)), melds = listOf(pon(p(3)))))))
        assertNull(reading.flushSignal(snapshotOf(player(discards = offSuitDiscards, melds = listOf(closedKan)))))
        assertNotNull(reading.flushSignal(snapshotOf(player(discards = offSuitDiscards, melds = listOf(pon(p(3)))))))
    }

    /** 用五萬宣告聽牌時，三萬、四萬、六萬、七萬比較危險。更遠的牌、其他花色，以及沒有宣告的對手都不受影響。 */
    @Test
    fun `tiles next to the declaration tile are more dangerous`() {
        val declarer = riichiPlayer(discardsBefore = listOf(Tile.Honor.North), declarationTile = m(5))
        val quiet = FakeMahjongPlayerFactory.create(initialSeat = Wind.WEST, components = riichiDeclarationComponents())
        val view = riichiView(listOf(declarer, quiet))

        listOf(m(3), m(4), m(6), m(7)).forEach { tile ->
            assertEquals(DECLARATION_NEIGHBOR_FACTOR, riichiReading.declarationNeighborFactor(view, declarer.id, tile), "$tile")
        }
        listOf(m(2), m(8), m(5), p(4), Tile.Honor.East).forEach { tile ->
            assertEquals(1.0, riichiReading.declarationNeighborFactor(view, declarer.id, tile), "$tile")
        }
        assertEquals(1.0, riichiReading.declarationNeighborFactor(view, quiet.id, m(4)))
    }

    /** 宣告時打出的是字牌時，沒有「旁邊的牌」。 */
    @Test
    fun `an honor declaration tile has no neighbors`() {
        val declarer = riichiPlayer(discardsBefore = emptyList(), declarationTile = Tile.Honor.West)
        val view = riichiView(listOf(declarer))

        assertEquals(1.0, riichiReading.declarationNeighborFactor(view, declarer.id, Tile.Honor.North))
    }

    /** 寶牌是三萬時：三萬本身、一二四五萬比較危險，本身的倍率不和旁邊的倍率連乘。其他牌不受影響。 */
    @Test
    fun `bonus tiles and their neighbors are more dangerous`() {
        val view = riichiView(listOf(FakeMahjongPlayerFactory.create(Wind.EAST)), doraIndicators = listOf(m(2)))

        assertEquals(BONUS_TILE_FACTOR, riichiReading.bonusNeighborFactor(view, m(3)))
        listOf(m(1), m(2), m(4), m(5)).forEach { tile ->
            assertEquals(BONUS_NEIGHBOR_FACTOR, riichiReading.bonusNeighborFactor(view, tile), "$tile")
        }
        listOf(m(6), p(3), Tile.Honor.East).forEach { tile ->
            assertEquals(1.0, riichiReading.bonusNeighborFactor(view, tile), "$tile")
        }
    }

    /** 規則沒有依牌張加計的打點時，沒有任何牌受影響。 */
    @Test
    fun `rules without bonus tiles never raise danger`() {
        val self = FakeMahjongPlayerFactory.create(Wind.SOUTH)
        val view = PositionView(
            snapshot = FakeRiichiTableStateFactory.create(players = listOf(self)).toSnapshot(setOf(self.id)),
            evaluatorId = self.id,
        )

        assertEquals(1.0, reading.bonusNeighborFactor(view, m(3)))
    }

    /** 整體倍率是各項倍率的乘積。 */
    @Test
    fun `the danger factor combines every reading`() {
        val opponent = player(
            discards = listOf(m(4), s(9), m(8), Tile.Honor.North, s(2), m(5), s(4)),
            melds = listOf(pon(p(3))),
        )
        val self = FakeMahjongPlayerFactory.create(Wind.SOUTH)
        val view = PositionView(
            snapshot = FakeRiichiTableStateFactory.create(players = listOf(opponent, self)).toSnapshot(setOf(self.id)),
            evaluatorId = self.id,
        )

        assertEquals(NEAR_OUTSIDE_FACTOR * OFF_SUIT_FACTOR, reading.dangerFactor(view, opponent.id, m(3)), absoluteTolerance = 1e-12)
    }

    /**
     * 建立依序打出 [discards] 並有 [melds] 副露的東家對手。
     *
     * @param discards 依打出順序排列的牌面。
     * @param melds 對手的副露，預設為空。
     * @return 對應公開狀態的玩家。
     */
    private fun player(discards: List<Tile>, melds: List<Meld> = emptyList()): MahjongPlayer = FakeMahjongPlayerFactory.create(
        initialSeat = Wind.EAST,
        hand = Hand(melds = melds),
        discardPile = discards.fold(FakeDiscardPile()) { pile, tile -> pile.discardTile(FakeIdentifiedTileFactory.create(tile)) },
    )

    /**
     * 建立打出 [discardsBefore] 後以 [declarationTile] 宣告立直的東家對手。
     *
     * @param discardsBefore 宣告前依序打出的牌面。
     * @param declarationTile 宣告立直時打出的牌面。
     * @return 帶有立直狀態與宣告舍牌的玩家。
     */
    private fun riichiPlayer(discardsBefore: List<Tile>, declarationTile: Tile): MahjongPlayer {
        val riichiTile = FakeIdentifiedTileFactory.create(declarationTile)
        val pile = discardsBefore
            .fold(RiichiDiscardPile()) { pile, tile -> pile.discardTile(FakeIdentifiedTileFactory.create(tile)) }
            .discard(DiscardEntry(tile = riichiTile, components = RiichiDiscardComponents.declaration()))
        return FakeMahjongPlayerFactory.create(
            initialSeat = Wind.EAST,
            discardPile = pile,
            components = riichiDeclarationComponents(declarationTile = riichiTile),
        )
    }

    /**
     * 建立日麻桌上以南家為觀察者的視角。[doraIndicators] 不為空時，牌山只包含這些公開的寶牌指示牌。
     *
     * @param players 觀察者以外的桌上玩家。
     * @param doraIndicators 公開的寶牌指示牌。預設不替換牌山快照。
     * @return 以南家為評估者的局面視角。
     */
    private fun riichiView(players: List<MahjongPlayer>, doraIndicators: List<Tile> = emptyList()): PositionView {
        val self = FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH, components = riichiDeclarationComponents())
        val snapshot = FakeRiichiTableStateFactory.create(
            players = players + self,
            config = RiichiRuleConfig(),
            components = riichiTableComponents(potPoints = 0),
        ).toRiichiSnapshotForTests(self.id)
        val withIndicators = if (doraIndicators.isEmpty()) {
            snapshot
        } else {
            snapshot.copy(tileWall = TileWallSnapshot(doraIndicators.map { IdentifiedTileSnapshot(id = Uuid.random(), face = TileFaceView(it, views = ComponentViewSet.EMPTY.with(RiichiTileComponentViews.DORA_INDICATOR, Unit))) }))
        }
        return PositionView(snapshot = withIndicators, evaluatorId = self.id)
    }

    /**
     * 取得以南家為觀察者時 [player] 的快照。
     *
     * @param player 要取得快照的玩家。
     * @return 桌況中該玩家的公開狀態。
     */
    private fun snapshotOf(player: MahjongPlayer): MahjongPlayerSnapshot {
        val self = FakeMahjongPlayerFactory.create(Wind.SOUTH)
        return FakeRiichiTableStateFactory.create(players = listOf(player, self))
            .toSnapshot(setOf(self.id))
            .players
            .first { it.id == player.id }
    }

    /**
     * 建立由他家提供牌面的碰副露。
     *
     * @param tile 碰牌的牌面。
     * @return 使用三張相同牌面的碰副露。
     */
    private fun pon(tile: Tile): Meld = FakeMeldFactory.create(
        type = MeldType.Pon,
        tiles = List(3) { FakeIdentifiedTileFactory.create(tile) },
        sourceDirection = RelativeDirection.Across,
    )

    /**
     * 建立吃牌副露。
     *
     * @param tiles 依順序組成順子的三張牌面。
     * @return 使用輸入牌面的吃副露。
     */
    private fun chi(vararg tiles: Tile): Meld {
        val meldTiles = tiles.map(FakeIdentifiedTileFactory::create)
        return Meld(
            type = MeldType.Chi,
            tiles = meldTiles,
            sourceTile = meldTiles.first(),
            sourceDirection = RelativeDirection.Left,
            publiclyRevealedTileIds = meldTiles.map { it.id }.toSet(),
            faceDownTileIds = emptySet(),
        )
    }

    /**
     * 建立萬子。
     *
     * @param value 牌面數字。
     * @return 指定數字的萬子。
     */
    private fun m(value: Int): Tile = Tile.Numeric(Tile.Suit.Character, value)

    /**
     * 建立筒子。
     *
     * @param value 牌面數字。
     * @return 指定數字的筒子。
     */
    private fun p(value: Int): Tile = Tile.Numeric(Tile.Suit.Dot, value)

    /**
     * 建立條子。
     *
     * @param value 牌面數字。
     * @return 指定數字的條子。
     */
    private fun s(value: Int): Tile = Tile.Numeric(Tile.Suit.Bamboo, value)
}
