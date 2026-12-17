package com.doublemoon1119.mahjongcraft.flow.server.game.round

import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleContractViolationException
import com.doublemoon1119.mahjongcraft.flow.server.api.settlement.v0.WinSettlementScores
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.module.WinSettlementResult
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.uuid.Uuid

/** 驗證和牌結算的契約檢查與分數合併。 */
class WinSettlementScoresTest {
    /** 四位各 30000 點的玩家。 */
    private val players: List<MahjongPlayer> = listOf(Wind.EAST, Wind.SOUTH, Wind.WEST, Wind.NORTH).map { FakeMahjongPlayerFactory.create(it).copy(score = 30000) }

    private val east = players[0].id
    private val south = players[1].id
    private val west = players[2].id

    /** 雙響與額外收付合併成每位玩家的新分數，沒有變動的玩家不列出。 */
    @Test
    fun `valid settlements and extras combine into new scores`() {
        val scores = WinSettlementScores.resolve(
            ruleId = RULE_ID,
            players = players,
            settlements = mapOf(
                south to WinSettlementResult(8000, mapOf(east to 8000)),
                west to WinSettlementResult(1000, mapOf(east to 1000)),
            ),
            extraDeltas = mapOf(south to 300, east to -300),
        )

        assertEquals(mapOf(east to players[0].score - 9300, south to players[1].score + 8300, west to players[2].score + 1000), scores)
    }

    /** 沒有任何付款的零分和牌是合法的，分數不變。 */
    @Test
    fun `a zero settlement changes no score`() {
        assertEquals(emptyMap(), WinSettlementScores.resolve(RULE_ID, players, mapOf(south to WinSettlementResult(0, emptyMap()))))
    }

    /** 付款者不在本場時拒絕，不只替贏家加分。 */
    @Test
    fun `a payer outside the game is rejected`() {
        assertRejected(mapOf(south to WinSettlementResult(1000, mapOf(Uuid.random() to 1000))))
    }

    /** 贏家替自己付款時拒絕。 */
    @Test
    fun `a winner paying its own win is rejected`() {
        assertRejected(mapOf(south to WinSettlementResult(1000, mapOf(south to 1000))))
    }

    /** 付款金額不是正數時拒絕。 */
    @Test
    fun `a non-positive payment is rejected`() {
        assertRejected(mapOf(south to WinSettlementResult(0, mapOf(east to 1000, west to -1000))))
    }

    /** 贏家所得和付款總額不同時拒絕，不憑空增減點數。 */
    @Test
    fun `gains that differ from payments are rejected`() {
        assertRejected(mapOf(south to WinSettlementResult(1000, mapOf(east to 500))))
    }

    /** 合併後分數超出整數範圍時拒絕，即使每筆付款都能以整數表示。 */
    @Test
    fun `a score that overflows is rejected`() {
        assertRejected(mapOf(south to WinSettlementResult(Int.MAX_VALUE, mapOf(east to Int.MAX_VALUE))))
        assertRejected(
            settlements = mapOf(
                south to WinSettlementResult(Int.MAX_VALUE, mapOf(east to Int.MAX_VALUE)),
                west to WinSettlementResult(Int.MAX_VALUE, mapOf(east to Int.MAX_VALUE)),
            ),
        )
    }

    /** 最終分數都在範圍內，但合併後的變動量超出整數範圍時拒絕。 */
    @Test
    fun `a score change that overflows is rejected even when the final scores fit`() {
        val extremes = players.map { player ->
            when (player.id) {
                east -> player.copy(score = Int.MAX_VALUE)
                south, west -> player.copy(score = -2_000_000_000)
                else -> player
            }
        }
        val settlements = mapOf(
            south to WinSettlementResult(Int.MAX_VALUE, mapOf(east to Int.MAX_VALUE)),
            west to WinSettlementResult(Int.MAX_VALUE, mapOf(east to Int.MAX_VALUE)),
        )

        assertFailsWith<RuleContractViolationException> { WinSettlementScores.resolve(RULE_ID, extremes, settlements) }
    }

    /**
     * 斷言結算以規則契約錯誤拒絕。
     *
     * @param settlements 以贏家索引的和牌結算。
     */
    private fun assertRejected(settlements: Map<Uuid, WinSettlementResult>) {
        assertFailsWith<RuleContractViolationException> { WinSettlementScores.resolve(RULE_ID, players, settlements) }
    }

    private companion object {
        /** 測試用的規則模組識別碼。 */
        const val RULE_ID = "test:rule"
    }
}
