package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation

import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionIdentity
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionPhase
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [DebugFastCountdown] 的宣告：只允許宣告的場地中符合條件的決策，每個宣告各自關掉。 */
class DebugFastCountdownTest {
    /** 只有符合條件的決策可以加速，自己的回合與其他場地不受影響；宣告都關掉之後不再加速。 */
    @Test
    fun `only the declared decisions of the venue may run fast`() {
        val countdown = DebugFastCountdown()
        val venueId = Uuid.random()
        val reaction = decision(PlayerDecisionPhase.DISCARD_REACTION)
        val ownTurn = decision(PlayerDecisionPhase.OWN_TURN)
        assertFalse(countdown.allows(venueId, reaction))

        val first = countdown.open(venueId) { it.phase == PlayerDecisionPhase.DISCARD_REACTION }
        val second = countdown.open(venueId) { it.phase == PlayerDecisionPhase.DISCARD_REACTION }
        assertTrue(countdown.allows(venueId, reaction))
        assertFalse(countdown.allows(venueId, ownTurn), "The own turn keeps its normal speed")
        assertFalse(countdown.allows(Uuid.random(), reaction))

        first.close()
        first.close()
        assertTrue(countdown.allows(venueId, reaction), "The second declaration is still open")
        second.close()
        assertFalse(countdown.allows(venueId, reaction))
    }

    /**
     * 一個決策。
     *
     * @param phase 決策種類。
     * @return 決策。
     */
    private fun decision(phase: PlayerDecisionPhase): PlayerDecisionIdentity = PlayerDecisionIdentity(
        matchId = Uuid.random(),
        roundSerial = 0,
        openingGeneration = 0L,
        phase = phase,
        occasionId = null,
        ownTurnRevision = null,
    )
}
