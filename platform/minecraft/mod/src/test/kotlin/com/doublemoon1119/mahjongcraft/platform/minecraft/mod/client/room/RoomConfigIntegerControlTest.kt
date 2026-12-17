package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigEditorSpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 驗證房間設定畫面整數欄位的上下限禁用條件、Shift 加速調整與可為 null 欄位的清空／復原語意。
 */
class RoomConfigIntegerControlTest {
    /** 到達下限時減號禁用，到達上限時加號禁用。 */
    @Test
    fun `adjustment controls are disabled at their respective bounds`() {
        val editor = bounded()

        assertFalse(RoomConfigIntegerControl.canDecrease(current = editor.minimum, editor = editor))
        assertTrue(RoomConfigIntegerControl.canIncrease(current = editor.minimum, editor = editor))
        assertTrue(RoomConfigIntegerControl.canDecrease(current = editor.maximum, editor = editor))
        assertFalse(RoomConfigIntegerControl.canIncrease(current = editor.maximum, editor = editor))
    }

    /** 中間值兩個方向都可調整。 */
    @Test
    fun `both controls stay enabled between the bounds`() {
        val editor = bounded()
        val middle = (editor.minimum + editor.maximum) / 2

        assertTrue(RoomConfigIntegerControl.canDecrease(current = middle, editor = editor))
        assertTrue(RoomConfigIntegerControl.canIncrease(current = middle, editor = editor))
    }

    /** 一般點擊不得越過上下限。 */
    @Test
    fun `single clicks never cross the legal bounds`() {
        val editor = bounded()

        assertEquals(
            expected = editor.minimum,
            actual = RoomConfigIntegerControl.decrement(current = editor.minimum, editor = editor, shiftHeld = false),
        )
        assertEquals(
            expected = editor.maximum,
            actual = RoomConfigIntegerControl.increment(current = editor.maximum, editor = editor, shiftHeld = false),
        )
    }

    /** Shift 點擊放大調整量，但同樣不得越界。 */
    @Test
    fun `shift clicks accelerate the step without crossing the bounds`() {
        val editor = bounded()
        val middle = (editor.minimum + editor.maximum) / 2

        assertEquals(
            expected = middle - editor.step * RoomConfigIntegerControl.SHIFT_STEP_MULTIPLIER,
            actual = RoomConfigIntegerControl.decrement(current = middle, editor = editor, shiftHeld = true),
        )
        assertEquals(
            expected = middle + editor.step * RoomConfigIntegerControl.SHIFT_STEP_MULTIPLIER,
            actual = RoomConfigIntegerControl.increment(current = middle, editor = editor, shiftHeld = true),
        )
        assertEquals(
            expected = editor.minimum,
            actual = RoomConfigIntegerControl.decrement(
                current = editor.minimum + editor.step,
                editor = editor,
                shiftHeld = true,
            ),
        )
        assertEquals(
            expected = editor.maximum,
            actual = RoomConfigIntegerControl.increment(
                current = editor.maximum - editor.step,
                editor = editor,
                shiftHeld = true,
            ),
        )
    }

    /** 從任何合法起點反覆調整都不會離開合法範圍。 */
    @Test
    fun `repeated adjustments always land inside the legal range`() {
        val editor = bounded()
        var value: Int? = editor.minimum

        repeat(40) { index ->
            value = if (index % 3 == 0) {
                RoomConfigIntegerControl.decrement(current = value, editor = editor, shiftHeld = index % 2 == 0)
            } else {
                RoomConfigIntegerControl.increment(current = value, editor = editor, shiftHeld = index % 2 == 0)
            }
            val current = value
            if (current != null) {
                assertTrue(
                    actual = current in editor.minimum..editor.maximum,
                    message = "step $index produced out-of-range value $current",
                )
            }
        }
    }

    /** 不可為 null 的欄位在下限不得被清空。 */
    @Test
    fun `non nullable fields never clear to an empty value`() {
        val editor = bounded()

        assertEquals(
            expected = editor.minimum,
            actual = RoomConfigIntegerControl.decrement(current = editor.minimum, editor = editor, shiftHeld = false),
        )
        assertEquals(
            expected = editor.minimum,
            actual = RoomConfigIntegerControl.decrement(current = editor.minimum, editor = editor, shiftHeld = true),
        )
    }

    /** 可為 null 的欄位在下限再減一次會清成未設定，且此時減號被視為已無更低狀態。 */
    @Test
    fun `nullable fields clear once they fall below the minimum`() {
        val editor = nullable()

        assertTrue(RoomConfigIntegerControl.canDecrease(current = editor.minimum, editor = editor))
        assertNull(RoomConfigIntegerControl.decrement(current = editor.minimum, editor = editor, shiftHeld = false))
        assertFalse(RoomConfigIntegerControl.canDecrease(current = null, editor = editor))
        assertNull(RoomConfigIntegerControl.decrement(current = null, editor = editor, shiftHeld = false))
    }

    /** 未設定的可為 null 欄位一定能透過加號回到最小值。 */
    @Test
    fun `an empty nullable field can always be restored to the minimum`() {
        val editor = nullable()

        assertTrue(RoomConfigIntegerControl.canIncrease(current = null, editor = editor))
        assertEquals(
            expected = editor.minimum,
            actual = RoomConfigIntegerControl.increment(current = null, editor = editor, shiftHeld = false),
        )
        assertEquals(
            expected = editor.minimum,
            actual = RoomConfigIntegerControl.increment(current = null, editor = editor, shiftHeld = true),
        )
    }

    /** 清空與復原可以往返，不會卡在任何一端。 */
    @Test
    fun `clearing and restoring a nullable field round trips`() {
        val editor = nullable()
        val cleared = RoomConfigIntegerControl.decrement(
            current = editor.minimum,
            editor = editor,
            shiftHeld = false,
        )
        val restored = RoomConfigIntegerControl.increment(current = cleared, editor = editor, shiftHeld = false)

        assertNull(cleared)
        assertEquals(editor.minimum, restored)
    }

    /** 上下限相同的欄位兩個方向都禁用，且調整不改變數值。 */
    @Test
    fun `a single valued field disables both controls`() {
        val editor = GameConfigEditorSpec.IntegerInput(minimum = 4, maximum = 4)

        assertFalse(RoomConfigIntegerControl.canDecrease(current = 4, editor = editor))
        assertFalse(RoomConfigIntegerControl.canIncrease(current = 4, editor = editor))
        assertEquals(4, RoomConfigIntegerControl.decrement(current = 4, editor = editor, shiftHeld = false))
        assertEquals(4, RoomConfigIntegerControl.increment(current = 4, editor = editor, shiftHeld = false))
    }

    /** 必須是 100 倍數的欄位，加減以步長 1 調整時直接跳到上一個或下一個倍數，未對齊的值也一樣。 */
    @Test
    fun `adjustments land on the next accepted multiple`() {
        val editor = GameConfigEditorSpec.IntegerInput(minimum = 0, maximum = 1_000, multipleOf = 100)

        assertEquals(200, RoomConfigIntegerControl.increment(current = 100, editor = editor, shiftHeld = false))
        assertEquals(100, RoomConfigIntegerControl.decrement(current = 200, editor = editor, shiftHeld = false))
        assertEquals(200, RoomConfigIntegerControl.increment(current = 150, editor = editor, shiftHeld = false))
        assertEquals(100, RoomConfigIntegerControl.decrement(current = 150, editor = editor, shiftHeld = false))
        assertEquals(1_000, RoomConfigIntegerControl.increment(current = 990, editor = editor, shiftHeld = true))
    }

    /** 範圍兩端不是倍數時，以範圍內最外側的倍數為界。 */
    @Test
    fun `unaligned bounds stop at the outermost accepted multiples`() {
        val editor = GameConfigEditorSpec.IntegerInput(minimum = 50, maximum = 950, multipleOf = 100, nullable = true)

        assertEquals(100, RoomConfigIntegerControl.increment(current = null, editor = editor, shiftHeld = false))
        assertEquals(900, RoomConfigIntegerControl.increment(current = 800, editor = editor, shiftHeld = true))
        assertFalse(RoomConfigIntegerControl.canIncrease(current = 900, editor = editor))
        assertNull(RoomConfigIntegerControl.decrement(current = 100, editor = editor, shiftHeld = false))
        assertEquals(100, RoomConfigIntegerControl.decrement(current = 200, editor = editor, shiftHeld = true))
    }

    /** 範圍內沒有任何倍數時兩個按鈕都不能用，按下也不改變數值。 */
    @Test
    fun `a range without any accepted multiple disables both controls`() {
        val editor = GameConfigEditorSpec.IntegerInput(minimum = 10, maximum = 90, multipleOf = 100, nullable = true)

        assertFalse(RoomConfigIntegerControl.canIncrease(current = null, editor = editor))
        assertFalse(RoomConfigIntegerControl.canDecrease(current = null, editor = editor))
        assertNull(RoomConfigIntegerControl.increment(current = null, editor = editor, shiftHeld = false))
    }

    /** 規格改窄前留下、低於下限的舊值，加號回到最小的合法值，之後照常步進。 */
    @Test
    fun `increment from a value below the range returns to the lowest accepted value`() {
        val editor = GameConfigEditorSpec.IntegerInput(minimum = 100, maximum = 1000, multipleOf = 100)

        assertTrue(RoomConfigIntegerControl.canIncrease(current = -500, editor = editor))
        assertFalse(RoomConfigIntegerControl.canDecrease(current = -500, editor = editor))
        assertEquals(100, RoomConfigIntegerControl.increment(current = -500, editor = editor, shiftHeld = false))
        assertEquals(100, RoomConfigIntegerControl.increment(current = -500, editor = editor, shiftHeld = true))
    }

    /** 高於上限的舊值，減號回到最大的合法值。 */
    @Test
    fun `decrement from a value above the range returns to the highest accepted value`() {
        val editor = GameConfigEditorSpec.IntegerInput(minimum = 100, maximum = 1000, multipleOf = 100)

        assertFalse(RoomConfigIntegerControl.canIncrease(current = 5000, editor = editor))
        assertTrue(RoomConfigIntegerControl.canDecrease(current = 5000, editor = editor))
        assertEquals(1000, RoomConfigIntegerControl.decrement(current = 5000, editor = editor, shiftHeld = false))
    }

    /** 剛超出範圍的舊值按住 Shift 時也只回到最近的端點，不跳到另一端。 */
    @Test
    fun `shift steps from just outside the range return to the nearest end`() {
        val editor = GameConfigEditorSpec.IntegerInput(minimum = 100, maximum = 1000, step = 100, multipleOf = 100)

        assertEquals(100, RoomConfigIntegerControl.increment(current = 99, editor = editor, shiftHeld = true))
        assertEquals(1000, RoomConfigIntegerControl.decrement(current = 1001, editor = editor, shiftHeld = true))
    }

    /** 可為 null 的欄位低於下限時，減號清成未設定。 */
    @Test
    fun `decrement from a value below a nullable range clears it`() {
        val editor = GameConfigEditorSpec.IntegerInput(minimum = 100, maximum = 1000, multipleOf = 100, nullable = true)

        assertTrue(RoomConfigIntegerControl.canDecrease(current = -500, editor = editor))
        assertNull(RoomConfigIntegerControl.decrement(current = -500, editor = editor, shiftHeld = false))
    }

    /**
     * 建立不可為 null 的整數欄位規格。
     *
     * @return 下限 10、上限 310、步長 5 的欄位規格。
     */
    private fun bounded(): GameConfigEditorSpec.IntegerInput = GameConfigEditorSpec.IntegerInput(
        minimum = 10,
        maximum = 310,
        step = 5,
    )

    /**
     * 建立可為 null 的整數欄位規格。
     *
     * @return 下限 10、上限 310、步長 5 的可空欄位規格。
     */
    private fun nullable(): GameConfigEditorSpec.IntegerInput = GameConfigEditorSpec.IntegerInput(
        minimum = 10,
        maximum = 310,
        step = 5,
        nullable = true,
    )
}
