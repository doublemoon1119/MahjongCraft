package com.doublemoon1119.mahjongcraft.flow.server.game.round

import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleContractViolationException
import com.doublemoon1119.mahjongcraft.flow.server.api.settlement.v0.ScoreChanges
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** 驗證多筆點數變動的合併與套用。 */
class ScoreChangesTest {
    /** 四位各 0 點的玩家。 */
    private val players: List<MahjongPlayer> = listOf(Wind.EAST, Wind.SOUTH, Wind.WEST, Wind.NORTH).map { FakeMahjongPlayerFactory.create(it).copy(score = 0) }

    /** 東家玩家的識別碼。 */
    private val east = players[0].id

    /** 南家玩家的識別碼。 */
    private val south = players[1].id

    /** 多筆變動按玩家合併後套用，變動表列出任一筆提到的玩家。 */
    @Test
    fun `changes are merged per player and applied`() {
        val applied = ScoreChanges.apply(RULE_ID, players, mapOf(east to 12000, south to -4000), mapOf(east to 300, south to 0))

        assertEquals(mapOf(east to 12300, south to -4000), applied.deltas)
        assertEquals(listOf(12300, -4000, 0, 0), applied.players.map { it.score })
    }

    /** 每筆都在整數範圍，合併後的變動量超出時拒絕，即使舊分為零時前後差看起來一致。 */
    @Test
    fun `a merged change that overflows is rejected`() {
        assertFailsWith<RuleContractViolationException> {
            ScoreChanges.apply(RULE_ID, players, mapOf(east to 12000), mapOf(east to Int.MAX_VALUE))
        }
    }

    /** 變動量在範圍內但套用後的分數超出時拒絕。 */
    @Test
    fun `a score that overflows after the change is rejected`() {
        val rich = players.map { if (it.id == east) it.copy(score = Int.MAX_VALUE - 100) else it }

        assertFailsWith<RuleContractViolationException> { ScoreChanges.apply(RULE_ID, rich, mapOf(east to 1000)) }
    }

    /** 測試共用的常數。 */
    private companion object {
        /** 測試用的規則模組識別碼。 */
        const val RULE_ID = "test:rule"
    }
}
