package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario

import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.rules.guobiao.flow.server.GuobiaoFlowerRuleDecisionResolver
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoRuleModule
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoPlayerTileAreaIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleModuleIds
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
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
}
