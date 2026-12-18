package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario

import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.rules.sichuan.flow.server.SichuanRuleDecisionResolver
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.SichuanRuleModule
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleModuleIds
import kotlin.test.Test
import kotlin.test.assertEquals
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

    private companion object {
        /** 開局情境。 */
        const val SCENARIO_ID = "mahjongcraft:sichuan/debug/opening"

        /** 莊家摸第一張牌前的手牌張數。 */
        const val HAND_SIZE = 13
    }
}
