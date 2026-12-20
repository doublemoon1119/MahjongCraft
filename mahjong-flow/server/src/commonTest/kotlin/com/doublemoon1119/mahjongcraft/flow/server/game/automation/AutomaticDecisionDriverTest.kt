package com.doublemoon1119.mahjongcraft.flow.server.game.automation

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionPhase
import com.doublemoon1119.mahjongcraft.flow.server.game.action.ExtensionGameActionCommandFactoryRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.action.GameActionCommandMapper
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.AutomaticDecisionEvaluator
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAuthorityResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.PlayerActionContextResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicyImpl
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.module.BuiltInAutomaticControlIds
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.PendingReaction
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.riichiDeclarationComponents
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanDiscardPile
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanAfterWin
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeDiscardPile
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** [AutomaticDecisionDriver] 的權威反應流程測試。 */
class AutomaticDecisionDriverTest {
    /** 二三四萬、四五六筒、七八九筒、中中中。加上一張二條後單騎聽二條，中提供役牌役。 */
    private val yakuhaiHandTiles: List<Tile> = listOf(
        Tile.Numeric(Tile.Suit.Character, 2),
        Tile.Numeric(Tile.Suit.Character, 3),
        Tile.Numeric(Tile.Suit.Character, 4),
        Tile.Numeric(Tile.Suit.Dot, 4),
        Tile.Numeric(Tile.Suit.Dot, 5),
        Tile.Numeric(Tile.Suit.Dot, 6),
        Tile.Numeric(Tile.Suit.Dot, 7),
        Tile.Numeric(Tile.Suit.Dot, 8),
        Tile.Numeric(Tile.Suit.Dot, 9),
        Tile.Honor.Red,
        Tile.Honor.Red,
        Tile.Honor.Red,
    )

    /** 啟用不吃碰槓且只剩鳴牌或放過時，立即經共用 mapper 提交放過。 */
    @Test
    fun `test decline calls maps automatic pass through reaction context`() = runTest {
        val moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)
        val contextResolver = PlayerActionContextResolver()
        val evaluator = AutomaticDecisionEvaluator(moduleRegistry, GameVisibilityPolicyImpl(moduleRegistry, componentRegistry = bundledCoreExtensionRegistries().componentRegistry), contextResolver)
        val driver = AutomaticDecisionDriver(
            evaluator = evaluator,
            commandMapper = GameActionCommandMapper(ExtensionGameActionCommandFactoryRegistry()),
            actionContextResolver = contextResolver,
        )
        val discarded = FakeIdentifiedTileFactory.create(Tile.Honor.South)
        val discarder = FakeMahjongPlayerFactory.create(
            discardPile = FakeDiscardPile().discardTile(discarded),
        )
        val matchingTiles = List(2) { FakeIdentifiedTileFactory.create(Tile.Honor.South) }
        val respondent = FakeMahjongPlayerFactory.create(
            hand = Hand(tiles = matchingTiles + FakeIdentifiedTileFactory.create(Tile.Honor.North)),
            components = riichiDeclarationComponents(),
        )
        val state = FakeRiichiTableStateFactory.create(
            players = listOf(discarder, respondent),
            config = RiichiRuleConfig(),
            pendingReaction = PendingReaction(discarder.id, discarded.id, setOf(respondent.id), ronPlayerIds = setOf(respondent.id), id = Uuid.random()),
        )
        val game = Game(
            tableState = state,
            flowConfig = GameFlowConfig(),
            enabledAutomaticControlIdsByPlayerId = mapOf(
                pair = respondent.id to setOf(BuiltInAutomaticControlIds.DECLINE_CALLS),
            ),
        )

        val result = driver.resolveNextAction(game)

        assertEquals(respondent.id to GameCommand.RespondToDiscard(GameAction.Pass, checkNotNull(state.pendingReaction).id), result)
    }

    /** 啟用自動和牌且他家打出和牌張時，立即提交榮和。 */
    @Test
    fun `test auto win submits ron on a winning discard`() = runTest {
        val winningTile = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, 2))
        val discarder = FakeMahjongPlayerFactory.create(
            initialSeat = Wind.EAST,
            discardPile = FakeDiscardPile().discardTile(winningTile),
        )
        val winner = FakeMahjongPlayerFactory.create(
            initialSeat = Wind.SOUTH,
            hand = Hand(tiles = tenpaiOnTwoBamboo()),
            discardPile = FakeDiscardPile().discardTile(FakeIdentifiedTileFactory.create(Tile.Honor.South)),
            components = riichiDeclarationComponents(),
        )
        val state = FakeRiichiTableStateFactory.create(
            players = listOf(discarder, winner),
            config = RiichiRuleConfig(),
            pendingReaction = PendingReaction(discarder.id, winningTile.id, setOf(winner.id), ronPlayerIds = setOf(winner.id), id = Uuid.random()),
        )
        val driver = createDriver(
            state = state,
            enabledControlIds = mapOf(winner.id to setOf(BuiltInAutomaticControlIds.AUTO_WIN)),
        )

        assertEquals(
            expected = winner.id to GameCommand.RespondToDiscard(GameAction.Ron(winningTile.id), checkNotNull(state.pendingReaction).id),
            actual = driver.resolveNextAction(),
        )
    }

    /** 啟用自動和牌且自己剛摸到和牌張時，立即提交自摸。 */
    @Test
    fun `test auto win submits tsumo on a winning draw`() = runTest {
        val winningTile = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, 2))
        val winner = FakeMahjongPlayerFactory.create(
            initialSeat = Wind.EAST,
            hand = Hand(tiles = tenpaiOnTwoBamboo(), lastDrawn = winningTile),
            discardPile = FakeDiscardPile().discardTile(FakeIdentifiedTileFactory.create(Tile.Honor.South)),
            components = riichiDeclarationComponents(),
        )
        val opponent = FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH)
        val state = FakeRiichiTableStateFactory.create(
            players = listOf(winner, opponent),
            config = RiichiRuleConfig(),
        )
        val driver = createDriver(
            state = state,
            enabledControlIds = mapOf(winner.id to setOf(BuiltInAutomaticControlIds.AUTO_WIN)),
        )

        assertEquals(winner.id to GameCommand.Tsumo, driver.resolveNextAction())
    }

    /** 啟用自動摸切且剛摸到的牌沒有任何特殊選項時，立即打出那一張。 */
    @Test
    fun `test auto tsumogiri discards the drawn tile`() = runTest {
        val drawn = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, 5))
        val player = FakeMahjongPlayerFactory.create(
            initialSeat = Wind.EAST,
            hand = Hand(tiles = farFromTenpai(), lastDrawn = drawn),
            components = riichiDeclarationComponents(),
        )
        val opponent = FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH)
        val state = FakeRiichiTableStateFactory.create(players = listOf(player, opponent), config = RiichiRuleConfig())
        val driver = createDriver(
            state = state,
            enabledControlIds = mapOf(player.id to setOf(BuiltInAutomaticControlIds.AUTO_TSUMOGIRI)),
        )

        assertEquals(player.id to GameCommand.Discard(drawn.id), driver.resolveNextAction())
    }

    /** 規則強制打開自動摸切時，玩家沒有啟用任何控制也會立即打出剛摸的牌。 */
    @Test
    fun `test a rule forced auto tsumogiri discards without stored controls`() = runTest {
        val drawn = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 5))
        val (state, winner) = lockedSichuanWinner(drawn)

        assertEquals(winner.id to GameCommand.Discard(drawn.id), createDriver(state = state, enabledControlIds = emptyMap()).resolveNextAction())
    }

    /** 規則強制的自動摸切能立即完成這一手時不開思考計時；同一手牌可以自由換牌時照常計時。 */
    @Test
    fun `test a rule forced auto tsumogiri starts no decision timer`() {
        val drawn = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 5))
        val (state, winner) = lockedSichuanWinner(drawn)
        val moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)
        val contextResolver = PlayerActionContextResolver()
        val resolver = GameDecisionAuthorityResolver(
            actionContextResolver = contextResolver,
            automaticDecisionEvaluator = AutomaticDecisionEvaluator(moduleRegistry, GameVisibilityPolicyImpl(moduleRegistry, componentRegistry = bundledCoreExtensionRegistries().componentRegistry), contextResolver),
        )
        val locked = Game(tableState = state, flowConfig = GameFlowConfig())
        val free = locked.copy(tableState = state.copy(config = SichuanRuleConfig(afterWin = SichuanAfterWin.BLOOD_FLOW, freeDiscardAfterWin = true)))

        assertEquals(emptyMap(), resolver.resolve(locked))
        assertEquals(PlayerDecisionPhase.OWN_TURN, resolver.currentDecision(locked, winner.id)?.phase)
        assertEquals(setOf(winner.id), resolver.resolve(free).keys)
    }

    /** 剛摸到的牌可以宣告暗槓時，自動摸切必須讓玩家自己決定。 */
    @Test
    fun `test auto tsumogiri keeps a closed kan choice with the player`() = runTest {
        val kanTiles = List(3) { FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, 5)) }
        val drawn = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, 5))
        val player = FakeMahjongPlayerFactory.create(
            initialSeat = Wind.EAST,
            hand = Hand(tiles = farFromTenpai().dropLast(3) + kanTiles, lastDrawn = drawn),
            components = riichiDeclarationComponents(),
        )
        val opponent = FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH)
        val state = FakeRiichiTableStateFactory.create(players = listOf(player, opponent), config = RiichiRuleConfig())
        val driver = createDriver(
            state = state,
            enabledControlIds = mapOf(player.id to setOf(BuiltInAutomaticControlIds.AUTO_TSUMOGIRI)),
        )

        assertNull(driver.resolveNextAction())
    }

    /** 只啟用不吃碰槓時，同一張牌仍可榮和，因此不得自動放過。 */
    @Test
    fun `test decline calls keeps a winning discard with the player`() = runTest {
        val winningTile = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, 2))
        val discarder = FakeMahjongPlayerFactory.create(
            initialSeat = Wind.EAST,
            discardPile = FakeDiscardPile().discardTile(winningTile),
        )
        val winner = FakeMahjongPlayerFactory.create(
            initialSeat = Wind.SOUTH,
            hand = Hand(tiles = shanponOnTwoBamboo()),
            discardPile = FakeDiscardPile().discardTile(FakeIdentifiedTileFactory.create(Tile.Honor.South)),
            components = riichiDeclarationComponents(),
        )
        val state = FakeRiichiTableStateFactory.create(
            players = listOf(discarder, winner),
            config = RiichiRuleConfig(),
            pendingReaction = PendingReaction(discarder.id, winningTile.id, setOf(winner.id), ronPlayerIds = setOf(winner.id), id = Uuid.random()),
        )
        val driver = createDriver(
            state = state,
            enabledControlIds = mapOf(winner.id to setOf(BuiltInAutomaticControlIds.DECLINE_CALLS)),
        )

        assertNull(driver.resolveNextAction())
    }

    /** 單騎聽二條的門前手牌：中中中提供役牌役。 */
    private fun tenpaiOnTwoBamboo(): List<IdentifiedTile> = (yakuhaiHandTiles + Tile.Numeric(Tile.Suit.Bamboo, 2)).map(FakeIdentifiedTileFactory::create)

    /** 雙碰聽二、三條的門前手牌：中中中提供役牌役，二條同時可碰。 */
    private fun shanponOnTwoBamboo(): List<IdentifiedTile> = (
        yakuhaiHandTiles.drop(3) +
            List(2) { Tile.Numeric(Tile.Suit.Bamboo, 2) } +
            List(2) { Tile.Numeric(Tile.Suit.Bamboo, 3) }
        ).map(FakeIdentifiedTileFactory::create)

    /** 沒有對子、沒有聽牌、也沒有可槓牌種的手牌。 */
    private fun farFromTenpai(): List<IdentifiedTile> = listOf(
        Tile.Numeric(Tile.Suit.Character, 2),
        Tile.Numeric(Tile.Suit.Character, 3),
        Tile.Numeric(Tile.Suit.Character, 4),
        Tile.Numeric(Tile.Suit.Character, 5),
        Tile.Numeric(Tile.Suit.Character, 6),
        Tile.Numeric(Tile.Suit.Character, 7),
        Tile.Numeric(Tile.Suit.Dot, 2),
        Tile.Numeric(Tile.Suit.Dot, 3),
        Tile.Numeric(Tile.Suit.Dot, 4),
        Tile.Numeric(Tile.Suit.Dot, 5),
        Tile.Numeric(Tile.Suit.Dot, 6),
        Tile.Numeric(Tile.Suit.Bamboo, 2),
        Tile.Numeric(Tile.Suit.Bamboo, 3),
    ).map(FakeIdentifiedTileFactory::create)

    /**
     * 血流成河、東家本局已榮和的四川桌況，東家剛摸到一張牌。
     *
     * @param drawn 東家剛摸到的牌。
     * @return 桌況與東家。
     */
    private fun lockedSichuanWinner(drawn: IdentifiedTile): Pair<TableState, MahjongPlayer> {
        val tiles = listOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 2, 3, 4, 9).map { FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, it)) }
        val winner = FakeMahjongPlayerFactory.create(Wind.EAST, hand = Hand(tiles = tiles, lastDrawn = drawn), discardPile = SichuanDiscardPile())
            .copy(actionHistory = listOf(GameAction.Ron(Uuid.random())))
        val others = listOf(Wind.SOUTH, Wind.WEST, Wind.NORTH).map { FakeMahjongPlayerFactory.create(it, discardPile = SichuanDiscardPile()) }
        val state = FakeTableStateFactory.create(players = listOf(winner) + others, config = SichuanRuleConfig(afterWin = SichuanAfterWin.BLOOD_FLOW))
        return state to winner
    }

    /**
     * 以指定桌況與啟用控制建立自動決策解析器。
     *
     * @param state 對局的桌況。
     * @param enabledControlIds 各玩家啟用的自動操作識別碼。
     * @return 對這個對局使用正式規則的解析器。
     */
    private fun createDriver(
        state: TableState,
        enabledControlIds: Map<Uuid, Set<String>>,
    ): DriverForGame {
        val moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)
        val contextResolver = PlayerActionContextResolver()
        return DriverForGame(
            driver = AutomaticDecisionDriver(
                evaluator = AutomaticDecisionEvaluator(moduleRegistry, GameVisibilityPolicyImpl(moduleRegistry, componentRegistry = bundledCoreExtensionRegistries().componentRegistry), contextResolver),
                commandMapper = GameActionCommandMapper(ExtensionGameActionCommandFactoryRegistry()),
                actionContextResolver = contextResolver,
            ),
            game = Game(
                tableState = state,
                flowConfig = GameFlowConfig(),
                enabledAutomaticControlIdsByPlayerId = enabledControlIds,
            ),
        )
    }

    /**
     * 對固定對局解析自動決策的解析器。
     *
     * @property driver 受測解析器。
     * @property game 要解析的對局。
     */
    private class DriverForGame(private val driver: AutomaticDecisionDriver, private val game: Game) {
        /** @return 這個對局下一個可立即執行的自動決策。 */
        fun resolveNextAction(): Pair<Uuid, GameCommand>? = driver.resolveNextAction(game)
    }
}
