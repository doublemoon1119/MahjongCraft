package com.doublemoon1119.mahjongcraft.flow.server.game.abort

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.FakeGameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.readGame
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證 [GameAbortHandler] 的預設實作：[GameAbortHandler.abortAfterFailure] 在診斷產生失敗時仍會中止，讀取點中止交給 [GameAbortHandler.abort]。 */
class GameAbortHandlerTest {
    /** 測試用的對局。 */
    private val game = Game(tableState = FakeRiichiTableStateFactory.create(id = Uuid.random(), config = RiichiRuleConfig()), flowConfig = GameFlowConfig())

    /** 診斷產生丟出一般例外時，以備用診斷中止一次並回傳中止結果。 */
    @Test
    fun `an ordinary diagnostic failure still aborts with the fallback`() = runTest {
        val diagnostics = mutableListOf<String>()
        val handler = GameAbortHandler { _, _, diagnostic ->
            diagnostics += diagnostic
            true
        }

        assertTrue(handler.abortAfterFailure(game, "test:broken", UnprintableFailure(IllegalStateException("cannot print"))))

        assertEquals(listOf("${UnprintableFailure::class.simpleName}: diagnostic unavailable (${IllegalStateException::class.simpleName})"), diagnostics)
    }

    /** 診斷產生丟出錯誤時，先以備用診斷中止一次，再丟出該錯誤。 */
    @Test
    fun `a fatal diagnostic failure is thrown after the abort`() = runTest {
        val fatal = DiagnosticFatalError()
        var aborts = 0
        val handler = GameAbortHandler { _, _, _ ->
            aborts++
            true
        }

        val thrown = assertFailsWith<DiagnosticFatalError> { handler.abortAfterFailure(game, "test:broken", UnprintableFailure(fatal)) }

        assertSame(fatal, thrown)
        assertEquals(1, aborts)
    }

    /** 診斷產生丟出取消時，先以備用診斷中止一次，再丟出同一個取消。 */
    @Test
    fun `a cancellation while formatting is thrown after the abort`() = runTest {
        val cancelled = CancellationException("formatting")
        var aborts = 0
        val handler = GameAbortHandler { _, _, _ ->
            aborts++
            true
        }

        val thrown = assertFailsWith<CancellationException> { handler.abortAfterFailure(game, "test:broken", UnprintableFailure(cancelled)) }

        assertSame(cancelled, thrown)
        assertEquals(1, aborts)
    }

    /** 讀取點中止的預設實作把讀到的對局、原因與診斷原樣交給 [GameAbortHandler.abort]，回傳它的結果。 */
    @Test
    fun `a reading abort defaults to the value abort`() = runTest {
        val calls = mutableListOf<Triple<Game, String, String>>()
        val handler = GameAbortHandler { expected, reasonId, diagnostic ->
            calls += Triple(expected, reasonId, diagnostic)
            false
        }
        val reading = assertNotNull(FakeGameRepository().apply { setGame(game) }.readGame(game.id))

        assertFalse(handler.abortIfCurrent(reading, "test:missing", "missing"))

        assertEquals(listOf(Triple(game, "test:missing", "missing")), calls)
    }

    /**
     * 取得訊息時丟出 [printFailure] 的失敗，模擬無法產生診斷的規則例外。
     *
     * @property printFailure 取得訊息時丟出的失敗。
     */
    private class UnprintableFailure(private val printFailure: Throwable) : RuntimeException() {
        override val message: String get() = throw printFailure
    }

    /** 測試用的嚴重錯誤。 */
    private class DiagnosticFatalError : Error("diagnostic fatal error")
}
