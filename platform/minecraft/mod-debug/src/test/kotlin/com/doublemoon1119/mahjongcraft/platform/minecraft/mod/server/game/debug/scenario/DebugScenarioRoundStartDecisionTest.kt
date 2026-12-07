package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundDecisionBasis
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [openRoundStartDecision] 以重讀到的對局開窗，場地已不是這一局或開窗失敗時拒絕載入。 */
class DebugScenarioRoundStartDecisionTest {
    /** 這次載入寫入的對局。 */
    private val loaded = Game(tableState = FakeTableStateFactory.create(), flowConfig = GameFlowConfig(), matchId = Uuid.random(), openingGeneration = 2L)

    /** 傳給開窗的依據。 */
    private val bases = mutableListOf<RoundDecisionBasis>()

    /** 同一局時以重讀到的對局（含之後的決策修訂）作為依據開窗。 */
    @Test
    fun `the same round opens with the re-read game as its basis`() = runBlocking {
        val current = loaded.copy(decisionRevision = 5L)

        assertNull(open(current, Outcome.Success(true)))

        assertEquals(listOf(RoundDecisionBasis.of(current)), bases)
    }

    /** 場次、開局世代或局序已不同，或場地沒有對局時不開窗並拒絕載入。 */
    @Test
    fun `a table that moved on does not open the decision`() = runBlocking {
        val movedOn = listOf(
            loaded.copy(matchId = Uuid.random()),
            loaded.copy(openingGeneration = 3L),
            loaded.copy(tableState = loaded.tableState.copy(roundSerial = 1)),
            null,
        )

        movedOn.forEach { current -> assertNotNull(open(current, Outcome.Success(true)), current.toString()) }

        assertTrue(bases.isEmpty())
    }

    /** 規則不需要選擇時繼續載入。 */
    @Test
    fun `a round without a decision keeps loading`() = runBlocking {
        assertNull(open(loaded, Outcome.Success(false)))
    }

    /** 開窗交易回報局面已不同、對局已不存在或場次已中止時拒絕載入，且原因各不相同。 */
    @Test
    fun `a failed window rejects the load`() = runBlocking {
        val failures = listOf(
            GameError.Superseded(loaded.id),
            GameError.GameNotFound(loaded.id),
            GameError.MatchAborted(loaded.id, "test_reason"),
        )

        val reasons = failures.map { error -> assertNotNull(open(loaded, Outcome.Error(error)), error.toString()) }

        assertEquals(reasons.size, reasons.toSet().size)
        assertTrue(reasons.last().contains("test_reason"))
    }

    /**
     * 以 [current] 作為重讀結果開窗。
     *
     * @param current 重讀到的對局。
     * @param result 開窗的結果。
     * @return [openRoundStartDecision] 回報的拒絕原因。
     */
    private suspend fun open(current: Game?, result: Outcome<Boolean, GameError>): String? = openRoundStartDecision(
        loaded = loaded,
        currentGame = { current },
        begin = { basis -> result.also { bases += basis } },
    )
}
