package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario

import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionResolution
import com.doublemoon1119.mahjongcraft.logic.table.TileReplacementRounds
import com.doublemoon1119.mahjongcraft.rules.guobiao.flow.server.GuobiaoFlowerRuleDecisionResolver
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoRuleModule
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.action.GuobiaoGameAction
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoPlayerTileAreaIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.flower.GuobiaoFlowerReplacement
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.flower.GuobiaoFlowerRuleDecisionIds
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** 驗證國標麻將驗收情境通過權威情境驗證，補花後呼叫者可以自摸。 */
class GuobiaoDebugGameScenariosTest {
    private val registry = DebugGameScenarioRegistry()
    private val validator = DebugGameScenarioValidator(scenarioModuleRegistry)

    /** 開局補花時呼叫者亮出兩張花、下家亮出一張花，補完後呼叫者當莊家並可以自摸。 */
    @Test
    fun `opening flowers scenario leaves the invoker ready to win by self draw`() {
        val context = createRiichiScenarioContext()
        val result = registry.get("mahjongcraft:guobiao/debug/opening_flowers")!!.build(context)
        validator.validate(context, result.asNewMatch())
        val state = result.game.tableState
        val module = GuobiaoRuleModule(GuobiaoRuleModuleIds.GUOBIAO, assertIs<GuobiaoRuleConfig>(state.config))
        val step = assertNotNull(GuobiaoFlowerRuleDecisionResolver.begin(RuleDecisionTiming.ROUND_START, state, module))
        val decision = PendingRuleDecision(
            id = Uuid.random(),
            timing = RuleDecisionTiming.ROUND_START,
            step = step,
        )

        val opened = GuobiaoFlowerRuleDecisionResolver.resolve(state, decision, module).tableState
        val invokerIndex = opened.players.indexOfFirst { it.id == context.invokingPlayerId }
        val flowers = List(opened.players.size) { offset ->
            opened.players[(invokerIndex + offset) % opened.players.size].tileAreas[GuobiaoPlayerTileAreaIds.FLOWERS]?.tiles.orEmpty().size
        }

        assertEquals(context.invokingPlayerId, opened.dealerPlayerId)
        assertEquals(listOf(2, 1, 0, 0), flowers)
        assertNotNull(module.declareTsumo(opened, opened.players[invokerIndex]))
    }

    /** 可以不補花的情境先詢問呼叫者，留著後下家補花，呼叫者之後補到的兩張牌正好湊成和牌。 */
    @Test
    fun `optional flowers scenario lets the invoker win after replacing the kept flowers`() {
        val context = createRiichiScenarioContext()
        val result = registry.get("mahjongcraft:guobiao/debug/optional_flowers")!!.build(context)
        validator.validate(context, result.asNewMatch())
        val state = result.game.tableState
        val module = GuobiaoRuleModule(GuobiaoRuleModuleIds.GUOBIAO, assertIs<GuobiaoRuleConfig>(state.config))

        fun answer(resolution: RuleDecisionResolution, option: String): RuleDecisionResolution {
            val step = assertNotNull(resolution.nextStep)
            val decision = PendingRuleDecision(
                id = Uuid.random(),
                timing = RuleDecisionTiming.ROUND_START,
                step = step,
                submissionsByPlayerId = step.inputSpecsByPlayerId.keys.associateWith { RuleDecisionSubmission.Choice(option) },
            )
            return GuobiaoFlowerRuleDecisionResolver.resolve(resolution.tableState, decision, module)
        }

        val step = assertNotNull(GuobiaoFlowerRuleDecisionResolver.begin(RuleDecisionTiming.ROUND_START, state, module))
        val asked = GuobiaoFlowerRuleDecisionResolver.resolve(state, PendingRuleDecision(id = Uuid.random(), timing = RuleDecisionTiming.ROUND_START, step = step), module)
        assertEquals(setOf(context.invokingPlayerId), asked.nextStep?.inputSpecsByPlayerId?.keys)
        val opened = answer(answer(asked, GuobiaoFlowerRuleDecisionIds.KEEP_FLOWERS), GuobiaoGameAction.RevealFlower.id)
        assertNull(opened.nextStep)

        val outcome = TileReplacementRounds.process(opened.tableState, listOf(context.invokingPlayerId), GuobiaoFlowerReplacement)
        val replaced = assertIs<TileReplacementRounds.Outcome.Completed>(outcome).tableState
        val invoker = replaced.players.first { it.id == context.invokingPlayerId }
        assertEquals(2, invoker.tileAreas[GuobiaoPlayerTileAreaIds.FLOWERS]?.tiles?.size)
        assertNotNull(module.declareTsumo(replaced, invoker))
    }
}
