package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** 驗證滑鼠模式的提示顯示多久。 */
class MouseModeNoticeTest {
    /** 完整顯示三秒後淡出。 */
    @Test
    fun `a notice stays for three seconds and fades out`() {
        assertEquals(1f, MouseModeNotice.opacityAt(Duration.ZERO))
        assertEquals(1f, MouseModeNotice.opacityAt(3.seconds))
        assertEquals(0.5f, MouseModeNotice.opacityAt(3200.milliseconds), 1e-4f)
        assertEquals(0f, MouseModeNotice.opacityAt(4.seconds))
    }
}
