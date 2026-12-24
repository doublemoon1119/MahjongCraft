package com.doublemoon1119.mahjongcraft.rules.guobiao.extension

import com.doublemoon1119.mahjongcraft.extension.testing.v0.ExtensionTestSeat
import com.doublemoon1119.mahjongcraft.extension.testing.v0.ExtensionTestTable
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.component.GuobiaoTableComponents
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoGameLength
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/** 打完整場與一局國標麻將，驗證換位、補花與存讀檔。 */
class GuobiaoFullMatchTest {
    /** 十六局打完才結束，每圈換位，過程中會補花、存檔讀回後繼續。同樣的種子得到相同的歷史。 */
    @Test
    fun `a full match changes seats and repeats with the same seed`() = runTest {
        val first = play()
        val rounds = first.mapNotNull { fact ->
            when (fact) {
                is HistoryFact.MatchStarted -> fact.tableState
                is HistoryFact.RoundStarted -> fact.tableState
                else -> null
            }
        }
        val original = rounds.first().players.let { players -> List(4) { players[(rounds.first().dealerIndex + it) % 4].id } }

        assertEquals(16, rounds.size)
        assertEquals(listOf(0, 1, 2, 3, 1, 0, 3, 2, 2, 3, 1, 0, 3, 2, 0, 1), rounds.map { original.indexOf(it.dealerPlayerId) })
        assertTrue(rounds.all { round -> round.players.sumOf { it.score } == 0 }, "Points were created or lost")
        assertTrue(first.any { it is HistoryFact.TileReplacementRoundResolved }, "No flower was replaced")
        assertEquals(first, play())
    }

    /** 每一步之後都存檔再讀回，包括花牌已亮出、還沒補牌的時候，整場結果仍與不存檔時相同。 */
    @Test
    fun `reloading after every step does not change the match`() = runTest {
        var reloadedPendingFlower = false
        val reloaded = playOneRound { table ->
            if (table.tableState()?.components?.get(GuobiaoTableComponents.PENDING_FLOWER_REPLACEMENT) != null) reloadedPendingFlower = true
            table.saveAndReload()
        }

        assertTrue(reloadedPendingFlower, "No drawn flower was waiting for its replacement")
        assertEquals(playOneRound {}, reloaded)
        assertEquals(0, reloaded.players.sumOf { it.score })
    }

    /**
     * 逐步打完一局，取得最後的桌況。
     *
     * @param afterStep 每一步之後執行的動作。
     */
    private suspend fun playOneRound(afterStep: suspend (ExtensionTestTable) -> Unit): TableState {
        val table = ExtensionTestTable.create(
            extensions = listOf(GuobiaoMahjongExtension),
            config = GameConfig(GuobiaoRuleConfig(), GameFlowConfig()),
            seats = listOf(ExtensionTestSeat.Human) + List(3) { ExtensionTestSeat.Ai() },
        )
        assertIs<Outcome.Success<Unit>>(table.start(seatOrder = table.playerIds()))
        var last = checkNotNull(table.tableState())
        while (table.tableState() != null) {
            // 一步就停下時會以例外回報還沒結束。
            val isWaiting = runCatching { table.runAutomatic(maxSteps = 1) }.isSuccess
            table.tableState()?.let { last = it }
            if (isWaiting && !table.advanceTime(TIMEOUT)) break
            if (table.tableState() != null) afterStep(table)
        }
        return last
    }

    /** 四位玩家都逾時代打，打完一整場並取得歷史。 */
    private suspend fun play(): List<HistoryFact> {
        val table = ExtensionTestTable.create(
            extensions = listOf(GuobiaoMahjongExtension),
            config = GameConfig(GuobiaoRuleConfig(gameLength = GuobiaoGameLength.FourWinds), GameFlowConfig()),
            seats = List(4) { ExtensionTestSeat.Human },
        )
        assertIs<Outcome.Success<Unit>>(table.start(seatOrder = table.playerIds()))
        table.saveAndReload()
        do {
            table.runAutomatic(maxSteps = MAX_STEPS)
        } while (table.game()?.isMatchOver == false && table.advanceTime(TIMEOUT))
        assertEquals(null, table.game(), "The match did not finish")
        return table.historyFacts()
    }

    private companion object {
        /** 一整場對局所需的自動步驟上限。 */
        const val MAX_STEPS = 100_000

        /** 讓主持人的決定逾時的時間。 */
        val TIMEOUT = 60.seconds
    }
}
