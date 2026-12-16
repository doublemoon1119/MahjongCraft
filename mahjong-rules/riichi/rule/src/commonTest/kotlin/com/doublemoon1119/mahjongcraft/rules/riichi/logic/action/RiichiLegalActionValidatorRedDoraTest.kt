package com.doublemoon1119.mahjongcraft.rules.riichi.logic.action
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.table.TileWall
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiLegalActionValidator
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.declaration.RiichiShantenCalculator
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.scoring.RiichiHandValueCalculator
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.scoring.RiichiHandValueContextCalculator
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.tile.RiichiTileValues
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.withRedFives
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeHandFactory
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeMeldFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 立直麻將合法動作驗證器之赤寶牌測試。
 *
 * 測試內容涵蓋赤寶牌（Red Dora）在吃、碰、槓等動作判定中的處理邏輯。
 * 赤寶牌與普通牌在動作判定上視為同張牌。
 *
 * @see RiichiLegalActionValidator
 */
class RiichiLegalActionValidatorRedDoraTest {

    /** 依日麻牌面等價關係產生吃、碰、槓等合法動作的驗證器。 */
    private val validator = RiichiLegalActionValidator(
        shantenCalculator = RiichiShantenCalculator(),
        handValueCalculator = RiichiHandValueCalculator(),
        contextCalculator = RiichiHandValueContextCalculator(RiichiRuleConfig()),
    )

    /** 牌山剩 2 張——鳴牌/槓牌測試預設用這個，避免被「河底/海底不可鳴牌」與「剩 1 張以下不可槓」的限制誤擋。 */
    private val nonEmptyWall = TileWall(List(2) { FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 5)) })

    /**
     * 測試赤寶牌之情況：可執行碰牌動作（手牌有普通5萬，他家打赤5萬）。
     *
     * 赤寶牌與普通牌在動作判定上視為同張牌，故手牌有普通5萬時可碰赤5萬。
     */
    @Test
    fun `test can pon with red dora incoming`() {
        // 準備
        val playerHand = FakeHandFactory.create(
            tiles = listOf(
                Tile.Numeric(Tile.Suit.Character, 5), // 普通5萬
                Tile.Numeric(Tile.Suit.Character, 5), // 普通5萬
                Tile.Honor.North,
            ),
        )
        val player = FakeMahjongPlayerFactory.create(
            hand = playerHand,
        )
        val tableState = FakeRiichiTableStateFactory.create(
            players = listOf(player),
            tileWall = nonEmptyWall,
        )
        val incomingTile = FakeIdentifiedTileFactory.create(RiichiTileValues.redFive(Tile.Suit.Character)) // 赤5萬

        // 執行
        val actions = validator.getLegalActions(LegalActionTestContexts.discard(tableState, player, RelativeDirection.Across, incomingTile))

        // 驗證
        assertTrue(actions.any { it is GameAction.Pon && it.tileId == incomingTile.id })
    }

    /**
     * 測試赤寶牌之情況：可執行碰牌動作（手牌有赤5萬，他家打普通5萬）。
     *
     * 赤寶牌與普通牌在動作判定上視為同張牌，故手牌有赤5萬時可碰普通5萬。
     */
    @Test
    fun `test can pon with red dora in hand`() {
        // 準備
        val playerHand = FakeHandFactory.create(
            tiles = listOf(
                Tile.Numeric(Tile.Suit.Character, 5), // 赤5萬
                Tile.Numeric(Tile.Suit.Character, 5), // 赤5萬
                Tile.Honor.North,
            ),
        ).withRedFives(Tile.Suit.Character, 2)
        val player = FakeMahjongPlayerFactory.create(
            hand = playerHand,
        )
        val tableState = FakeRiichiTableStateFactory.create(
            players = listOf(player),
            tileWall = nonEmptyWall,
        )
        val incomingTile =
            FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 5)) // 普通5萬

        // 執行
        val actions = validator.getLegalActions(LegalActionTestContexts.discard(tableState, player, RelativeDirection.Across, incomingTile))

        // 驗證
        assertTrue(actions.any { it is GameAction.Pon && it.tileId == incomingTile.id })
    }

    /**
     * 測試赤寶牌之情況：手牌同時有普通5萬與赤5萬時，碰有「兩張普通牌」與「普通牌加赤牌」兩個選項，
     * 由玩家選擇。不用赤牌的選項排在前面。
     */
    @Test
    fun `test pon offers plain and red dora choices with plain first`() {
        // 準備
        val plainFive1 = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 5))
        val plainFive2 = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 5))
        val redFive = FakeIdentifiedTileFactory.create(RiichiTileValues.redFive(Tile.Suit.Character))
        val playerHand = Hand(tiles = listOf(redFive, plainFive1, plainFive2, FakeIdentifiedTileFactory.create(Tile.Honor.North)))
        val player = FakeMahjongPlayerFactory.create(hand = playerHand)
        val tableState = FakeRiichiTableStateFactory.create(
            players = listOf(player),
            tileWall = nonEmptyWall,
        )
        val incomingTile = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 5))

        // 執行
        val actions = validator.getLegalActions(LegalActionTestContexts.discard(tableState, player, RelativeDirection.Across, incomingTile))

        // 驗證
        val ponActions = actions.filterIsInstance<GameAction.Pon>()
        assertEquals(listOf(listOf(plainFive1.id, plainFive2.id), listOf(redFive.id, plainFive1.id)), ponActions.map { it.withTiles })
    }

    /**
     * 測試赤寶牌之情況：可執行大明槓動作。
     *
     * 手牌有三張普通5萬，可對赤5萬執行大明槓。
     */
    @Test
    fun `test can open kan with red dora`() {
        // 準備
        val playerHand = FakeHandFactory.create(
            tiles = listOf(
                Tile.Numeric(Tile.Suit.Character, 5),
                Tile.Numeric(Tile.Suit.Character, 5),
                Tile.Numeric(Tile.Suit.Character, 5),
            ),
        )
        val player = FakeMahjongPlayerFactory.create(
            hand = playerHand,
        )
        val tableState = FakeRiichiTableStateFactory.create(
            players = listOf(player),
            tileWall = nonEmptyWall,
        )
        val incomingTile = FakeIdentifiedTileFactory.create(RiichiTileValues.redFive(Tile.Suit.Character))

        // 執行
        val actions = validator.getLegalActions(LegalActionTestContexts.discard(tableState, player, RelativeDirection.Across, incomingTile))

        // 驗證
        assertTrue(actions.any { it is GameAction.Kan && it.type == GameAction.KanType.OPEN_KAN })
    }

    /**
     * 測試赤寶牌之情況：可執行暗槓動作。
     *
     * 手牌有三張普通5萬，可對赤5萬執行暗槓。
     */
    @Test
    fun `test can closed kan with red dora`() {
        // 準備
        val playerHand = FakeHandFactory.create(
            tiles = listOf(
                Tile.Numeric(Tile.Suit.Character, 5),
                Tile.Numeric(Tile.Suit.Character, 5),
                Tile.Numeric(Tile.Suit.Character, 5),
            ),
        )
        val player = FakeMahjongPlayerFactory.create(
            hand = playerHand,
        )
        val tableState = FakeRiichiTableStateFactory.create(
            players = listOf(player),
            tileWall = nonEmptyWall,
        )
        val incomingTile = FakeIdentifiedTileFactory.create(RiichiTileValues.redFive(Tile.Suit.Character))

        // 執行
        val actions = validator.getLegalActions(LegalActionTestContexts.ownTurnWithDraw(tableState, player, incomingTile))

        // 驗證
        assertTrue(actions.any { it is GameAction.Kan && it.type == GameAction.KanType.CLOSED_KAN })
    }

    /**
     * 測試赤寶牌之情況：可執行加槓動作。
     *
     * 已有普通5萬的碰牌，可對赤5萬執行加槓。
     */
    @Test
    fun `test can added kan with red dora`() {
        // 準備
        val ponMeld = FakeMeldFactory.create(
            type = MeldType.Pon,
            tiles = listOf(
                FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 5)),
                FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 5)),
                FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 5)),
            ),
            sourceDirection = RelativeDirection.Left,
        )
        val playerHand = Hand(melds = mutableListOf(ponMeld))
        val player = FakeMahjongPlayerFactory.create(
            hand = playerHand,
        )
        val tableState = FakeRiichiTableStateFactory.create(
            players = listOf(player),
            tileWall = nonEmptyWall,
        )
        val incomingTile = FakeIdentifiedTileFactory.create(RiichiTileValues.redFive(Tile.Suit.Character))

        // 執行
        val actions = validator.getLegalActions(LegalActionTestContexts.ownTurnWithDraw(tableState, player, incomingTile))

        // 驗證
        assertTrue(actions.any { it is GameAction.Kan && it.type == GameAction.KanType.ADDED_KAN })
    }

    /**
     * 測試赤寶牌之情況：可執行吃牌動作（手牌有普通4萬、6萬，他家打赤5萬）。
     *
     * 吃牌不受赤寶牌影響，但仍需正確處理。
     */
    @Test
    fun `test can chi with red dora incoming`() {
        // 準備
        val playerHand = FakeHandFactory.create(
            tiles = listOf(
                Tile.Numeric(Tile.Suit.Character, 4),
                Tile.Numeric(Tile.Suit.Character, 6),
                Tile.Honor.North,
            ),
        )
        val player = FakeMahjongPlayerFactory.create(
            hand = playerHand,
        )
        val tableState = FakeRiichiTableStateFactory.create(
            players = listOf(player),
            tileWall = nonEmptyWall,
        )
        val incomingTile = FakeIdentifiedTileFactory.create(RiichiTileValues.redFive(Tile.Suit.Character))

        // 執行
        val actions = validator.getLegalActions(LegalActionTestContexts.discard(tableState, player, RelativeDirection.Left, incomingTile))

        // 驗證
        assertTrue(actions.any { it is GameAction.Chi && it.tileId == incomingTile.id })
    }
}
