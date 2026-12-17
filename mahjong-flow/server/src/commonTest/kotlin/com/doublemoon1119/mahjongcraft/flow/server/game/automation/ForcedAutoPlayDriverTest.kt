package com.doublemoon1119.mahjongcraft.flow.server.game.automation

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionStep
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.PendingReaction
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.riichiDeclarationComponents
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeDiscardPile
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/** [ForcedAutoPlayDriver] 的固定自動命令測試。 */
class ForcedAutoPlayDriverTest {
    /** 讓測試經過正式日麻的合法動作查詢。 */
    private val moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)

    /** 建立與正式代操作共用合法命令解析器的驅動器。 */
    private val driver = ForcedAutoPlayDriver(
        commandResolver = AutomaticGameCommandResolver(moduleRegistry),
    )

    /** 驗證捨牌反應視窗中的強制自動操作玩家固定選擇跳過。 */
    @Test
    fun `test forced discard reaction passes`() = runTest {
        val playerId = Uuid.random()
        val discarderId = Uuid.random()
        val discardedTile = IdentifiedTile(Uuid.random(), Tile.Honor.Red)
        val game = Game(
            tableState = FakeRiichiTableStateFactory.create(
                config = RiichiRuleConfig(),
                players = listOf(
                    FakeMahjongPlayerFactory.create(
                        id = discarderId,
                        initialSeat = Wind.EAST,
                        discardPile = FakeDiscardPile().discardTile(discardedTile),
                    ),
                    FakeMahjongPlayerFactory.create(
                        id = playerId,
                        initialSeat = Wind.SOUTH,
                        hand = Hand(tiles = List(2) { IdentifiedTile(Uuid.random(), Tile.Honor.Red) } + IdentifiedTile(Uuid.random(), Tile.Honor.North)),
                        components = riichiDeclarationComponents(),
                    ),
                ),
                pendingReaction = PendingReaction(
                    discarderId = discarderId,
                    tileId = discardedTile.id,
                    eligiblePlayerIds = setOf(playerId),
                    ronPlayerIds = setOf(playerId),
                    id = Uuid.random(),
                ),
            ),
            flowConfig = GameFlowConfig(),
            forcedAutoPlayPlayerIds = setOf(playerId),
        )

        assertEquals(
            expected = playerId to GameCommand.RespondToDiscard(GameAction.Pass, checkNotNull(game.tableState.pendingReaction).id),
            actual = driver.resolveNextAction(game),
        )
    }

    /** 驗證自己回合固定捨出剛摸入的牌。 */
    @Test
    fun `test forced own turn discards last drawn tile`() = runTest {
        val playerId = Uuid.random()
        val lastDrawn = IdentifiedTile(Uuid.random(), Tile.Honor.Red)
        val game = Game(
            tableState = FakeRiichiTableStateFactory.create(
                config = RiichiRuleConfig(),
                players = listOf(
                    element = FakeMahjongPlayerFactory.create(
                        id = playerId,
                        hand = Hand(lastDrawn = lastDrawn),
                        components = riichiDeclarationComponents(),
                    ),
                ),
            ),
            flowConfig = GameFlowConfig(),
            forcedAutoPlayPlayerIds = setOf(playerId),
        )

        assertEquals(
            expected = playerId to GameCommand.Discard(lastDrawn.id),
            actual = driver.resolveNextAction(game),
        )
    }

    /** 驗證對局掛著待完成流程（例如等待續打的和牌呈現）時不代打。 */
    @Test
    fun `a pending transition suppresses forced action`() = runTest {
        val playerId = Uuid.random()
        val game = Game(
            tableState = FakeRiichiTableStateFactory.create(
                config = RiichiRuleConfig(),
                players = listOf(
                    element = FakeMahjongPlayerFactory.create(id = playerId, hand = Hand(lastDrawn = IdentifiedTile(Uuid.random(), Tile.Honor.Red))),
                ),
            ),
            flowConfig = GameFlowConfig(),
            forcedAutoPlayPlayerIds = setOf(playerId),
            pendingTransition = PendingGameTransition.AwaitContinuationPresentation(instance = 1L),
            decisionRevision = 1L,
        )

        assertEquals(null, driver.resolveNextAction(game))
        assertEquals(playerId to GameCommand.Discard(game.tableState.players.single().hand.lastDrawn!!.id), driver.resolveNextAction(game.copy(pendingTransition = null)))
    }

    /** 驗證規則選擇尚未完成時，不會把逾時玩家誤判成一般摸打代操作。 */
    @Test
    fun `test pending rule decision suppresses forced action`() = runTest {
        val playerId = Uuid.random()
        val game = Game(
            tableState = FakeRiichiTableStateFactory.create(
                config = RiichiRuleConfig(),
                players = listOf(
                    element = FakeMahjongPlayerFactory.create(id = playerId, initialSeat = Wind.EAST),
                ),
            ),
            flowConfig = GameFlowConfig(),
            forcedAutoPlayPlayerIds = setOf(playerId),
            pendingRuleDecision = PendingRuleDecision.open(
                step = RuleDecisionStep(
                    stepId = "test:confirmation",
                    stepIndex = 0,
                    inputSpecsByPlayerId = mapOf(playerId to RuleDecisionInputSpec.Confirmation),
                ),
                timing = RuleDecisionTiming.ROUND_START,
            ),
        )

        assertEquals(null, driver.resolveNextAction(game))
    }

    /** 驗證共用代操作解析器對自己回合、反應視窗與旁觀玩家的結果。 */
    @Test
    fun `test fixed command matches the forced driver for each player`() = runTest {
        val reactorId = Uuid.random()
        val currentId = Uuid.random()
        val bystanderId = Uuid.random()
        val lastDrawn = IdentifiedTile(Uuid.random(), Tile.Honor.Red)
        val players = listOf(
            FakeMahjongPlayerFactory.create(
                id = currentId,
                initialSeat = Wind.EAST,
                hand = Hand(lastDrawn = lastDrawn),
                discardPile = FakeDiscardPile().discardTile(
                    tile = IdentifiedTile(Uuid.random(), Tile.Honor.South),
                ),
                components = riichiDeclarationComponents(),
            ),
            FakeMahjongPlayerFactory.create(
                id = reactorId,
                initialSeat = Wind.SOUTH,
                hand = Hand(tiles = List(2) { IdentifiedTile(Uuid.random(), Tile.Honor.South) } + IdentifiedTile(Uuid.random(), Tile.Honor.North)),
                components = riichiDeclarationComponents(),
            ),
            FakeMahjongPlayerFactory.create(id = bystanderId, initialSeat = Wind.WEST),
        )
        val ownTurn = FakeRiichiTableStateFactory.create(
            config = RiichiRuleConfig(),
            players = players,
            currentPlayerIndex = 0,
        )
        val discardedTile = players.first().discardPile.entries.single().tile
        val reaction = ownTurn.copy(
            turnPhase = TurnPhase.AwaitingDiscardReaction(
                reaction = PendingReaction(
                    discarderId = currentId,
                    tileId = discardedTile.id,
                    eligiblePlayerIds = setOf(reactorId),
                    ronPlayerIds = setOf(reactorId),
                    id = Uuid.random(),
                ),
            ),
        )
        listOf(ownTurn, reaction).forEach { state ->
            players.forEach { player ->
                val game = Game(tableState = state, flowConfig = GameFlowConfig(), forcedAutoPlayPlayerIds = setOf(player.id))

                val forced = driver.resolveNextAction(game)

                assertEquals(forced?.second, AutomaticGameCommandResolver(moduleRegistry).resolve(state, player.id))
            }
        }
        assertEquals(GameCommand.Discard(lastDrawn.id), AutomaticGameCommandResolver(moduleRegistry).resolve(ownTurn, currentId))
        assertEquals(
            expected = GameCommand.RespondToDiscard(GameAction.Pass, checkNotNull(reaction.pendingReaction).id),
            actual = AutomaticGameCommandResolver(moduleRegistry).resolve(reaction, reactorId),
        )
        assertEquals(null, AutomaticGameCommandResolver(moduleRegistry).resolve(reaction, bystanderId))
    }
}
