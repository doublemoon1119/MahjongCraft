package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.decision

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.GameAdvanceRotation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/** 驗證決策計時排程每個 tick 的接線：每張桌各自的工作、同一張桌不重疊、全域處理的頻率，以及卡住的桌不影響其他桌。 */
@OptIn(ExperimentalCoroutinesApi::class)
class DecisionTickProcessorTest {
    /** 每張桌每個週期在自己的 tick 處理一次，全域處理每個週期一次。 */
    @Test
    fun `each table is processed once per cycle on its own tick`() = runTest {
        val fixture = Fixture(this, cycleTicks = 20, games = games(2))

        val processedPerTick = List(20) {
            fixture.processed.clear()
            fixture.tick()
            fixture.processed.size
        }

        assertEquals(listOf(1, 1), processedPerTick.filter { it > 0 }, "Each table is processed once, on its own tick.")
        assertEquals(1, fixture.globalRuns)
    }

    /** 一張桌的工作卡住時，其他桌與全域處理照常進行；卡住的桌在工作結束前不會再啟動第二個工作。 */
    @Test
    fun `a stuck table neither blocks others nor runs twice`() = runTest {
        val fixture = Fixture(this, cycleTicks = 1, games = games(2))
        val (stuck, other) = fixture.games
        val release = CompletableDeferred<Unit>()
        fixture.gates[stuck] = release

        repeat(3) { fixture.tick() }

        assertEquals(1, fixture.started.count { it == stuck }, "A stuck table is not started again while its work runs.")
        assertEquals(3, fixture.processed.count { it == other })
        assertEquals(3, fixture.globalRuns)
        release.complete(Unit)
        runCurrent()
        fixture.tick()
        assertEquals(2, fixture.started.count { it == stuck }, "The table runs again once its work has ended.")
    }

    /** 全域處理卡住時不重疊，也不擋住各桌的處理。 */
    @Test
    fun `a stuck global work does not overlap or block the tables`() = runTest {
        val fixture = Fixture(this, cycleTicks = 1, games = games(1))
        val release = CompletableDeferred<Unit>()
        fixture.globalGate = release

        repeat(3) { fixture.tick() }

        assertEquals(1, fixture.globalRuns)
        assertEquals(3, fixture.processed.size)
        release.complete(Unit)
        runCurrent()
    }

    /** 世界凍結時各桌不處理、輪轉不前進；全域處理照伺服器 tick 的週期進行，卡住時維持到期，結束後的第一個 tick 啟動。 */
    @Test
    fun `frozen ticks skip the tables and keep the global cadence`() = runTest {
        val fixture = Fixture(this, cycleTicks = 4, games = games(1))
        val release = CompletableDeferred<Unit>()
        fixture.globalGate = release

        repeat(4) { fixture.frozenTick() }
        assertEquals(emptyList(), fixture.started)
        assertEquals(1, fixture.globalRuns)
        repeat(5) { fixture.frozenTick() }
        assertEquals(1, fixture.globalRuns, "A running global work stays due without overlapping.")
        release.complete(Unit)
        runCurrent()
        fixture.frozenTick()
        assertEquals(2, fixture.globalRuns, "Overdue global work starts on the first tick after the previous one ended.")

        repeat(4) { fixture.tick() }
        assertEquals(1, fixture.started.size, "The table is processed once in its first simulated cycle.")
    }

    /** 要求校正時，下一個伺服器 tick 就啟動，不等也不影響定期處理；上一個校正還沒結束時，期間的要求合併為結束後的一次。 */
    @Test
    fun `a requested correction starts on the next tick apart from the periodic work`() = runTest {
        val fixture = Fixture(this, cycleTicks = 20, games = emptyList())
        val maintenance = CompletableDeferred<Unit>()
        fixture.globalGate = maintenance
        repeat(20) { fixture.frozenTick() }
        assertEquals(1, fixture.globalRuns)

        fixture.processor.requestCorrection()
        fixture.frozenTick()
        assertEquals(1, fixture.correctionRuns, "A correction does not wait for the periodic work")
        assertEquals(1, fixture.globalRuns)
        fixture.frozenTick()
        assertEquals(1, fixture.correctionRuns, "A correction runs only when requested")

        val correction = CompletableDeferred<Unit>()
        fixture.correctionGate = correction
        fixture.processor.requestCorrection()
        fixture.frozenTick()
        assertEquals(2, fixture.correctionRuns)
        fixture.processor.requestCorrection()
        fixture.processor.requestCorrection()
        fixture.frozenTick()
        assertEquals(2, fixture.correctionRuns, "A running correction is not overlapped")
        fixture.correctionGate = null
        correction.complete(Unit)
        runCurrent()
        fixture.frozenTick()
        assertEquals(3, fixture.correctionRuns, "Requests made meanwhile start one correction afterwards")
        fixture.frozenTick()
        assertEquals(3, fixture.correctionRuns)
        maintenance.complete(Unit)
    }

    /** 對局移除後以同一 ID 重建時，舊工作還在跑就不啟動新的工作，避免同一張桌同時跑兩個。 */
    @Test
    fun `a table recreated while its old work runs waits for that work`() = runTest {
        val gameId = Uuid.random()
        val fixture = Fixture(this, cycleTicks = 1, games = listOf(gameId))
        val release = CompletableDeferred<Unit>()
        fixture.gates[gameId] = release
        fixture.tick()

        fixture.games = emptyList()
        fixture.tick()
        fixture.games = listOf(gameId)
        fixture.tick()

        assertEquals(1, fixture.started.count { it == gameId })
        release.complete(Unit)
        runCurrent()
        fixture.tick()
        assertEquals(2, fixture.started.count { it == gameId })
    }

    /**
     * 記錄每個呼叫的假資料。
     *
     * @property scope 啟動工作的測試作用域。
     * @param cycleTicks 一個週期的 tick 數。
     * @property games 目前進行中的對局。
     */
    private class Fixture(private val scope: TestScope, cycleTicks: Int, var games: List<Uuid>) {
        /** 已開始處理的桌，依開始順序。 */
        val started = mutableListOf<Uuid>()

        /** 已處理完的桌，依完成順序。 */
        val processed = mutableListOf<Uuid>()

        /** 處理到一半要等待的桌。 */
        val gates = mutableMapOf<Uuid, CompletableDeferred<Unit>>()

        /** 全域處理開始的次數。 */
        var globalRuns = 0

        /** 全域處理要等待時的訊號。 */
        var globalGate: CompletableDeferred<Unit>? = null

        /** 校正開始的次數。 */
        var correctionRuns = 0

        /** 校正要等待時的訊號。 */
        var correctionGate: CompletableDeferred<Unit>? = null

        /** 受測的處理。 */
        val processor = DecisionTickProcessor(
            rotation = GameAdvanceRotation(cycleTicks),
            launch = { block -> scope.launch { block() } },
            listGames = { games },
            processTable = { gameId ->
                started += gameId
                gates[gameId]?.await()
                processed += gameId
            },
            globalWork = {
                globalRuns++
                globalGate?.await()
            },
            correctionWork = {
                correctionRuns++
                correctionGate?.await()
            },
        )

        /** 執行一個世界有模擬的 tick，並讓這個 tick 啟動的工作跑到暫停點。 */
        fun tick() {
            processor.tickTables()
            processor.tickGlobal()
            scope.runCurrent()
        }

        /** 執行一個世界凍結的伺服器 tick，並讓這個 tick 啟動的工作跑到暫停點。 */
        fun frozenTick() {
            processor.tickGlobal()
            scope.runCurrent()
        }
    }

    /** [count] 個新對局。 */
    private fun games(count: Int): List<Uuid> = List(count) { Uuid.random() }
}
