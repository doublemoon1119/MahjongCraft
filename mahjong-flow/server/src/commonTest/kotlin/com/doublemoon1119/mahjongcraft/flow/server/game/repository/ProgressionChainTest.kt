package com.doublemoon1119.mahjongcraft.flow.server.game.repository

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueCommitReceipt
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueWriteKind
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VersionedGame
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [withProgressionChain] 與真實權威儲存區的交易內檢查。 */
class ProgressionChainTest {
    /** 權威儲存區。 */
    private val store = AuthoritativeStateStore()

    /** 使用真實權威儲存區的儲存庫。 */
    private val repository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)

    /** 推進自己的連續寫入（純校正、決策變更）都通過，鏈尾跟到最後一筆，只有決策變更算進展。 */
    @Test
    fun `own consecutive writes advance the tip and count only decision progress`() = runTest {
        val game = createGame()

        val chain = assertNotNull(
            actual = withProgressionChain(store.getGameVersioned(game.id), game.matchId) { chain ->
                correct(game.id)
                assertEquals(1, chain.receiptCount)
                assertEquals(0, chain.progressCount)
                repository.updateGame(game.id) { it?.copy(isMatchOver = true) to Unit }
                assertEquals(2, chain.receiptCount)
                assertEquals(1, chain.progressCount)
                correct(game.id)
                chain
            },
        )

        assertEquals(store.getGameVersioned(game.id), chain.tip)
        assertEquals(3, chain.receiptCount)
        assertEquals(1, chain.progressCount)
        assertEquals(true, chain.lastProgress?.after?.isMatchOver)
        assertTrue(chain.closed)
        assertFalse(chain.stale)
        assertFalse(chain.broken)
    }

    /** 推進途中有鏈外的寫入時，不論是純校正、決策變更、改回原值或等值重載，下一筆寫入都在交易內被拒並記下過期，對局不變。 */
    @Test
    fun `a write outside the chain rejects the next chained write`() = runTest {
        val interruptions: List<Pair<String, suspend (Game) -> Unit>> = listOf(
            "correction" to { game -> correctOutside(game.id) },
            "decision change" to { game -> outside { repository.updateGame(game.id) { it?.copy(isMatchOver = true) to Unit } } },
            "content restored" to { game ->
                correctOutside(game.id)
                outside { repository.updateGame(game.id) { it?.copy(automaticControlRevision = game.automaticControlRevision) to Unit } }
            },
            "equal reload" to { _ -> store.load(store.snapshot()) },
        )
        for ((name, interrupt) in interruptions) {
            val game = createGame()
            val start = store.getGameVersioned(game.id)
            var interrupted: VersionedGame? = null

            withProgressionChain(start, game.matchId) { chain ->
                interrupt(game)
                interrupted = store.getGameVersioned(game.id)
                assertFailsWith<ProgressionChainBrokenException>(name) { correct(game.id) }
                assertTrue(chain.stale, name)
                assertEquals(start, chain.tip, name)
            }

            assertEquals(interrupted, store.getGameVersioned(game.id), name)
        }
    }

    /** 讀取點核對：讀到的不是鏈尾時丟出並記下過期；是鏈尾時通過。 */
    @Test
    fun `a read that is not the tip marks the chain stale`() = runTest {
        val game = createGame()

        withProgressionChain(store.getGameVersioned(game.id), game.matchId) { chain ->
            correct(game.id)
            checkVenueScopes(store.getGameVersioned(game.id))
            assertFalse(chain.stale)
            correctOutside(game.id)
            assertFailsWith<ProgressionChainBrokenException> { checkVenueScopes(store.getGameVersioned(game.id)) }
            assertTrue(chain.stale)
        }
    }

    /** 讀到的對局符合停止條件（例如離線暫停）時，鏈記下過期，之後的寫入被拒，對局不變。 */
    @Test
    fun `a chain stops once its stop condition holds`() = runTest {
        val game = createGame()
        var stop = false

        withProgressionChain(store.getGameVersioned(game.id), game.matchId, stopsWhen = { stop }) { chain ->
            correct(game.id)
            stop = true
            val tip = chain.tip
            assertFailsWith<ProgressionChainBrokenException> { correct(game.id) }
            assertTrue(chain.stale)
            assertEquals(tip, store.getGameVersioned(game.id))
        }
    }

    /** 已知過期的鏈，即使場地仍是這一場、版本仍是鏈尾，之後的寫入也被拒，對局不變。 */
    @Test
    fun `a stale chain rejects later writes at the tip`() = runTest {
        val game = createGame()

        withProgressionChain(store.getGameVersioned(game.id), game.matchId) { chain ->
            chain.markStale()
            val tip = chain.tip
            assertEquals(tip, store.getGameVersioned(game.id))
            assertFailsWith<ProgressionChainBrokenException> { correct(game.id) }
            assertEquals(tip, store.getGameVersioned(game.id))
        }
    }

    /** 同場地同場次的巢狀推進沿用外層的鏈：內層返回後鏈仍開啟，外層可以再寫入。 */
    @Test
    fun `a nested chain for the same match shares the outer chain`() = runTest {
        val game = createGame()

        withProgressionChain(store.getGameVersioned(game.id), game.matchId) { outer ->
            withProgressionChain(store.getGameVersioned(game.id), game.matchId) { inner ->
                assertSame(outer, inner)
                correct(game.id)
            }
            assertFalse(outer.closed)
            correct(game.id)
            assertEquals(2, outer.receiptCount)
            assertEquals(store.getGameVersioned(game.id), outer.tip)
        }
    }

    /** 同場地另一場的巢狀推進丟出過期，外層記下過期。 */
    @Test
    fun `a nested chain for another match stops the outer chain`() = runTest {
        val game = createGame()

        withProgressionChain(store.getGameVersioned(game.id), game.matchId) { outer ->
            assertFailsWith<ProgressionChainBrokenException> {
                withProgressionChain(store.getGameVersioned(game.id), Uuid.random()) { }
            }
            assertTrue(outer.stale)
        }
    }

    /** 起點不是指定的場次時不開鏈。 */
    @Test
    fun `a start of another match opens no chain`() = runTest {
        val game = createGame()

        assertNull(withProgressionChain(store.getGameVersioned(game.id), Uuid.random()) { error("The block should not run") })
    }

    /** 帶著鏈的情境逸出、在鏈關閉後才執行的工作，即使版本仍是鏈尾也寫不進去；關閉後的回執也不再移動鏈尾。 */
    @Test
    fun `work escaping a closed chain cannot write through it`() = runTest {
        val game = createGame()
        lateinit var escaped: Deferred<Unit>
        val chain = assertNotNull(
            actual = withProgressionChain(store.getGameVersioned(game.id), game.matchId) { chain ->
                escaped = CoroutineScope(currentCoroutineContext() + Job()).async(start = CoroutineStart.LAZY) { correct(game.id) }
                chain
            },
        )
        val tip = chain.tip
        assertEquals(tip, store.getGameVersioned(game.id))

        assertFailsWith<ProgressionChainBrokenException> { escaped.await() }

        assertEquals(tip, store.getGameVersioned(game.id))
        chain.onCommitted(receiptFrom(tip, tip))
        assertEquals(tip, chain.tip)
        assertEquals(0, chain.receiptCount)
    }

    /** 回執的交易前版本不是鏈尾時斷鏈，之後的寫入一律被拒。 */
    @Test
    fun `a receipt that does not follow the tip breaks the chain`() = runTest {
        val game = createGame()

        withProgressionChain(store.getGameVersioned(game.id), game.matchId) { chain ->
            val start = chain.tip
            correctOutside(game.id)
            val skipped = store.getGameVersioned(game.id)
            chain.onCommitted(receiptFrom(skipped, skipped))
            assertTrue(chain.broken)
            assertEquals(start, chain.tip)
            assertFailsWith<ProgressionChainBrokenException> { chain.check(store.getGameVersioned(game.id)) }
        }
    }

    /** 決策進展的分類：對局出現或移除、換場、決策修訂改變；其餘為純校正。 */
    @Test
    fun `receipts are decision progress only when the decision changes`() = runTest {
        val game = createGame()
        val before = store.getGameVersioned(game.id)
        correct(game.id)
        val corrected = store.getGameVersioned(game.id)
        repository.updateGame(game.id) { it?.copy(isMatchOver = true) to Unit }
        val decided = store.getGameVersioned(game.id)

        assertFalse(receiptFrom(before, corrected).isDecisionProgress())
        assertTrue(receiptFrom(corrected, decided).isDecisionProgress())
        assertTrue(receiptFrom(before, VersionedGame(null, corrected.version)).isDecisionProgress())
        assertTrue(receiptFrom(VersionedGame(null, before.version), corrected).isDecisionProgress())
        val otherMatch = VersionedGame(corrected.game?.copy(matchId = Uuid.random()), corrected.version)
        assertTrue(receiptFrom(before, otherMatch).isDecisionProgress())
    }

    /** 在鏈內回房（移除對局）是自己的進展，鏈尾沒有對局。 */
    @Test
    fun `removing the game inside the chain moves the tip to the removal`() = runTest {
        val game = createGame()

        val chain = assertNotNull(
            actual = withProgressionChain(store.getGameVersioned(game.id), game.matchId) { chain ->
                repository.removeTableState(game.id)
                chain
            },
        )

        assertNull(chain.tip.game)
        assertEquals(1, chain.progressCount)
        assertFalse(chain.stale || chain.broken)
    }

    /**
     * 在鏈外對 [gameId] 寫入一筆純校正。
     *
     * @param gameId 場地。
     */
    private suspend fun CoroutineScope.correctOutside(gameId: Uuid) = outside { correct(gameId) }

    /**
     * 在這個作用域（沒有推進鏈）啟動另一個協程執行 [block]，並等它完成。
     *
     * @param block 鏈外的工作。
     */
    private suspend fun CoroutineScope.outside(block: suspend () -> Unit) {
        async { block() }.await()
    }

    /**
     * 寫入一筆不改變決策依據的純校正。
     *
     * @param gameId 場地。
     */
    private suspend fun correct(gameId: Uuid) {
        repository.updateGame(gameId) { it?.copy(automaticControlRevision = it.automaticControlRevision + 1) to Unit }
    }

    /**
     * 以兩次讀取組出回執。
     *
     * @param before 交易前。
     * @param after 交易後。
     * @return 回執。
     */
    private fun receiptFrom(before: VersionedGame, after: VersionedGame): VenueCommitReceipt = VenueCommitReceipt(
        venueId = before.venueId,
        before = before.game,
        after = after.game,
        beforeVersion = before.version,
        afterVersion = after.version,
        kind = VenueWriteKind.REGULAR,
    )

    /**
     * 建立並寫入一局。
     *
     * @return 寫入的對局。
     */
    private suspend fun createGame(): Game {
        val table = FakeRiichiTableStateFactory.create(
            id = Uuid.random(),
            players = listOf(FakeMahjongPlayerFactory.create()),
            config = RiichiRuleConfig(),
        )
        val game = Game(table, GameFlowConfig())
        repository.updateGame(table.id) { game to Unit }
        return game
    }
}
