package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

/** 驗證倒數文字的顏色。 */
class DecisionTimerTextTest {
    /** 沒有保留時間時，最後幾秒的基本時間也變成警告的顏色。 */
    @Test
    fun `the last seconds turn red when asked to`() {
        val critical = decisionTimerParts(base = 0.seconds, reserve = 3.seconds).single().color

        assertEquals(critical, decisionTimerParts(base = 3.seconds, reserve = 0.seconds, warnsAtEnd = true).single().color)
        assertEquals(setOf(critical), decisionTimerParts(base = 2.seconds, reserve = 3.seconds, warnsAtEnd = true).map { it.color }.toSet())
    }

    /** 還有足夠的保留時間，或沒有要求警告時，基本時間維持平常的顏色。 */
    @Test
    fun `the base time keeps its color while enough time is left`() {
        val normal = decisionTimerParts(base = 20.seconds, reserve = 0.seconds).single().color

        assertEquals(normal, decisionTimerParts(base = 3.seconds, reserve = 20.seconds, warnsAtEnd = true).first().color)
        assertEquals(normal, decisionTimerParts(base = 3.seconds, reserve = 0.seconds).single().color)
    }
}
