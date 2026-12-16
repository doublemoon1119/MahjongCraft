package com.doublemoon1119.mahjongcraft.rules.riichi.logic.action

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.judgment.ShantenResult
import com.doublemoon1119.mahjongcraft.logic.table.TileWall
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiLegalActionValidator
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiLegalActionValidatorTest
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RIICHI_MAX_POT_POINTS
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RIICHI_STICK_POINTS
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.declaration.RiichiShantenCalculator
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.scoring.RiichiHandValueCalculator
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.scoring.RiichiHandValueContextCalculator
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.riichiDeclarationComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.riichiTableComponents
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeHandFactory
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 立直麻將合法動作驗證器之立直相關測試。
 *
 * 測試內容涵蓋立直宣告的條件判斷。
 *
 * @see RiichiLegalActionValidator
 */
class RiichiLegalActionValidatorRiichiTest {

    /** 依日麻規則判定立直、自摸與槓牌資格的合法動作驗證器。 */
    private val validator = RiichiLegalActionValidator(
        shantenCalculator = RiichiShantenCalculator(),
        handValueCalculator = RiichiHandValueCalculator(),
        contextCalculator = RiichiHandValueContextCalculator(RiichiRuleConfig()),
    )

    /** 牌山剩 2 張——立直/暗槓測試預設用這個，避免被「牌山剩餘不足」與「剩 1 張以下不可槓」的限制誤擋。 */
    private val nonEmptyWall = TileWall(List(2) { FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 5)) })

    /**
     * 測試可執行立直動作之情況（點數充足）。
     *
     * 當玩家聽牌、門前清且點數 >= 1000 時，應可執行立直動作。
     */
    @Test
    fun `test can riichi with sufficient score`() {
        // 準備
        // 手牌已聽牌
        val playerHand = FakeHandFactory.create(
            tiles = listOf(
                Tile.Numeric(Tile.Suit.Character, 1),
                Tile.Numeric(Tile.Suit.Character, 1),
                Tile.Numeric(Tile.Suit.Character, 1),
                Tile.Numeric(Tile.Suit.Character, 2),
                Tile.Numeric(Tile.Suit.Character, 3),
                Tile.Numeric(Tile.Suit.Character, 4),
                Tile.Numeric(Tile.Suit.Character, 5),
                Tile.Numeric(Tile.Suit.Character, 6),
                Tile.Numeric(Tile.Suit.Character, 7),
                Tile.Numeric(Tile.Suit.Character, 8),
                Tile.Numeric(Tile.Suit.Character, 9),
                Tile.Numeric(Tile.Suit.Character, 9),
                Tile.Numeric(Tile.Suit.Character, 9),
            ),
        )
        val player = FakeMahjongPlayerFactory.create(
            hand = playerHand,
        ).copy(score = 1000) // 點數剛好 1000
        val tableState = FakeRiichiTableStateFactory.create(
            players = listOf(player),
            tileWall = nonEmptyWall,
        )

        // 執行
        val actions = validator.getLegalActions(LegalActionTestContexts.ownTurn(tableState, player))

        // 驗證
        assertTrue(actions.any { it == RIICHI_GAME_ACTION })
    }

    /** 供託還放得下一支立直棒時提供立直，已滿時不提供，和宣告的檢查一致。 */
    @Test
    fun `test riichi is offered only while the pot has room for a stick`() {
        val player = FakeMahjongPlayerFactory.create(hand = FakeHandFactory.create(tiles = TENPAI_TILES)).copy(score = 25000)

        /**
         * 建立指定供託的日麻桌況。
         *
         * @param potPoints 場上供託。
         * @return 只有這位玩家的桌況。
         */
        fun table(potPoints: Int) = FakeRiichiTableStateFactory.create(
            players = listOf(player),
            config = RiichiRuleConfig(),
            tileWall = nonEmptyWall,
            components = riichiTableComponents(potPoints = potPoints),
        )
        val roomForOne = table(potPoints = RIICHI_MAX_POT_POINTS - RIICHI_STICK_POINTS)
        val full = table(potPoints = RIICHI_MAX_POT_POINTS)

        assertTrue(RIICHI_GAME_ACTION in validator.getLegalActions(LegalActionTestContexts.ownTurn(roomForOne, player)))
        // 已滿時照常回傳其他判斷結果，不因供託拋出例外。
        assertFalse(RIICHI_GAME_ACTION in validator.getLegalActions(LegalActionTestContexts.ownTurn(full, player)))
    }

    /**
     * 測試可執行立直動作之情況（點數超過 1000）。
     *
     * 當玩家點數 > 1000 時，應可執行立直動作。
     */
    @Test
    fun `test can riichi with high score`() {
        // 準備
        val playerHand = FakeHandFactory.create(
            tiles = listOf(
                Tile.Numeric(Tile.Suit.Character, 1),
                Tile.Numeric(Tile.Suit.Character, 1),
                Tile.Numeric(Tile.Suit.Character, 1),
                Tile.Numeric(Tile.Suit.Character, 2),
                Tile.Numeric(Tile.Suit.Character, 3),
                Tile.Numeric(Tile.Suit.Character, 4),
                Tile.Numeric(Tile.Suit.Character, 5),
                Tile.Numeric(Tile.Suit.Character, 6),
                Tile.Numeric(Tile.Suit.Character, 7),
                Tile.Numeric(Tile.Suit.Character, 8),
                Tile.Numeric(Tile.Suit.Character, 9),
                Tile.Numeric(Tile.Suit.Character, 9),
                Tile.Numeric(Tile.Suit.Character, 9),
            ),
        )
        val player = FakeMahjongPlayerFactory.create(
            hand = playerHand,
        ).copy(score = 2500) // 點數超過 1000
        val tableState = FakeRiichiTableStateFactory.create(
            players = listOf(player),
            tileWall = nonEmptyWall,
        )

        // 執行
        val actions = validator.getLegalActions(LegalActionTestContexts.ownTurn(tableState, player))

        // 驗證
        assertTrue(actions.any { it == RIICHI_GAME_ACTION })
    }

    /**
     * 測試不可執行立直動作之情況（牌山剩餘張數不足以讓自己再摸一次）。
     *
     * 四人局裡，牌山剩餘張數必須 >= 玩家人數（4），確保這位宣告者輪到自己之前牌山不會先摸盡。
     * 剩餘 3 張（< 4）時即使聽牌、門前清、點數充足，也不可立直。
     */
    @Test
    fun `test cannot riichi when wall remaining is below player count`() {
        // 準備
        val playerHand = FakeHandFactory.create(
            tiles = listOf(
                Tile.Numeric(Tile.Suit.Character, 1),
                Tile.Numeric(Tile.Suit.Character, 1),
                Tile.Numeric(Tile.Suit.Character, 1),
                Tile.Numeric(Tile.Suit.Character, 2),
                Tile.Numeric(Tile.Suit.Character, 3),
                Tile.Numeric(Tile.Suit.Character, 4),
                Tile.Numeric(Tile.Suit.Character, 5),
                Tile.Numeric(Tile.Suit.Character, 6),
                Tile.Numeric(Tile.Suit.Character, 7),
                Tile.Numeric(Tile.Suit.Character, 8),
                Tile.Numeric(Tile.Suit.Character, 9),
                Tile.Numeric(Tile.Suit.Character, 9),
                Tile.Numeric(Tile.Suit.Character, 9),
            ),
        )
        val player = FakeMahjongPlayerFactory.create(hand = playerHand).copy(score = 2500)
        val otherPlayers = List(3) { FakeMahjongPlayerFactory.create() }
        val tableState = FakeRiichiTableStateFactory.create(
            players = listOf(player) + otherPlayers,
            tileWall = TileWall(List(3) { FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 5)) }),
        )

        // 執行
        val actions = validator.getLegalActions(LegalActionTestContexts.ownTurn(tableState, player))

        // 驗證
        assertFalse(actions.any { it == RIICHI_GAME_ACTION })
    }

    /**
     * 測試可執行立直動作之情況（牌山剩餘張數恰好等於玩家人數，邊界值）。
     */
    @Test
    fun `test can riichi when wall remaining equals player count`() {
        // 準備
        val playerHand = FakeHandFactory.create(
            tiles = listOf(
                Tile.Numeric(Tile.Suit.Character, 1),
                Tile.Numeric(Tile.Suit.Character, 1),
                Tile.Numeric(Tile.Suit.Character, 1),
                Tile.Numeric(Tile.Suit.Character, 2),
                Tile.Numeric(Tile.Suit.Character, 3),
                Tile.Numeric(Tile.Suit.Character, 4),
                Tile.Numeric(Tile.Suit.Character, 5),
                Tile.Numeric(Tile.Suit.Character, 6),
                Tile.Numeric(Tile.Suit.Character, 7),
                Tile.Numeric(Tile.Suit.Character, 8),
                Tile.Numeric(Tile.Suit.Character, 9),
                Tile.Numeric(Tile.Suit.Character, 9),
                Tile.Numeric(Tile.Suit.Character, 9),
            ),
        )
        val player = FakeMahjongPlayerFactory.create(hand = playerHand).copy(score = 2500)
        val otherPlayers = List(3) { FakeMahjongPlayerFactory.create() }
        val tableState = FakeRiichiTableStateFactory.create(
            players = listOf(player) + otherPlayers,
            tileWall = TileWall(List(4) { FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 5)) }),
        )

        // 執行
        val actions = validator.getLegalActions(LegalActionTestContexts.ownTurn(tableState, player))

        // 驗證
        assertTrue(actions.any { it == RIICHI_GAME_ACTION })
    }

    /**
     * 測試不可執行立直動作之情況（點數不足）。
     *
     * 當玩家點數 < 1000 時，不可執行立直動作。
     */
    @Test
    fun `test cannot riichi with insufficient score`() {
        // 準備
        val playerHand = FakeHandFactory.create(
            tiles = listOf(
                Tile.Numeric(Tile.Suit.Character, 1),
                Tile.Numeric(Tile.Suit.Character, 1),
                Tile.Numeric(Tile.Suit.Character, 1),
                Tile.Numeric(Tile.Suit.Character, 2),
                Tile.Numeric(Tile.Suit.Character, 3),
                Tile.Numeric(Tile.Suit.Character, 4),
                Tile.Numeric(Tile.Suit.Character, 5),
                Tile.Numeric(Tile.Suit.Character, 6),
                Tile.Numeric(Tile.Suit.Character, 7),
                Tile.Numeric(Tile.Suit.Character, 8),
                Tile.Numeric(Tile.Suit.Character, 9),
                Tile.Numeric(Tile.Suit.Character, 9),
                Tile.Numeric(Tile.Suit.Character, 9),
            ),
        )
        val player = FakeMahjongPlayerFactory.create(
            hand = playerHand,
        ).copy(score = 500) // 點數不足 1000
        val tableState = FakeRiichiTableStateFactory.create(
            players = listOf(player),
            tileWall = nonEmptyWall,
        )

        // 執行
        val actions = validator.getLegalActions(LegalActionTestContexts.ownTurn(tableState, player))

        // 驗證
        assertFalse(actions.any { it == RIICHI_GAME_ACTION })
    }

    /**
     * 測試不可執行立直動作之情況（點數為 0）。
     *
     * 當玩家點數為 0 時，不可執行立直動作。
     */
    @Test
    fun `test cannot riichi with zero score`() {
        // 準備
        val playerHand = FakeHandFactory.create(
            tiles = listOf(
                Tile.Numeric(Tile.Suit.Character, 1),
                Tile.Numeric(Tile.Suit.Character, 1),
                Tile.Numeric(Tile.Suit.Character, 1),
                Tile.Numeric(Tile.Suit.Character, 2),
                Tile.Numeric(Tile.Suit.Character, 3),
                Tile.Numeric(Tile.Suit.Character, 4),
                Tile.Numeric(Tile.Suit.Character, 5),
                Tile.Numeric(Tile.Suit.Character, 6),
                Tile.Numeric(Tile.Suit.Character, 7),
                Tile.Numeric(Tile.Suit.Character, 8),
                Tile.Numeric(Tile.Suit.Character, 9),
                Tile.Numeric(Tile.Suit.Character, 9),
                Tile.Numeric(Tile.Suit.Character, 9),
            ),
        )
        val player = FakeMahjongPlayerFactory.create(
            hand = playerHand,
        ).copy(score = 0) // 點數為 0
        val tableState = FakeRiichiTableStateFactory.create(
            players = listOf(player),
            tileWall = nonEmptyWall,
        )

        // 執行
        val actions = validator.getLegalActions(LegalActionTestContexts.ownTurn(tableState, player))

        // 驗證
        assertFalse(actions.any { it == RIICHI_GAME_ACTION })
    }

    /**
     * 測試自己回合已摸牌時，單次建立 [LegalActionContext.ownTurn] 情境就能取得自摸與立直資格。
     * 呼叫端不需要自行剝離 `lastDrawn`，也不需要為同一個回合再呼叫一次驗證器。
     *
     * 沿用 [RiichiLegalActionValidatorTest] `test can tsumo` 的手牌（1112345678999m + 摸到 9m 完成
     * 清一色）。完整手牌同時應提供自摸、立直，以及立直所需的合法捨牌候選。
     */
    @Test
    fun `test single own turn context surfaces lastDrawn eligibility`() {
        // 準備
        val standingTiles = listOf(
            Tile.Numeric(Tile.Suit.Character, 1),
            Tile.Numeric(Tile.Suit.Character, 1),
            Tile.Numeric(Tile.Suit.Character, 1),
            Tile.Numeric(Tile.Suit.Character, 2),
            Tile.Numeric(Tile.Suit.Character, 3),
            Tile.Numeric(Tile.Suit.Character, 4),
            Tile.Numeric(Tile.Suit.Character, 5),
            Tile.Numeric(Tile.Suit.Character, 6),
            Tile.Numeric(Tile.Suit.Character, 7),
            Tile.Numeric(Tile.Suit.Character, 8),
            Tile.Numeric(Tile.Suit.Character, 9),
            Tile.Numeric(Tile.Suit.Character, 9),
            Tile.Numeric(Tile.Suit.Character, 9),
        )
        val playerHand = FakeHandFactory.create(standingTiles, lastDrawn = Tile.Numeric(Tile.Suit.Character, 9))
        val player = FakeMahjongPlayerFactory.create(
            hand = playerHand,
            components = riichiDeclarationComponents(),
        ).copy(score = 1000)
        val tableState = FakeRiichiTableStateFactory.create(
            players = listOf(player),
            config = RiichiRuleConfig(),
            tileWall = nonEmptyWall,
        )

        // 執行——只建立一次自己回合情境並呼叫驗證器。
        val actions = validator.getLegalActions(LegalActionTestContexts.ownTurn(tableState, player))

        // 驗證
        assertTrue(actions.any { it is GameAction.Tsumo })
        assertTrue(actions.any { it == RIICHI_GAME_ACTION })

        val tileSelection = validator.tileSelectionRequirement(tableState, player, RIICHI_GAME_ACTION)
        assertTrue(tileSelection != null && tileSelection.eligibleTileIds.isNotEmpty())
    }

    /** 摸牌前一向聽、摸牌後進入聽牌時，仍應在同一次自己回合判定中提供立直與合法捨牌候選。 */
    @Test
    fun `test one shanten hand becomes tenpai after draw and can riichi`() {
        val standingTiles = listOf(
            Tile.Numeric(Tile.Suit.Character, 1),
            Tile.Numeric(Tile.Suit.Character, 2),
            Tile.Numeric(Tile.Suit.Character, 3),
            Tile.Numeric(Tile.Suit.Dot, 4),
            Tile.Numeric(Tile.Suit.Dot, 5),
            Tile.Numeric(Tile.Suit.Dot, 6),
            Tile.Numeric(Tile.Suit.Bamboo, 7),
            Tile.Numeric(Tile.Suit.Bamboo, 8),
            Tile.Numeric(Tile.Suit.Bamboo, 9),
            Tile.Honor.East,
            Tile.Numeric(Tile.Suit.Character, 2),
            Tile.Numeric(Tile.Suit.Character, 4),
            Tile.Numeric(Tile.Suit.Character, 6),
        )
        val drawnTile = Tile.Honor.East
        val player = FakeMahjongPlayerFactory.create(
            hand = FakeHandFactory.create(standingTiles, lastDrawn = drawnTile),
        ).copy(score = 1000)
        val tableState = FakeRiichiTableStateFactory.create(
            players = listOf(player),
            tileWall = nonEmptyWall,
        )

        val shantenCalculator = RiichiShantenCalculator()
        val beforeDraw = shantenCalculator.calculate(player.hand.copy(lastDrawn = null))
        val afterDraw = shantenCalculator.calculate(player.hand)
        assertEquals(1, (beforeDraw as ShantenResult.NotTenpai).shanten)
        assertTrue(afterDraw is ShantenResult.Tenpai)

        val actions = validator.getLegalActions(LegalActionTestContexts.ownTurn(tableState, player))

        assertTrue(actions.any { it == RIICHI_GAME_ACTION })
        val tileSelection = validator.tileSelectionRequirement(tableState, player, RIICHI_GAME_ACTION)
        assertTrue(tileSelection != null && tileSelection.eligibleTileIds.isNotEmpty())
    }

    /**
     * 測試立直後暗槓 - 牌型改變則不可暗槓。
     *
     * 立直後暗槓，必須暗槓前後的牌型相同才能暗槓。
     */
    @Test
    fun `test closed kan not allowed after riichi when meld interpretations change`() {
        // 手牌： 111 餅 + 23 餅 + 444 餅 + 222 條 + 56 萬 (聽牌中)
        // 聽牌： 兩面聽 4 萬、7 萬
        // 摸到： 1 餅
        val playerHand = FakeHandFactory.create(
            tiles = listOf(
                Tile.Numeric(Tile.Suit.Dot, 1),
                Tile.Numeric(Tile.Suit.Dot, 1),
                Tile.Numeric(Tile.Suit.Dot, 1),
                Tile.Numeric(Tile.Suit.Dot, 2),
                Tile.Numeric(Tile.Suit.Dot, 3),
                Tile.Numeric(Tile.Suit.Dot, 4),
                Tile.Numeric(Tile.Suit.Dot, 4),
                Tile.Numeric(Tile.Suit.Dot, 4),
                Tile.Numeric(Tile.Suit.Bamboo, 2),
                Tile.Numeric(Tile.Suit.Bamboo, 2),
                Tile.Numeric(Tile.Suit.Bamboo, 2),
                Tile.Numeric(Tile.Suit.Character, 5),
                Tile.Numeric(Tile.Suit.Character, 6),
            ),
        )

        val player = FakeMahjongPlayerFactory.create(
            hand = playerHand,
            components = riichiDeclarationComponents(
                declarationTile = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 9)),
            ),
        )

        val tableState = FakeRiichiTableStateFactory.create(
            players = listOf(player),
            tileWall = nonEmptyWall,
        )

        // 摸到 1 餅；等待仍為四、七萬，但一餅也可作為雀頭及一二三餅順子的一部分。
        val incomingTile = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 1))

        // 執行
        val actions = validator.getLegalActions(LegalActionTestContexts.ownTurnWithDraw(tableState, player, incomingTile))

        // 驗證：暗槓會排除有效的雀頭及順子拆法，因此不可暗槓。
        val closedKanActions = actions.filterIsInstance<GameAction.Kan>()
        val hasClosedKan = closedKanActions.any { it.type == GameAction.KanType.CLOSED_KAN }
        assertFalse(hasClosedKan)
    }

    /**
     * 測試立直後暗槓 - 聽牌不變則可暗槓。
     *
     * 立直後暗槓，若暗槓前後的聽牌列表完全相同才能暗槓。
     */
    @Test
    fun `test closed kan allowed after riichi when tenpai unchanged`() {
        // 手牌： 111 萬 + 234 餅 + 567 索 + 東東 + 89 萬
        // 聽牌： 7 萬
        // 摸到： 1 萬
        val playerHand = FakeHandFactory.create(
            tiles = listOf(
                Tile.Numeric(Tile.Suit.Character, 1),
                Tile.Numeric(Tile.Suit.Character, 1),
                Tile.Numeric(Tile.Suit.Character, 1),
                Tile.Numeric(Tile.Suit.Dot, 2),
                Tile.Numeric(Tile.Suit.Dot, 3),
                Tile.Numeric(Tile.Suit.Dot, 4),
                Tile.Numeric(Tile.Suit.Bamboo, 5),
                Tile.Numeric(Tile.Suit.Bamboo, 6),
                Tile.Numeric(Tile.Suit.Bamboo, 7),
                Tile.Honor.East,
                Tile.Honor.East,
                Tile.Numeric(Tile.Suit.Character, 8),
                Tile.Numeric(Tile.Suit.Character, 9),
            ),
        )

        val player = FakeMahjongPlayerFactory.create(
            hand = playerHand,
            components = riichiDeclarationComponents(
                declarationTile = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 9)),
            ),
        )

        val tableState = FakeRiichiTableStateFactory.create(
            players = listOf(player),
            tileWall = nonEmptyWall,
        )

        // 摸到 1 萬（暗槓後聽牌不變，仍只聽 7 萬）
        val incomingTile = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 1))

        // 執行
        val actions = validator.getLegalActions(LegalActionTestContexts.ownTurnWithDraw(tableState, player, incomingTile))

        // 驗證：暗槓 1 萬不影響聽牌（仍只聽 7 萬），可暗槓
        val closedKanActions = actions.filterIsInstance<GameAction.Kan>()
        val hasClosedKan = closedKanActions.any { it.type == GameAction.KanType.CLOSED_KAN }
        assertTrue(hasClosedKan)
    }

    /**
     * 測試立直候選牌只包含「打出後仍然聽牌」的牌，不包含其他打了會失去聽牌的牌。
     *
     * 手牌： 1111 餅(4張，其中一張多的複本) + 234 萬 + 567 萬 + 99 索(雀頭) + 45 索(兩面聽 3索/6索)
     * 打掉任何一張 1 餅都會回到原本聽牌的 13 張手牌，其餘牌打了都會失去聽牌。
     */
    @Test
    fun `test riichi tile selection requirement only includes tiles that keep tenpai`() {
        val playerHand = FakeHandFactory.create(
            tiles = listOf(
                Tile.Numeric(Tile.Suit.Dot, 1),
                Tile.Numeric(Tile.Suit.Dot, 1),
                Tile.Numeric(Tile.Suit.Dot, 1),
                Tile.Numeric(Tile.Suit.Dot, 1),
                Tile.Numeric(Tile.Suit.Character, 2),
                Tile.Numeric(Tile.Suit.Character, 3),
                Tile.Numeric(Tile.Suit.Character, 4),
                Tile.Numeric(Tile.Suit.Character, 5),
                Tile.Numeric(Tile.Suit.Character, 6),
                Tile.Numeric(Tile.Suit.Character, 7),
                Tile.Numeric(Tile.Suit.Bamboo, 9),
                Tile.Numeric(Tile.Suit.Bamboo, 9),
                Tile.Numeric(Tile.Suit.Bamboo, 4),
                Tile.Numeric(Tile.Suit.Bamboo, 5),
            ),
        )
        val player = FakeMahjongPlayerFactory.create(hand = playerHand).copy(score = 1000)
        val tableState = FakeRiichiTableStateFactory.create(
            players = listOf(player),
            tileWall = nonEmptyWall,
        )

        val expectedEligibleTileIds = player.hand.standingTiles
            .filter { it.tile == Tile.Numeric(Tile.Suit.Dot, 1) }
            .map { it.id }
            .toSet()

        val requirement = validator.tileSelectionRequirement(tableState, player, RIICHI_GAME_ACTION)

        assertEquals(expectedEligibleTileIds, requirement?.eligibleTileIds)
    }

    /** 測試非立直動作不需要額外選牌，回傳 null。 */
    @Test
    fun `test tile selection requirement is null for non-riichi actions`() {
        val playerHand = FakeHandFactory.create(listOf(Tile.Numeric(Tile.Suit.Character, 1)))
        val player = FakeMahjongPlayerFactory.create(hand = playerHand)
        val tableState = FakeRiichiTableStateFactory.create(
            players = listOf(player),
            tileWall = nonEmptyWall,
        )

        assertEquals(null, validator.tileSelectionRequirement(tableState, player, GameAction.Tsumo))
    }

    /** 測試共用的手牌。 */
    private companion object {
        /** 一萬三張、二到八萬各一張、九萬三張的聽牌手牌。 */
        val TENPAI_TILES = listOf(
            Tile.Numeric(Tile.Suit.Character, 1),
            Tile.Numeric(Tile.Suit.Character, 1),
            Tile.Numeric(Tile.Suit.Character, 1),
            Tile.Numeric(Tile.Suit.Character, 2),
            Tile.Numeric(Tile.Suit.Character, 3),
            Tile.Numeric(Tile.Suit.Character, 4),
            Tile.Numeric(Tile.Suit.Character, 5),
            Tile.Numeric(Tile.Suit.Character, 6),
            Tile.Numeric(Tile.Suit.Character, 7),
            Tile.Numeric(Tile.Suit.Character, 8),
            Tile.Numeric(Tile.Suit.Character, 9),
            Tile.Numeric(Tile.Suit.Character, 9),
            Tile.Numeric(Tile.Suit.Character, 9),
        )
    }
}
