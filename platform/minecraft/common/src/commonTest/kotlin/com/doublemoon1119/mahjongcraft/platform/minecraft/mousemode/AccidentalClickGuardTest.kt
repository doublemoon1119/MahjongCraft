package com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** 驗證哪些時刻之後的點擊會被忽略。 */
class AccidentalClickGuardTest {
    /** 被測試的對象，三百毫秒內不接受點擊。 */
    private val guard = AccidentalClickGuard(quietTime = 300.milliseconds)

    /** 剛輪到自己時不接受，過一會兒才接受。同一個決策不會重新計算。 */
    @Test
    fun `a click right after the turn starts is ignored`() {
        guard.update(decisionKey = "turn", windowActive = true, now = 10.seconds)
        guard.update(decisionKey = "turn", windowActive = true, now = 10.2.seconds)

        assertFalse(guard.accepts(10.299.seconds))
        assertTrue(guard.accepts(10.3.seconds))
    }

    /** 換成另一個決策時重新計算。 */
    @Test
    fun `a new decision starts the quiet time again`() {
        guard.update(decisionKey = "first", windowActive = true, now = 10.seconds)
        guard.update(decisionKey = "second", windowActive = true, now = 20.seconds)

        assertFalse(guard.accepts(20.1.seconds))
        assertTrue(guard.accepts(20.3.seconds))
    }

    /** 切回遊戲視窗的那一下不接受。 */
    @Test
    fun `the click that brings the window back is ignored`() {
        guard.update(decisionKey = "turn", windowActive = true, now = 10.seconds)
        guard.update(decisionKey = "turn", windowActive = false, now = 20.seconds)
        guard.update(decisionKey = "turn", windowActive = true, now = 20.05.seconds)

        assertFalse(guard.accepts(20.349.seconds))
        assertTrue(guard.accepts(20.35.seconds))
    }

    /** 進入畫面時可以直接重新計算。 */
    @Test
    fun `the quiet time can be restarted directly`() {
        guard.restart(now = 5.seconds)

        assertFalse(guard.accepts(5.seconds))
        assertTrue(guard.accepts(5.3.seconds))
    }
}
