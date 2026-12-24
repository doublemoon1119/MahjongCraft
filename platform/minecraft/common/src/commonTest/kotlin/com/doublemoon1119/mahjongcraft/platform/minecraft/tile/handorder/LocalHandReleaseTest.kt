package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證本機排列的手牌只在整副翻開時整副交回，完成的手牌等共享呈現排序時才交回。 */
class LocalHandReleaseTest {
    /** 手牌的主人。 */
    private val owner = Uuid.random()

    /** 手牌。 */
    private val hand = List(3) { Uuid.random() }.toSet()

    /** 還在打牌、只有部分牌翻開時維持本機排列。 */
    @Test
    fun `hands in play stay arranged locally`() {
        assertFalse(release(faceUpIds = setOf(hand.first())))
        assertFalse(release(handIds = emptySet(), faceUpIds = emptySet()))
    }

    /** 整副翻開時交回共享呈現。 */
    @Test
    fun `fully revealed hands are released`() {
        assertTrue(release(faceUpIds = hand))
    }

    /** 主人完成後整副手牌等共享呈現換位置才交回，其他人的手牌只有公開的牌這樣交回。 */
    @Test
    fun `a finished hand waits for the shared layout to move it`() {
        val evidence = setOf(hand.first())
        fun releaseOnMove(finished: Set<Uuid>) = LocalHandRelease.releaseOnMoveIds(owner, hand, finished, evidence)

        assertEquals(hand, releaseOnMove(finished = setOf(owner)))
        assertEquals(evidence, releaseOnMove(finished = setOf(Uuid.random())))
    }

    /**
     * 以預設的手牌判斷。
     *
     * @param handIds 手牌。
     * @param faceUpIds 已翻成正面的牌。
     * @return 是否交回共享呈現。
     */
    private fun release(
        handIds: Set<Uuid> = hand,
        faceUpIds: Set<Uuid> = emptySet(),
    ) = LocalHandRelease.isReleased(handIds, faceUpIds)
}
