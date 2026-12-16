package com.doublemoon1119.mahjongcraft.flow.server.game.rulecall

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.ProgressionChainBrokenException
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VersionedGame
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證一次操作的規則失敗紀錄。 */
class RuleFailureLedgerTest {
    /** 規則丟出的失敗原樣往外傳，紀錄中的依據是規則讀到的對局與版本。 */
    @Test
    fun `a rule failure is recorded with the input it ran on`() = runTest {
        val (first, _) = twoVersions()
        val failure = IllegalStateException("rule")
        val ledger = RuleFailureLedger.open()

        val thrown = assertFailsWith<IllegalStateException> { ledger.track { ruleStep(first) { throw failure } } }

        assertTrue(thrown === failure || thrown.cause === failure, "協程在除錯模式下可能改丟以原失敗為 cause 的副本")
        assertEquals(0, failure.suppressedExceptions.size)
        assertEquals(first, ledger.claim(thrown, first.venueId))
    }

    /** 沒有開紀錄時，規則邊界不記錄。 */
    @Test
    fun `a failure outside any ledger has no evidence`() = runTest {
        val (first, _) = twoVersions()

        val thrown = assertFailsWith<IllegalStateException> { ruleStep(first) { throw IllegalStateException("rule") } }

        assertNull(RuleFailureLedger.open().claim(thrown, first.venueId))
    }

    /** 取消不記錄。 */
    @Test
    fun `cancellation is not recorded`() = runTest {
        val (first, _) = twoVersions()
        val ledger = RuleFailureLedger.open()

        val thrown = assertFailsWith<CancellationException> { ledger.track { ruleStep(first) { throw CancellationException("cancelled") } } }

        assertNull(ledger.claim(thrown, first.venueId))
    }

    /** 工作已被取代（例如推進鏈已不能接續）不是規則失敗，不記錄。 */
    @Test
    fun `superseded work is not recorded`() = runTest {
        val (first, _) = twoVersions()
        val ledger = RuleFailureLedger.open()

        val thrown = assertFailsWith<ProgressionChainBrokenException> { ledger.track { ruleStep(first) { throw ProgressionChainBrokenException(first.venueId) } } }

        assertNull(ledger.claim(thrown, first.venueId))
    }

    /** 失敗再經過外層規則邊界時，保留最接近規則的那一份。 */
    @Test
    fun `the innermost input wins`() = runTest {
        val (first, second) = twoVersions()
        assertNotEquals(first, second)
        val ledger = RuleFailureLedger.open()

        val thrown = assertFailsWith<IllegalStateException> {
            ledger.track { ruleStep(second) { ruleStep(first) { throw IllegalStateException("rule") } } }
        }

        assertEquals(first, ledger.claim(thrown, first.venueId))
    }

    /** 規則失敗被包裝後，沿 cause 鏈找得到依據；沒有紀錄的鏈沒有依據。 */
    @Test
    fun `evidence is found through the cause chain`() = runTest {
        val (first, _) = twoVersions()
        val ledger = RuleFailureLedger.open()
        val inner = assertFailsWith<IllegalStateException> { ledger.track { ruleStep(first) { throw IllegalStateException("rule") } } }

        assertNull(ledger.claim(RuntimeException("plain", IllegalStateException("no evidence")), first.venueId))
        assertEquals(first, ledger.claim(RuntimeException("wrapper", RuntimeException("middle", inner)), first.venueId))
    }

    /** 規則之外的失敗經過外層規則邊界時，不歸給規則。 */
    @Test
    fun `a failure outside the rule is not attributed`() = runTest {
        val (first, _) = twoVersions()
        val ledger = RuleFailureLedger.open()

        val thrown = assertFailsWith<IllegalStateException> {
            ledger.track { ruleStep(first) { outsideRule { throw IllegalStateException("projection") } } }
        }

        assertNull(ledger.claim(thrown, first.venueId))
    }

    /** 同一個失敗實例在兩次操作中丟出、交錯處置時，各自取得自己的依據。 */
    @Test
    fun `the same instance thrown by two operations keeps separate evidence`() = runTest {
        val (first, second) = twoVersions()
        val cached = IllegalStateException("cached rule failure")
        val firstOperation = RuleFailureLedger.open()
        val secondOperation = RuleFailureLedger.open()

        assertFailsWith<IllegalStateException> { firstOperation.track { ruleStep(first) { throw cached } } }
        assertFailsWith<IllegalStateException> { secondOperation.track { ruleStep(second) { throw cached } } }

        assertEquals(second, secondOperation.claim(cached, second.venueId))
        assertEquals(first, firstOperation.claim(cached, first.venueId))
        assertNull(firstOperation.claim(cached, first.venueId))
    }

    /** 同一份紀錄裡，處置過的實例再次被規則丟出時不再有依據，交由呼叫端原樣丟出。 */
    @Test
    fun `a handled failure is not attributed again`() = runTest {
        val (first, second) = twoVersions()
        val cached = IllegalStateException("cached rule failure")
        val ledger = RuleFailureLedger.open()

        assertFailsWith<IllegalStateException> { ledger.track { ruleStep(first) { throw cached } } }
        assertEquals(first, ledger.claim(cached, first.venueId))
        assertFailsWith<IllegalStateException> { ledger.track { ruleStep(second) { throw cached } } }

        assertNull(ledger.claim(cached, second.venueId))
    }

    /** 內層處置過的失敗再經過外層規則邊界，外層也不會重新歸給規則。 */
    @Test
    fun `a failure handled by an inner ledger stays handled outside`() = runTest {
        val (first, second) = twoVersions()
        val outer = RuleFailureLedger.open()

        val thrown = assertFailsWith<IllegalStateException> {
            outer.track {
                ruleStep(second) {
                    val inner = RuleFailureLedger.open()
                    try {
                        inner.track { ruleStep(first) { throw IllegalStateException("rule") } }
                    } catch (failure: IllegalStateException) {
                        assertNull(inner.claim(failure, Uuid.random()))
                        throw failure
                    }
                }
            }
        }

        assertNull(outer.claim(thrown, second.venueId))
    }

    /** 內層沒有處置的失敗，外層仍取得最接近規則的依據。 */
    @Test
    fun `an unhandled inner record reaches the outer ledger`() = runTest {
        val (first, second) = twoVersions()
        val outer = RuleFailureLedger.open()

        val thrown = assertFailsWith<IllegalStateException> {
            outer.track { ruleStep(second) { RuleFailureLedger.open().let { inner -> inner.track { ruleStep(first) { throw IllegalStateException("rule") } } } } }
        }

        assertEquals(first, outer.claim(thrown, first.venueId))
    }

    /** 其他場地的依據不採用。 */
    @Test
    fun `evidence of another venue is not claimed`() = runTest {
        val (first, _) = twoVersions()
        val ledger = RuleFailureLedger.open()
        val thrown = assertFailsWith<IllegalStateException> { ledger.track { ruleStep(first) { throw IllegalStateException("rule") } } }

        assertNull(ledger.claim(thrown, Uuid.random()))
        assertNull(ledger.claim(thrown, first.venueId))
    }

    /**
     * 內層處置一個失敗時，整條 cause 鏈（不只選到的最深原因）在外層也記為已處置：之後 cause 被拆掉，外層只看得到外層的失敗，
     * 仍沒有依據。沒有經過內層處置的同樣失敗，拆掉 cause 之後外層取得外層失敗自己的依據。
     */
    @Test
    fun `an inner claim marks the whole cause chain handled`() = runTest {
        val (first, second) = twoVersions()
        for (claimedInside in listOf(true, false)) {
            val outer = RuleFailureLedger.open()
            val inner = outer.track { RuleFailureLedger.open() }
            val cause = IllegalStateException("inner rule")
            val wrapper = CyclicFailure("outer rule").apply { next = cause }
            inner.record(cause, RuleFailureLedger.Attribution.Rule(first))
            inner.record(wrapper, RuleFailureLedger.Attribution.Rule(second))
            if (claimedInside) assertNull(inner.claim(wrapper, Uuid.random()))

            wrapper.next = null

            assertEquals(if (claimedInside) null else second, outer.claim(wrapper, second.venueId), "claimed inside: $claimedInside")
        }
    }

    /** cause 鏈循環時查找會結束。 */
    @Test
    fun `a cause cycle ends the search`() = runTest {
        val first = CyclicFailure("first")
        val second = CyclicFailure("second")
        first.next = second
        second.next = first

        assertNull(RuleFailureLedger.open().claim(first, Uuid.random()))
    }

    /**
     * 取得同一個場地的兩個不同版本。
     *
     * @return 寫入前與寫入後讀到的對局與版本。
     */
    private suspend fun twoVersions(): Pair<VersionedGame, VersionedGame> {
        val store = AuthoritativeStateStore()
        val game = Game(FakeTableStateFactory.create(), GameFlowConfig())
        store.update { state -> AuthoritativeStateUpdate(state.copy(games = state.games + (game.id to game)), Unit) }
        val first = store.getGameVersioned(game.id)
        store.update { state -> AuthoritativeStateUpdate(state.copy(games = state.games + (game.id to game.copy(inactiveRoundStreak = 1))), Unit) }
        return first to store.getGameVersioned(game.id)
    }

    /**
     * cause 可以指向任意失敗的測試失敗，用來組出循環。
     *
     * @param message 用來辨認失敗。
     * @property next 這個失敗的 cause。
     */
    private class CyclicFailure(message: String) : RuntimeException(message) {
        var next: Throwable? = null

        override val cause: Throwable? get() = next
    }
}
