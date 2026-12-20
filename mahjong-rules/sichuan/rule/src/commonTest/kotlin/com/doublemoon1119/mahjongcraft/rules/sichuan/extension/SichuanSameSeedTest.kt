package com.doublemoon1119.mahjongcraft.rules.sichuan.extension

import com.doublemoon1119.mahjongcraft.extension.testing.v0.ExtensionTestSeat
import com.doublemoon1119.mahjongcraft.extension.testing.v0.ExtensionTestTable
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionConfig
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/** 四川麻將有碰、槓、換三張與定缺，同樣的種子打出的整場歷史必須完全相同，副露與規則選擇也不例外。 */
class SichuanSameSeedTest {
    /** 主持人與三位 AI 用同樣的種子打兩場，主持人逾時後交給自動操作代打；整場歷史相同，而且其中有人碰或槓。 */
    @Test
    fun `the same seed gives the same history with calls and rule choices`() = runTest {
        suspend fun play(): List<HistoryFact> {
            val table = ExtensionTestTable.create(
                extensions = listOf(SichuanMahjongExtension),
                config = GameConfig(SichuanRuleConfig(), GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds))),
                seats = listOf(ExtensionTestSeat.Human) + List(3) { ExtensionTestSeat.Ai() },
            )
            assertIs<Outcome.Success<Unit>>(table.start(seatOrder = table.playerIds()))
            do {
                table.runAutomatic(maxSteps = MAX_STEPS)
            } while (table.game()?.isMatchOver == false && table.advanceTime(TIMEOUT))
            assertEquals(null, table.game(), "The match did not finish")
            return table.historyFacts()
        }

        val first = play()
        val second = play()

        assertTrue(
            actual = first.any { fact -> fact is HistoryFact.ReactionResolved && (fact.resolvedAction is GameAction.Pon || fact.resolvedAction is GameAction.Kan) },
            message = "No one called a discard, so meld identifiers were not exercised",
        )
        assertTrue(first.any { it is HistoryFact.RuleDecisionStarted }, "No rule choice was opened")
        assertEquals(first, second)
    }

    private companion object {
        /** 一整場四位 AI 對局所需的自動步驟上限。 */
        const val MAX_STEPS = 100_000

        /** 讓主持人的決定逾時的時間，比規則選擇的 30 秒長。 */
        val TIMEOUT = 60.seconds
    }
}
