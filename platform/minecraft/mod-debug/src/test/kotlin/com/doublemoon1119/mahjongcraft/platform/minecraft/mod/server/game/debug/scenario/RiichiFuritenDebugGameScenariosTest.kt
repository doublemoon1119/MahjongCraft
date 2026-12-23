package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.config.RonResolution
import com.doublemoon1119.mahjongcraft.logic.judgment.LegalActionContext
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenario
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugScriptedAiStrategy
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.declaration.riichiDeclaration
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** 驗證振聽驗收情境的桌況能重現預定的振聽判定。 */
class RiichiFuritenDebugGameScenariosTest {
    /** 提供振聽情境的登錄表。 */
    private val registry = DebugGameScenarioRegistry()

    /** 已凍結的內建規則登錄表，供情境驗證使用。 */
    private val moduleRegistry = MahjongModuleRegistryImpl().apply {
        registerBundledRuleModules(this)
        freeze()
    }

    /** 檢查情境結果是否符合對局約束。 */
    private val scenarioValidator = DebugGameScenarioValidator(moduleRegistry)

    /** 所有振聽情境在各種赤寶牌張數下都通過權威驗證，由呼叫者先捨牌，其他三家改用腳本 AI，王牌區沒有驗收用的和牌張。 */
    @Test
    fun `every furiten scenario is valid and starts with the invoking player`() {
        RiichiFuritenDebugGameScenarios.all.forEach { scenario ->
            RED_DORA_COUNTS.forEach { redDoraCount ->
                assertScenarioIsPlayable(scenario, createRiichiScenarioContext(config = RiichiRuleConfig(redDoraCount = redDoraCount)))
            }
        }
    }

    /**
     * 驗證情境可載入，且桌況符合此測試群組共用的可操作前提。
     *
     * @param scenario 要檢查的振聽情境。
     * @param context 情境使用的目前對局輸入。
     */
    private fun assertScenarioIsPlayable(
        scenario: DebugGameScenario,
        context: DebugGameScenarioContext,
    ) {
        val result = scenario.build(context)
        scenarioValidator.validate(context, result.asNewMatch())
        val state = result.game.tableState

        assertEquals(context.invokingPlayerId, state.currentPlayer.id, scenario.id)
        assertTrue(state.currentPlayer.hand.lastDrawn != null, "${scenario.id} should start after the invoking player drew")
        val strategyKeys = state.players.filterNot { it.id == context.invokingPlayerId }.map { result.game.aiPlayerStrategyKeys[it.id] }
        assertTrue(
            actual = strategyKeys.all { it == DebugScriptedAiStrategy.TSUMOGIRI_KEY || it == DebugScriptedAiStrategy.KAN_FIRST_KEY },
            message = "${scenario.id} should hand every opponent to a scripted AI",
        )
        assertTrue(
            actual = state.reservedWallTiles.none { it.tile == ONE_CHARACTER || it.tile == FOUR_CHARACTER },
            message = "${scenario.id} should keep the waits out of the dead wall",
        )
    }

    /** 可以有其他真人玩家：真人不會變成由 AI 操控，其他 AI 照情境指定的策略打牌。 */
    @Test
    fun `scenarios keep a human opponent under their own control`() {
        val context = createRiichiScenarioContext(aiOpponentCount = 2)

        val game = build("mahjongcraft:riichi/debug/furiten_discarded_wait", context).game

        assertEquals(context.currentGame.aiPlayerIds, game.aiPlayerIds)
        assertEquals(2, game.aiPlayerIds.size)
    }

    /** 捨牌振聽：下家打四萬不能榮和，自己摸到四萬可以自摸。 */
    @Test
    fun `discarded wait scenario blocks ron but allows tsumo`() {
        val state = build("mahjongcraft:riichi/debug/furiten_discarded_wait").game.tableState

        assertEquals(listOf(FOUR_CHARACTER, Tile.Honor.North, NINE_BAMBOO, FOUR_CHARACTER), state.liveWallFront(4))
        assertFalse(state.canRon(offset = 0, discarderOffset = 1, tile = FOUR_CHARACTER))
        val invoker = state.seat(0)
        val drawnFour = state.liveWallTile(3)
        val contextState = state.copy(
            players = state.players.map {
                if (it.id == invoker.id) it.copy(hand = invoker.hand.copy(lastDrawn = drawnFour)) else it
            },
        )
        val ownTurnActions = contextState.scenarioValidator().getLegalActions(
            context = LegalActionContext.ownTurn(contextState, invoker.id),
        )
        assertTrue(GameAction.Tsumo in ownTurnActions)
    }

    /** 沒被詢問的和牌張：一萬無役不能榮和，四萬有役可以榮和。 */
    @Test
    fun `unoffered wait scenario offers only the tanyao wait`() {
        val state = build("mahjongcraft:riichi/debug/furiten_unoffered_wait").game.tableState

        assertEquals(listOf(ONE_CHARACTER, FOUR_CHARACTER, Tile.Honor.East, NINE_BAMBOO, FOUR_CHARACTER), state.liveWallFront(5))
        assertFalse(state.canRon(offset = 0, discarderOffset = 1, tile = ONE_CHARACTER))
        assertTrue(state.canRon(offset = 0, discarderOffset = 2, tile = FOUR_CHARACTER))
    }

    /** 放過榮和：下家打一萬時可以榮和。 */
    @Test
    fun `declined ron scenario offers the first wait`() {
        val state = build("mahjongcraft:riichi/debug/furiten_declined_ron").game.tableState

        assertEquals(listOf(ONE_CHARACTER, FOUR_CHARACTER, NINE_BAMBOO, NINE_CHARACTER, FOUR_CHARACTER), state.liveWallFront(5))
        assertTrue(state.canRon(offset = 0, discarderOffset = 1, tile = ONE_CHARACTER))
    }

    /** 鳴牌解除：呼叫者尚未聽牌，可以碰對家打出的中。 */
    @Test
    fun `cleared by call scenario lets the invoking player pon the red dragon`() {
        val state = build("mahjongcraft:riichi/debug/furiten_cleared_by_call").game.tableState
        val red = state.liveWallTile(1)

        assertEquals(listOf(ONE_CHARACTER, Tile.Honor.Red, ONE_CHARACTER), state.liveWallFront(3))
        assertFalse(state.canRon(offset = 0, discarderOffset = 1, tile = ONE_CHARACTER))
        assertTrue(state.reactionsOf(offset = 0, discarderOffset = 2, tile = red).any { it is GameAction.Pon })
    }

    /** 立直中放過搶槓：下家摸到一萬可以加槓，呼叫者可以搶槓。 */
    @Test
    fun `declined chankan scenario lets the downstream player add a kan the invoker can rob`() {
        val game = build("mahjongcraft:riichi/debug/furiten_declined_chankan").game
        val state = game.tableState

        assertNotNull(state.seat(0).riichiDeclaration)
        assertEquals(DebugScriptedAiStrategy.KAN_FIRST_KEY, game.aiPlayerStrategyKeys[state.seat(1).id])
        assertTrue(state.ownTurnKans(offset = 1).any { it.type == GameAction.KanType.ADDED_KAN })
        assertTrue(state.canRobKan(offset = 0, type = GameAction.KanType.ADDED_KAN))
    }

    /** 暗槓：下家摸到一萬可以暗槓，呼叫者不能搶。 */
    @Test
    fun `closed kan scenario lets the downstream player declare a kan the invoker cannot rob`() {
        val state = build("mahjongcraft:riichi/debug/furiten_closed_kan_not_offered").game.tableState

        assertTrue(state.ownTurnKans(offset = 1).any { it.type == GameAction.KanType.CLOSED_KAN })
        assertFalse(state.canRobKan(offset = 0, type = GameAction.KanType.CLOSED_KAN))
        assertTrue(state.canRon(offset = 0, discarderOffset = 2, tile = FOUR_CHARACTER))
    }

    /** 頭跳：一炮多響設為頭跳，對家與呼叫者都能搶下家的加槓，其他設定沿用這一桌。 */
    @Test
    fun `head bump scenario overrides only the multi ron policy`() {
        val context = createRiichiScenarioContext()
        val result = build("mahjongcraft:riichi/debug/furiten_head_bump_chankan", context)
        val state = result.game.tableState
        val config = state.config as RiichiRuleConfig

        assertEquals(RonResolution.NEAREST_WINNER, config.multiRonPolicy.doubleRonResolution)
        assertEquals(
            expected = (context.currentGame.tableState.config as RiichiRuleConfig).copy(multiRonPolicy = config.multiRonPolicy),
            actual = config,
        )
        assertTrue(state.canRobKan(offset = 2, type = GameAction.KanType.ADDED_KAN))
        assertTrue(state.canRobKan(offset = 0, type = GameAction.KanType.ADDED_KAN))
    }

    /**
     * 由 registry 建立指定振聽情境。
     *
     * @param id 情境的完整識別碼。
     * @param context 情境使用的目前對局輸入。
     * @return 建立後的情境結果。
     */
    private fun build(
        id: String,
        context: DebugGameScenarioContext = createRiichiScenarioContext(),
    ): DebugGameScenarioResult = registry.get(id)!!.build(context)

    /** 振聽情境共用的規則選項與牌面。 */
    private companion object {
        /** 房間設定可選的赤寶牌張數。 */
        val RED_DORA_COUNTS: List<Int> = listOf(0, 3, 4)

        /** 一萬，振聽情境中的等待牌。 */
        val ONE_CHARACTER: Tile = Tile.Numeric(Tile.Suit.Character, 1)

        /** 四萬，振聽情境中的等待牌。 */
        val FOUR_CHARACTER: Tile = Tile.Numeric(Tile.Suit.Character, 4)

        /** 九萬，情境中不觸發鳴牌的摸切牌。 */
        val NINE_CHARACTER: Tile = Tile.Numeric(Tile.Suit.Character, 9)

        /** 九索，情境中不觸發鳴牌的摸切牌。 */
        val NINE_BAMBOO: Tile = Tile.Numeric(Tile.Suit.Bamboo, 9)
    }
}
