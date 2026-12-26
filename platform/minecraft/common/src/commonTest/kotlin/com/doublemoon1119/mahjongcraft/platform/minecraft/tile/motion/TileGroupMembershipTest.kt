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

    /** 加入時還看不到的牌出現時已經完全跟著移動。 */
    @Test
    fun `a tile that joins unseen follows at once`() {
        val group = TileGroupMembership(durationTicks = 10.0)
        group.update(setOf(first), time = 0.0)
        group.update(setOf(first, second), time = 1.0, unseen = setOf(second))
        assertEquals(1.0, group.weightOf(second))
        group.update(setOf(first, second), time = 2.0)
        assertEquals(1.0, group.weightOf(second))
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

    /** 還沒完全加入就離開的牌從頭計算離開的時間，跟著移動多少從當下繼續。 */
    @Test
    fun `a tile that leaves while still joining takes the full time to leave`() {
        val group = TileGroupMembership(durationTicks = 10.0)
        group.update(setOf(first), time = 0.0)
        group.update(setOf(first, second), time = 5.0)
        group.update(setOf(first), time = 5.0)
        assertEquals(0.0, group.departedTicks(second), 1e-9)
        assertEquals(0.5, group.weightOf(second), 1e-9)
        assertEquals(0.5, group.departureWeightOf(second), 1e-9)

        group.update(setOf(first), time = 14.0)
        assertEquals(9.0, group.departedTicks(second), 1e-9)
        assertTrue(second in group.tileIds)
        group.update(setOf(first), time = 15.0)
        assertTrue(second !in group.tileIds)
    }

    /** 離開到一半又回來的牌從當下的程度繼續，不會跳動。 */
    @Test
    fun `a tile that comes back continues from where it was`() {
        val group = TileGroupMembership(durationTicks = 10.0)
        group.update(setOf(first), time = 0.0)
        group.update(emptySet(), time = 3.0)
        val leaving = group.weightOf(first)
        group.update(setOf(first), time = 3.0)
        assertEquals(leaving, group.weightOf(first), 1e-9)
        group.update(setOf(first), time = 20.0)
        assertEquals(1.0, group.weightOf(first))
    }
}
