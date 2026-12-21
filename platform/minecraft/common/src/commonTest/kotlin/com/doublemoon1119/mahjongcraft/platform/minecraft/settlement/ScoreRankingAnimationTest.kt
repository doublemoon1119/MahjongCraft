package com.doublemoon1119.mahjongcraft.platform.minecraft.settlement

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPlayer
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPresentation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [ScoreRankingAnimation] 的規則中立動畫測試。 */
class ScoreRankingAnimationTest {
    /** 驗證大幅跨名次時會依連續位置逐一經過中間名次。 */
    @Test
    fun `moves through intermediate live ranks`() {
        val players = List(4) { index ->
            ScoreRankingPlayer(
                playerId = Uuid.random(),
                seatIndex = index,
                isAi = false,
                previousScore = 10_000 - index * 1_000,
                currentScore = if (index == 3) 20_000 else 9_000 - index * 1_000,
                previousRank = index + 1,
                currentRank = if (index == 3) 1 else index + 2,
            )
        }
        val presentation = ScoreRankingPresentation(players)

        val startRanks = ScoreRankingAnimation.liveRanks(ScoreRankingAnimation.rows(presentation, 0.0))
        val middleRanks = ScoreRankingAnimation.liveRanks(ScoreRankingAnimation.rows(presentation, 0.35))
        val finalRanks = ScoreRankingAnimation.liveRanks(ScoreRankingAnimation.rows(presentation, 1.0))

        assertEquals(4, startRanks.getValue(players[3].playerId))
        assertEquals(2, middleRanks.getValue(players[3].playerId))
        assertEquals(1, finalRanks.getValue(players[3].playerId))
    }

    /** 分數從極低變到極高時，動畫中途的分數與變化量照實際方向前進，不會溢位反轉。 */
    @Test
    fun `extreme score changes animate in the right direction`() {
        val player = ScoreRankingPlayer(Uuid.random(), 0, false, -1_500_000_000, 1_500_000_000, 1, 1)

        val row = ScoreRankingAnimation.rows(ScoreRankingPresentation(listOf(player)), 0.5).single()

        assertTrue(row.score > -1_500_000_000)
        assertTrue(row.delta in 1L..3_000_000_000L)
    }

    /** 驗證最後一幀的分數與變化量精確等於權威終點。 */
    @Test
    fun `converges exactly to authoritative scores`() {
        val player = ScoreRankingPlayer(Uuid.random(), 0, false, Int.MAX_VALUE - 10, Int.MAX_VALUE, 1, 1)

        val row = ScoreRankingAnimation.rows(ScoreRankingPresentation(listOf(player)), 1.0).single()

        assertEquals(Int.MAX_VALUE, row.score)
        assertEquals(10L, row.delta)
        assertEquals(1.0, row.position)
    }
}
