package com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** 驗證結算期間把牌桌調暗的漸變。 */
class MouseModeBackdropFadeTest {
    /** 漸漸調暗，調暗後維持不變，最後漸漸恢復。 */
    @Test
    fun `the table dims and brightens gradually`() {
        val fade = MouseModeBackdropFade()
        fade.advance(dimmed = true, elapsed = 100.milliseconds)
        assertTrue(fade.opacity in 0.1..0.9, "The opacity is ${fade.opacity}")
        repeat(5) {
            fade.advance(dimmed = true, elapsed = 1.seconds)
            assertEquals(1.0, fade.opacity)
        }

        fade.advance(dimmed = false, elapsed = 100.milliseconds)
        assertTrue(fade.opacity in 0.1..0.9, "The opacity is ${fade.opacity}")
        fade.advance(dimmed = false, elapsed = 1.seconds)
        assertEquals(0.0, fade.opacity)
    }

    /** 立刻恢復時不留下任何調暗。 */
    @Test
    fun `resetting brightens at once`() {
        val fade = MouseModeBackdropFade()
        fade.advance(dimmed = true, elapsed = 1.seconds)
        fade.reset()
        assertEquals(0.0, fade.opacity)
    }
}
