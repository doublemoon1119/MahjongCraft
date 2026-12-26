package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證牌加入與離開一起移動的牌群時不會跳動。 */
class TileGroupMembershipTest {
    /** 一開始就在裡面的牌。 */
    private val first = Uuid.random()

    /** 後來才加入的牌。 */
    private val second = Uuid.random()

    /** 一開始就在裡面的牌完全跟著移動，後來加入的牌漸漸跟上。 */
    @Test
    fun `tiles that join later catch up gradually`() {
        val group = TileGroupMembership(durationTicks = 10.0)
        group.update(setOf(first), time = 100.0)
        assertEquals(1.0, group.weightOf(first))

        group.update(setOf(first, second), time = 100.0)
        assertEquals(0.0, group.weightOf(second))
        group.update(setOf(first, second), time = 105.0)
        assertEquals(0.5, group.weightOf(second), 1e-9)
        group.update(setOf(first, second), time = 120.0)
        assertEquals(1.0, group.weightOf(second))
        assertEquals(1.0, group.weightOf(first))
    }

    /** 離開的牌漸漸回到原位，回到之後不再保留。 */
    @Test
    fun `tiles that leave return gradually`() {
        val group = TileGroupMembership(durationTicks = 10.0)
        group.update(setOf(first), time = 0.0)
        group.update(emptySet(), time = 5.0)
        assertEquals(0.5, group.weightOf(first), 1e-9)
        assertEquals(5.0, group.departedTicks(first), 1e-9)
        assertEquals(setOf(first), group.tileIds)

        group.update(emptySet(), time = 10.0)
        assertTrue(group.tileIds.isEmpty())
        assertEquals(0.0, group.weightOf(first))
    }
}
