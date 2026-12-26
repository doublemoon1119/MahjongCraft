package com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** 驗證什麼情況會自動離開滑鼠模式。 */
class MouseModeLeavePolicyTest {
    /** 坐在桌邊、沒有任何狀況的玩家。 */
    private val seated = MouseModePlayerCondition(
        alive = true,
        dimensionId = "minecraft:overworld",
        x = 0.0,
        y = 64.0,
        z = 0.0,
        hurtTicks = 0,
        inReach = true,
    )

    /** 沒有狀況時留在模式中。受傷的紅光正在消退也不算新的傷害。 */
    @Test
    fun `nothing happening keeps the mode`() {
        assertNull(leave(seated, seated))
        assertNull(leave(seated.copy(hurtTicks = 5), seated.copy(hurtTicks = 4)))
    }

    /** 受到傷害時離開，連續受傷也算。 */
    @Test
    fun `being hurt leaves the mode`() {
        assertEquals(MouseModeLeaveReason.HURT, leave(seated, seated.copy(hurtTicks = 10)))
        assertEquals(MouseModeLeaveReason.HURT, leave(seated.copy(hurtTicks = 3), seated.copy(hurtTicks = 10)))
    }

    /** 走遠時離開，還摸得到手牌時不離開。 */
    @Test
    fun `walking away leaves the mode`() {
        assertNull(leave(seated, seated.copy(x = 0.3)))
        assertEquals(MouseModeLeaveReason.TOO_FAR, leave(seated, seated.copy(x = 0.3, inReach = false)))
    }

    /** 傳送到遠處或另一個維度時直接離開。換座位移動到桌子另一側時不離開。 */
    @Test
    fun `teleporting away leaves the mode at once`() {
        assertEquals(MouseModeLeaveReason.TELEPORTED, leave(seated, seated.copy(x = 100.0, inReach = false)))
        assertEquals(MouseModeLeaveReason.TELEPORTED, leave(seated, seated.copy(dimensionId = "minecraft:the_nether")))
        assertNull(leave(seated, seated.copy(z = 4.0)))
    }

    /** 死亡優先於其他原因。 */
    @Test
    fun `dying comes before every other reason`() {
        assertEquals(MouseModeLeaveReason.DIED, leave(seated, seated.copy(alive = false, hurtTicks = 10, inReach = false), matchRunning = false))
    }

    /** 對局結束時離開。 */
    @Test
    fun `the end of the match leaves the mode`() {
        assertEquals(MouseModeLeaveReason.MATCH_ENDED, leave(seated, seated, matchRunning = false))
    }

    /** 兩個 tick 之間要離開的原因。 */
    private fun leave(previous: MouseModePlayerCondition, current: MouseModePlayerCondition, matchRunning: Boolean = true): MouseModeLeaveReason? = MouseModeLeavePolicy.reasonToLeave(previous, current, matchRunning)
}
