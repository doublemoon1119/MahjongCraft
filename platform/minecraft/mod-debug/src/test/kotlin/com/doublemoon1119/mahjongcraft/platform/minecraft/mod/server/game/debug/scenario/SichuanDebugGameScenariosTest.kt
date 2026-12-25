package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario

import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.rules.sichuan.flow.server.SichuanRuleDecisionResolver
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.SichuanRuleModule
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanAfterWin
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleModuleIds
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull

/** 驗證四川麻將驗收情境通過權威情境驗證，並以呼叫者當莊家開始換三張。 */
class SichuanDebugGameScenariosTest {
    private val registry = DebugGameScenarioRegistry()
    private val validator = DebugGameScenarioValidator(scenarioModuleRegistry)

    /** 開局情境換成四川麻將、呼叫者當莊家、每人十三張，局首的第一個選擇是全部玩家一起換三張。 */
    @Test
    fun `opening scenario starts a sichuan round with the invoker as dealer`() {
        val context = createRiichiScenarioContext()
        val result = registry.get(SCENARIO_ID)!!.build(context)
        validator.validate(context, result.asNewMatch())
        val state = result.game.tableState
        val config = assertIs<SichuanRuleConfig>(state.config)

        assertEquals(context.invokingPlayerId, state.dealerPlayerId)
        assertEquals(List(state.players.size) { HAND_SIZE }, state.players.map { it.hand.allTiles.size })
        val step = assertNotNull(
            actual = SichuanRuleDecisionResolver.begin(
                timing = RuleDecisionTiming.ROUND_START,
                tableState = state,
                ruleModule = SichuanRuleModule(SichuanRuleModuleIds.SICHUAN, config),
            ),
        )
        assertEquals(SichuanRuleDecisionResolver.EXCHANGE_STEP, step.stepId)
        assertEquals(state.players.map { it.id }.toSet(), step.inputSpecsByPlayerId.keys)
    }

    /**
     * 自摸後本局繼續的兩個情境：呼叫者可以自摸，之後換下家摸牌；其他三家都沒有對子，呼叫者下一次摸到的不是缺的花色。
     */
    @Test
    fun `continuing win scenarios offer the invoker a self draw`() {
        mapOf(
            "mahjongcraft:sichuan/debug/blood_battle_win" to SichuanAfterWin.BLOOD_BATTLE,
            "mahjongcraft:sichuan/debug/blood_flow_win" to SichuanAfterWin.BLOOD_FLOW,
        ).forEach { (id, afterWin) ->
            val context = createRiichiScenarioContext()
            val result = registry.get(id)!!.build(context)
            validator.validate(context, result.asNewMatch())
            val state = result.game.tableState
            val config = assertIs<SichuanRuleConfig>(state.config, id)
            val invoker = state.players.single { it.id == context.invokingPlayerId }

            assertEquals(afterWin, config.afterWin, id)
            assertFalse(config.freeDiscardAfterWin, id)
            assertEquals(invoker, state.players[state.currentPlayerIndex], id)
            assertNotNull(SichuanRuleModule(SichuanRuleModuleIds.SICHUAN, config).declareTsumo(state, invoker), id)
            state.players.filter { it.id != invoker.id }.forEach { other ->
                assertEquals(HAND_SIZE, other.hand.tiles.map { it.tile }.toSet().size, id)
            }
            val nextOwnDraw = state.tileWall.getAllTiles()[state.players.size - 1].tile
            assertEquals(Tile.Numeric(Tile.Suit.Dot, 9), nextOwnDraw, id)
        }
    }

    /** 別家和呼叫者的牌的兩個情境：呼叫者碰過五筒又摸到五筒，下家與對家都能和這張牌，上家不能。 */
    @Test
    fun `claimed win scenarios let two opponents win on the drawn tile`() {
        mapOf(
            "mahjongcraft:sichuan/debug/blood_battle_claimed_win" to SichuanAfterWin.BLOOD_BATTLE,
            "mahjongcraft:sichuan/debug/blood_flow_claimed_win" to SichuanAfterWin.BLOOD_FLOW,
        ).forEach { (id, afterWin) ->
            val context = createRiichiScenarioContext()
            val result = registry.get(id)!!.build(context)
            validator.validate(context, result.asNewMatch())
            val state = result.game.tableState
            val config = assertIs<SichuanRuleConfig>(state.config, id)
            val module = SichuanRuleModule(SichuanRuleModuleIds.SICHUAN, config)
            val invokerIndex = state.players.indexOfFirst { it.id == context.invokingPlayerId }
            val drawn = assertNotNull(state.players[invokerIndex].hand.lastDrawn, id)

            assertEquals(afterWin, config.afterWin, id)
            assertEquals(drawn.tile, state.players[invokerIndex].hand.melds.single().tiles.map { it.tile }.distinct().single(), id)
            val waits = (1 until state.players.size).map { offset ->
                val opponent = state.players[(invokerIndex + offset) % state.players.size]
                module.declareTsumo(state, opponent.copy(hand = opponent.hand.copy(lastDrawn = drawn))) != null
            }
            assertEquals(listOf(true, true, false), waits, id)
        }
    }

    private companion object {
        /** 開局情境。 */
        const val SCENARIO_ID = "mahjongcraft:sichuan/debug/opening"

        /** 莊家摸第一張牌前的手牌張數。 */
        const val HAND_SIZE = 13
    }
}
