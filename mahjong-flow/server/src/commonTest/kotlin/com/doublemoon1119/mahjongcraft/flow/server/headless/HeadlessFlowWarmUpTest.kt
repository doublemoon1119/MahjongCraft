package com.doublemoon1119.mahjongcraft.flow.server.headless

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiDecisionExecutor
import com.doublemoon1119.mahjongcraft.flow.server.id.IdSource
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.threeplayer.ThreePlayerRiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.testing.bundledHeadlessFlowRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.testMatchSeed
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.uuid.Uuid

class HeadlessFlowWarmUpTest {
    /** 內建規則的登記。 */
    private val registries = bundledHeadlessFlowRegistries()

    /** 每條內建規則都能以預設設定開局，並推進到步數上限。牌局固定，不會遇到開局就流局或和牌。 */
    @Test
    fun `every bundled rule opens and advances up to the step limit`() = runTest {
        val warmUp = warmUp(maxSteps = STEPS)
        val configs: List<MahjongRuleConfig> = listOf(RiichiRuleConfig(), ThreePlayerRiichiRuleConfig(), SichuanRuleConfig(), TaiwanRuleConfig(), GuobiaoRuleConfig(), HongKongRuleConfig())

        val steps = configs.associate { it::class.simpleName to warmUp.run(defaultConfig(it)) }

        assertEquals(configs.associate { it::class.simpleName to STEPS }, steps)
    }

    /** 步數上限為 0 時只開局，不推進。 */
    @Test
    fun `a zero step limit only opens the match`() = runTest {
        assertEquals(0, warmUp(maxSteps = 0).run(defaultConfig(RiichiRuleConfig())))
    }

    /** 負的步數上限在建立時就被拒絕。 */
    @Test
    fun `a negative step limit is rejected`() {
        assertFailsWith<IllegalArgumentException> { warmUp(maxSteps = -1) }
    }

    /**
     * 建立使用內建規則的熱身。
     *
     * @param maxSteps 開局後最多推進的步數。
     * @return 熱身。
     */
    private fun warmUp(maxSteps: Int) = HeadlessFlowWarmUp(
        registries = registries,
        decisionExecutor = AiDecisionExecutor.direct(failurePolicy = ExtensionFailurePolicy.Default),
        maxSteps = maxSteps,
        matchSeed = testMatchSeed(0),
        ids = sequentialIds(),
    )

    /**
     * 依順序產生識別碼。
     *
     * @return 每次建立都從頭開始的來源。
     */
    private fun sequentialIds(): IdSource {
        var next = 0L
        return IdSource { Uuid.fromLongs(0L, ++next) }
    }

    /**
     * 新房間採用的設定：規則需要玩家選擇時附上規則提供的預設選擇時間，例如四川麻將開局的換牌。
     *
     * @param rule 規則設定。
     * @return 對局設定。
     */
    private fun defaultConfig(rule: MahjongRuleConfig): GameConfig {
        val moduleId = registries.moduleRegistry.getModule(rule).id
        val ruleDecision = registries.ruleDecisionResolverRegistry.findDefaultConfig(moduleId, rule)
        return GameConfig(ruleConfig = rule, flowConfig = GameFlowConfig(ruleDecision = ruleDecision))
    }

    private companion object {
        /** 測試推進的步數。 */
        const val STEPS = 8
    }
}
