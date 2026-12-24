package com.doublemoon1119.mahjongcraft.rules.guobiao.ai

import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.RuleDecisionAiContext
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.logic.table.toSnapshot
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoRuleModule
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.table
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.action.GuobiaoGameAction
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.flower.GuobiaoFlowerRuleDecisionIds
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** 電腦玩家在開局的補花選擇。 */
class GuobiaoRuleDecisionAiTest {
    /** 不論選項順序，有全部補的選項時就全部補。 */
    @Test
    fun `computer players replace all opening flowers`() {
        val options = listOf(GuobiaoFlowerRuleDecisionIds.REPLACE_ONE_FLOWER, GuobiaoFlowerRuleDecisionIds.REPLACE_ALL_FLOWERS, GuobiaoFlowerRuleDecisionIds.KEEP_FLOWERS)

        assertEquals(RuleDecisionSubmission.Choice(GuobiaoFlowerRuleDecisionIds.REPLACE_ALL_FLOWERS), decide(options))
    }

    /** 只有一張花時交給預設提交，也就是第一個選項的補花。 */
    @Test
    fun `a single flower uses the default submission`() {
        assertNull(decide(listOf(GuobiaoGameAction.RevealFlower.id, GuobiaoFlowerRuleDecisionIds.KEEP_FLOWERS)))
    }

    /** 取得電腦玩家對指定選項的提交。 */
    private fun decide(options: List<String>): RuleDecisionSubmission? {
        val config = GuobiaoRuleConfig(optionalFlowerReplacement = true)
        val table = table(config = config)
        val selfId = table.dealerPlayerId
        val context = RuleDecisionAiContext(
            snapshot = table.toSnapshot(setOf(selfId)),
            selfId = selfId,
            timing = RuleDecisionTiming.ROUND_START,
            stepId = GuobiaoFlowerRuleDecisionIds.CHOOSE_OPENING_FLOWERS,
            inputSpec = RuleDecisionInputSpec.SingleChoice(options),
        )
        return GuobiaoRuleDecisionAi.decide(context, GuobiaoRuleModule(GuobiaoRuleModuleIds.GUOBIAO, config))
    }
}
