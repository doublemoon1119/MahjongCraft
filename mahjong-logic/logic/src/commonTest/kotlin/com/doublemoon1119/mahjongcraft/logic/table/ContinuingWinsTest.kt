package com.doublemoon1119.mahjongcraft.logic.table

import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 依贏家手牌組件判斷本局是否已有人胡牌後繼續打。 */
class ContinuingWinsTest {
    /** 沒有玩家記著贏家手牌時，摸完牌牆是一般流局。 */
    @Test
    fun `a round without continuing wins ends in an exhaustive draw`() {
        val state = FakeTableStateFactory.create()

        assertFalse(state.hasContinuingWins)
        assertEquals(RoundCompletionClassification.EXHAUSTIVE_DRAW, state.wallExhaustionClassification)
    }

    /** 有玩家記著贏家手牌時，摸完牌牆不算流局。 */
    @Test
    fun `a round with continuing wins ends with the wall exhausted after wins`() {
        val base = FakeTableStateFactory.create()
        val winner = base.players.first()
        val state = base.copy(
            players = base.players.map { player ->
                if (player.id == winner.id) {
                    player.copy(
                        components = player.components.with(BuiltInPlayerComponents.WINNER_HAND, WinnerHand(WinnerHandPose.STANDING, WinnerHandAudience.OWNER)),
                    )
                } else {
                    player
                }
            },
        )

        assertTrue(state.hasContinuingWins)
        assertEquals(RoundCompletionClassification.WALL_EXHAUSTED_AFTER_WINS, state.wallExhaustionClassification)
    }
}
