package com.doublemoon1119.mahjongcraft.flow.server.game.rulecall

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.RuleFailureLedger
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.outsideRule
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.ruleStep
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 驗證不能附 suppressed 的失敗同樣依紀錄歸屬。 */
class RuleFailureLedgerSuppressionTest {
    /** 規則之外、關閉 suppression 的失敗經過外層規則邊界時，仍不歸給規則。 */
    @Test
    fun `a suppression-disabled failure outside the rule is not attributed`() = runTest {
        val input = versionedGame()
        val ledger = RuleFailureLedger.open()
        val failure = SuppressionDisabledFailure("projection")

        val thrown = assertFailsWith<SuppressionDisabledFailure> { ledger.track { ruleStep(input) { outsideRule { throw failure } } } }

        assertTrue(thrown === failure || thrown.cause === failure, "協程在除錯模式下可能改丟以原失敗為 cause 的副本")
        assertNull(ledger.claim(thrown, input.venueId))
    }

    /** 規則丟出關閉 suppression 的失敗時，原樣往外傳並記下依據。 */
    @Test
    fun `a suppression-disabled rule failure is recorded`() = runTest {
        val input = versionedGame()
        val ledger = RuleFailureLedger.open()
        val failure = SuppressionDisabledFailure("rule")

        val thrown = assertFailsWith<SuppressionDisabledFailure> { ledger.track { ruleStep(input) { throw failure } } }

        assertTrue(thrown === failure || thrown.cause === failure, "協程在除錯模式下可能改丟以原失敗為 cause 的副本")
        assertEquals(input, ledger.claim(thrown, input.venueId))
    }

    /**
     * 建立一個場地的對局與版本。
     *
     * @return 讀到的對局與版本。
     */
    private suspend fun versionedGame() = AuthoritativeStateStore().let { store ->
        val game = Game(FakeTableStateFactory.create(), GameFlowConfig())
        store.update { state -> AuthoritativeStateUpdate(state.copy(games = state.games + (game.id to game)), Unit) }
        store.getGameVersioned(game.id)
    }

    /**
     * 建立時關閉 suppression 的測試失敗。
     *
     * @param message 用來辨認失敗。
     */
    private class SuppressionDisabledFailure(message: String) : RuntimeException(message, null, false, true)
}
