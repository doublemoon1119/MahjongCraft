package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [DebugDecisionTimerHold] 的持有：每個持有各自關掉，場地有任一個沒關的持有時停住。 */
class DebugDecisionTimerHoldTest {
    /** 兩個持有時，較早的持有晚關不放開較晚的持有；兩個都關掉才放開。重複關掉沒有作用，其他場地不受影響。 */
    @Test
    fun `a venue stays held until every handle is closed`() {
        val holds = DebugDecisionTimerHold()
        val venueId = Uuid.random()
        val otherVenueId = Uuid.random()
        assertFalse(holds.holds(venueId))

        val first = holds.open(venueId)
        val second = holds.open(venueId)
        assertTrue(holds.holds(venueId))
        assertFalse(holds.holds(otherVenueId))

        first.close()
        first.close()
        assertTrue(holds.holds(venueId), "The second handle still holds the venue")
        second.close()
        assertFalse(holds.holds(venueId))

        val third = holds.open(venueId)
        first.close()
        assertTrue(holds.holds(venueId), "A late close of an earlier handle does not release a later one")
        third.close()
        assertFalse(holds.holds(venueId))
    }
}
