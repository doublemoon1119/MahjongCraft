package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 驗證任何一個條件成立時就隱藏玩家的狀態介面。 */
class PlayerHudHidingHookTest {
    /** 全部條件都不成立時才畫出來。 */
    @Test
    fun `the player hud is hidden while any condition holds`() {
        var first = false
        var second = false
        PlayerHudHidingHook.addCondition { first }
        PlayerHudHidingHook.addCondition { second }
        assertFalse(PlayerHudHidingHook.isHidden())

        second = true
        assertTrue(PlayerHudHidingHook.isHidden())

        first = true
        second = false
        assertTrue(PlayerHudHidingHook.isHidden())

        first = false
        assertFalse(PlayerHudHidingHook.isHidden())
    }
}
