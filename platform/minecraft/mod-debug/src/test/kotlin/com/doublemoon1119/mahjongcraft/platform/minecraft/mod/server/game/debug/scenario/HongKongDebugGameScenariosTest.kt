package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario

import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionResolution
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.rules.hongkong.flow.server.HongKongFlowerRuleDecisionResolver
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongRuleModule
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongLiabilityKind
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongPlayerComponents
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongPlayerTileAreaIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.fan.HongKongFanType
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.flower.HongKongFlowerRuleDecisionIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.scoring.HongKongHandValueResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證香港麻將驗收情境通過權威情境驗證，而且能走到各自要驗收的結果。 */
class HongKongDebugGameScenariosTest {
    private val registry = DebugGameScenarioRegistry()
    private val validator = DebugGameScenarioValidator(scenarioModuleRegistry)

    /** 開局補花時呼叫者亮出兩張花、下家亮出一張花，補完後呼叫者可以自摸大四喜。 */
    @Test
    fun `opening limit hand scenario leaves the invoker ready to win with big four winds`() {
        val scenario = load("opening_limit_hand")
        val opened = scenario.openingFlowers().tableState
        val flowers = List(opened.players.size) { offset ->
            opened.players[(scenario.invokerIndex + offset) % opened.players.size].tileAreas[HongKongPlayerTileAreaIds.FLOWERS]?.tiles.orEmpty().size
        }

        assertEquals(listOf(2, 1, 0, 0), flowers)
        val win = assertNotNull(scenario.module.declareTsumo(opened, opened.players[scenario.invokerIndex]))
        assertTrue(assertIs<HongKongHandValueResult>(win.handValueResult).fanResults.any { it.type == HongKongFanType.BigFourWinds })
    }

    /** 起手七張花的情境在亮出花牌後詢問呼叫者是否花糊。 */
    @Test
    fun `flower win scenario asks the invoker about seven flowers`() {
        val scenario = load("flower_win")
        val step = assertNotNull(scenario.openingFlowers().nextStep)

        assertEquals(HongKongFlowerRuleDecisionIds.FLOWER_WIN, step.stepId)
        assertEquals(setOf(scenario.state.players[scenario.invokerIndex].id), step.inputSpecsByPlayerId.keys)
    }

    /** 下家靠搶槓才達到起糊番數。呼叫者直接打出同一張牌時不能食糊。 */
    @Test
    fun `robbed kong scenario lets the next player win only by robbing the kong`() {
        val scenario = load("robbed_kong")
        val invoker = scenario.state.players[scenario.invokerIndex]
        val next = scenario.state.players[(scenario.invokerIndex + 1) % scenario.state.players.size]
        val tile = assertNotNull(invoker.hand.lastDrawn)

        assertNotNull(scenario.module.declareRon(scenario.state, next, tile, invoker.id, isRobbingKan = true))
        assertNull(scenario.module.declareRon(scenario.state, next, tile, invoker.id, isRobbingKan = false))
    }

    /** 呼叫者碰上家剛打出的牌後，上家依情境的原因包牌。 */
    @Test
    fun `liability scenarios make the previous player liable when the invoker calls`() {
        val expected = mapOf(
            "before_twelve_tile_liability" to HongKongLiabilityKind.TWELVE_TILES,
            "before_big_three_dragons_liability" to HongKongLiabilityKind.BIG_THREE_DRAGONS,
        )

        expected.forEach { (name, kind) ->
            val scenario = load(name)
            val reaction = assertIs<TurnPhase.AwaitingDiscardReaction>(scenario.state.turnPhase).reaction
            val invoker = scenario.state.players[scenario.invokerIndex]
            val called = scenario.state.players.first { it.id == reaction.discarderId }.discardPile.entries.single().tile
            val patch = scenario.module.beforeDiscardClaimed(invoker, MeldType.Pon, called, RelativeDirection.Left)

            assertEquals(kind, patch.values[HongKongPlayerComponents.LIABILITY]?.kind, name)
        }
    }

    /**
     * 建立情境並以權威情境驗證器檢查。
     *
     * @param name 情境名稱，不含前綴。
     * @return 建好的情境。
     */
    private fun load(name: String): Loaded {
        val context = createRiichiScenarioContext()
        val result = registry.get("mahjongcraft:hongkong/debug/$name")!!.build(context)
        validator.validate(context, result.asNewMatch())
        val state = result.game.tableState
        return Loaded(
            state = state,
            module = HongKongRuleModule(HongKongRuleModuleIds.HONG_KONG, assertIs<HongKongRuleConfig>(state.config)),
            invokerIndex = state.players.indexOfFirst { it.id == context.invokingPlayerId },
        )
    }

    /**
     * 建好的情境。
     *
     * @property state 桌況。
     * @property module 情境使用的規則模組。
     * @property invokerIndex 呼叫者的座位索引。
     */
    private class Loaded(val state: TableState, val module: HongKongRuleModule, val invokerIndex: Int) {
        /** 進行開局補花，直到補完或需要詢問。 */
        fun openingFlowers(): RuleDecisionResolution {
            val step = assertNotNull(HongKongFlowerRuleDecisionResolver.begin(RuleDecisionTiming.ROUND_START, state, module))
            val decision = PendingRuleDecision(id = Uuid.random(), timing = RuleDecisionTiming.ROUND_START, step = step)
            return HongKongFlowerRuleDecisionResolver.resolve(state, decision, module)
        }
    }
}
