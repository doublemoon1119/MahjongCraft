package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** 驗證操作按鈕與倒數的入場動畫。 */
class MouseModePromptAnimationTest {
    /** 右邊的按鈕先出現，左邊的依序跟上，最後都停在定位。 */
    @Test
    fun `buttons arrive one after another from the right`() {
        assertEquals(0f, MouseModePromptAnimation.buttonProgress(Duration.ZERO, order = 0))
        val middle = List(3) { MouseModePromptAnimation.buttonProgress(80.milliseconds, order = it) }

        assertTrue(middle[0] > middle[1] && middle[1] > middle[2], "Progress $middle")
        assertTrue(List(8) { MouseModePromptAnimation.buttonProgress(1.seconds, order = it) }.all { it == 1f })
    }

    /** 倒數放大一次後回到原本的大小。 */
    @Test
    fun `the countdown grows once and returns to its size`() {
        assertEquals(1f, MouseModePromptAnimation.countdownScale(Duration.ZERO), absoluteTolerance = 0.001f)
        assertTrue(MouseModePromptAnimation.countdownScale(125.milliseconds) in 1.1f..1.15f)
        assertEquals(1f, MouseModePromptAnimation.countdownScale(10.seconds), absoluteTolerance = 0.001f)
    }
}
