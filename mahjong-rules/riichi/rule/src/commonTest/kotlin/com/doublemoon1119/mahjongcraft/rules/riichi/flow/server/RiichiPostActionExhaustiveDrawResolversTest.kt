package com.doublemoon1119.mahjongcraft.rules.riichi.flow.server

import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.CompletedGameActionContext
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.Meld
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.action.RIICHI_GAME_ACTION
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDiscardPile
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.riichiDeclarationComponents
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.TaiwanRuleModule
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleConfig
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/**
 * 驗證 [RiichiSuufonRendaResolver]／[RiichiSuuchaRiichiResolver]／[RiichiSuukanNagareResolver]
 * 只回應各自對應的 [GameAction]——即使桌況本身已經符合成立條件，傳入其他動作也不能誤判成立。
 * 不同途中流局共用同一個 [TableState] 形狀，resolver 必須以 context 內的實際完成動作區分。
 */
class RiichiPostActionExhaustiveDrawResolversTest {
    /** 判定途中流局的立直規則模組。 */
    private val riichiModule = RiichiRuleModule("mahjongcraft:riichi", RiichiRuleConfig())

    /** 用來驗證規則隔離的台灣規則模組。 */
    private val taiwanModule = TaiwanRuleModule("mahjongcraft:taiwan", TaiwanRuleConfig())

    /**
     * 依座位順序建立各家只打過一張牌的桌況。
     *
     * @param discards 與東南西北座位配對的首次捨牌。
     * @return 已設定首次捨牌的桌況。
     */
    private fun tableWithFirstDiscards(discards: List<Tile>): TableState {
        val winds = listOf(Wind.EAST, Wind.SOUTH, Wind.WEST, Wind.NORTH)
        val players = winds.zip(discards).map { (wind, tile) ->
            FakeMahjongPlayerFactory.create(
                initialSeat = wind,
                discardPile = RiichiDiscardPile().discardTile(FakeIdentifiedTileFactory.create(tile)),
            )
        }
        return FakeRiichiTableStateFactory.create(players = players, config = riichiModule.config)
    }

    /**
     * 建立四位玩家都具有立直宣告牌的桌況。
     *
     * @return 四家立直的測試桌況。
     */
    private fun allRiichiTable(): TableState {
        val players = List(4) {
            FakeMahjongPlayerFactory.create(
                components = riichiDeclarationComponents(declarationTile = FakeIdentifiedTileFactory.create(Tile.Honor.East)),
            )
        }
        return FakeRiichiTableStateFactory.create(players = players, config = riichiModule.config)
    }

    /**
     * 建立由四張獨立實體牌組成的暗槓，供槓數判定。
     *
     * @return 一萬暗槓。
     */
    private fun kanMeld(): Meld {
        val tiles = List(4) { FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 1)) }
        return Meld(MeldType.ClosedKan, tiles, sourceDirection = RelativeDirection.Self, publiclyRevealedTileIds = tiles.map { it.id }.toSet(), faceDownTileIds = setOf(tiles.first().id, tiles.last().id))
    }

    /**
     * 建立四家各有一組暗槓的桌況。
     *
     * @return 四槓分屬四位玩家的桌況。
     */
    private fun allKansTable(): TableState {
        val players = List(4) { FakeMahjongPlayerFactory.create(hand = Hand(melds = listOf(kanMeld()))) }
        return FakeRiichiTableStateFactory.create(players = players, config = riichiModule.config)
    }

    /**
     * 建立以第一位玩家為行動者的動作完成情境。
     *
     * @param table 動作完成後的桌況。
     * @param action 已完成的動作。
     * @return 供途中流局解析器使用的情境。
     */
    private fun context(table: TableState, action: GameAction): CompletedGameActionContext = CompletedGameActionContext(
        actorPlayerId = table.players.first().id,
        action = action,
        tableState = table,
    )

    /**
     * 替換第一位玩家的動作紀錄，並以最後一個動作建立完成情境。
     *
     * @param table 原始桌況。
     * @param actions 要設定的非空動作紀錄。
     * @return 使用更新後桌況及最後一個動作的情境。
     */
    private fun contextWithActorHistory(table: TableState, actions: List<GameAction>): CompletedGameActionContext {
        val actor = table.players.first().copy(actionHistory = actions)
        val updatedTable = table.copy(players = listOf(actor) + table.players.drop(1))
        return CompletedGameActionContext(actor.id, actions.last(), updatedTable)
    }

    /** 建立測試用槓動作。 */
    private fun kanAction(): GameAction.Kan = GameAction.Kan(
        type = GameAction.KanType.CLOSED_KAN,
        tileId = Uuid.random(),
        withTiles = List(3) { Uuid.random() },
    )

    /** 驗證四風連打只處理捨牌動作，其餘動作一律回傳 null。 */
    @Test
    fun `suufon renda resolver only fires on discard completed trigger`() {
        val table = tableWithFirstDiscards(List(4) { Tile.Honor.East })
        val resolver = RiichiSuufonRendaResolver()

        assertEquals(
            expected = RiichiExhaustiveDrawReason.SuufonRenda,
            actual = resolver.resolve(context(table, GameAction.Discard(Uuid.random())), riichiModule),
        )
        assertNull(resolver.resolve(context(table, RIICHI_GAME_ACTION), riichiModule))
        assertNull(resolver.resolve(context(table, kanAction()), riichiModule))
    }

    /** 驗證四家立直只在立直宣告緊接的捨牌完成後成立。 */
    @Test
    fun `suucha riichi resolver only fires on riichi discard completed trigger`() {
        val table = allRiichiTable()
        val resolver = RiichiSuuchaRiichiResolver()
        val discard = GameAction.Discard(Uuid.random())

        assertEquals(
            expected = RiichiExhaustiveDrawReason.SuuchaRiichi,
            actual = resolver.resolve(contextWithActorHistory(table, listOf(RIICHI_GAME_ACTION, discard)), riichiModule),
        )
        assertNull(resolver.resolve(context(table, discard), riichiModule))
        assertNull(resolver.resolve(context(table, RIICHI_GAME_ACTION), riichiModule))
        assertNull(resolver.resolve(context(table, kanAction()), riichiModule))
    }

    /** 驗證四槓散了只在槓、補摸後的第一張捨牌完成時成立。 */
    @Test
    fun `suukan nagare resolver only fires on post-kan discard completed trigger`() {
        val table = allKansTable()
        val resolver = RiichiSuukanNagareResolver()
        val kan = kanAction()
        val discard = GameAction.Discard(Uuid.random())

        assertEquals(
            expected = RiichiExhaustiveDrawReason.SuukanNagare,
            actual = resolver.resolve(contextWithActorHistory(table, listOf(kan, GameAction.Draw, discard)), riichiModule),
        )
        assertNull(resolver.resolve(context(table, discard), riichiModule))
        assertNull(resolver.resolve(contextWithActorHistory(table, listOf(kan, GameAction.Draw, discard, discard)), riichiModule))
        assertNull(resolver.resolve(context(table, kan), riichiModule))
        assertNull(resolver.resolve(context(table, RIICHI_GAME_ACTION), riichiModule))
    }

    /** 驗證三個 resolver 面對非日麻規則模組時一律回傳 null，即使觸發時機正確。 */
    @Test
    fun `resolvers return null for a non-riichi rule module`() {
        val discardTable = tableWithFirstDiscards(List(4) { Tile.Honor.East })
        val riichiTable = allRiichiTable()
        val kanTable = allKansTable()

        assertNull(RiichiSuufonRendaResolver().resolve(context(discardTable, GameAction.Discard(Uuid.random())), taiwanModule))
        val discard = GameAction.Discard(Uuid.random())
        assertNull(
            actual = RiichiSuuchaRiichiResolver().resolve(
                context = contextWithActorHistory(riichiTable, listOf(RIICHI_GAME_ACTION, discard)),
                ruleModule = taiwanModule,
            ),
        )
        assertNull(
            actual = RiichiSuukanNagareResolver().resolve(
                context = contextWithActorHistory(kanTable, listOf(kanAction(), GameAction.Draw, discard)),
                ruleModule = taiwanModule,
            ),
        )
    }
}
