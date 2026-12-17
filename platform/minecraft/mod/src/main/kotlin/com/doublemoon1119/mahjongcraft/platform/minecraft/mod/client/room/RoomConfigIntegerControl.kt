package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigEditorSpec

/**
 * 房間設定畫面整數欄位的加減控制語意，與 `RoomScreen` 的 widget 建立完全分離。
 *
 * - 加減只停在欄位接受的值：落在範圍內，而且是 [GameConfigEditorSpec.IntegerInput.multipleOf] 的倍數。
 *   步長加減後不是倍數時，加號往上、減號往下取最近的倍數。範圍兩端不是倍數時，以範圍內最外側的倍數為界。
 * - 可為 null 的欄位（例如「不限制」）把 null 視為比最小的合法值更低的一個狀態：從最小的合法值再往下減會清成
 *   null，從 null 往上加會回到最小的合法值，因此玩家永遠有辦法回到有值的狀態。不可為 null 的欄位則在兩端各自停住。
 * - 目前的值不在合法範圍內時（例如規格改窄前留下的舊值），往範圍方向按一下就回到最近的端點，不論是否按住 Shift：
 *   低於下限時加號回到最小的合法值，高於上限時減號回到最大的合法值。
 * - 範圍內沒有任何倍數時，兩個按鈕都不能用。
 */
internal object RoomConfigIntegerControl {
    /** 按住 Shift 時每次調整的倍率。 */
    internal const val SHIFT_STEP_MULTIPLIER = 10

    /**
     * 依是否按住 Shift 換算單次調整量。
     *
     * @param editor 整數欄位的步長與範圍規格。
     * @param shiftHeld 是否按住 Shift。
     * @return 基本步長或乘上 Shift 倍率後的步長。
     */
    fun adjustment(
        editor: GameConfigEditorSpec.IntegerInput,
        shiftHeld: Boolean,
    ): Long = editor.step.toLong() * if (shiftHeld) SHIFT_STEP_MULTIPLIER else 1

    /**
     * 判斷整數欄位是否仍有更低的合法狀態。
     *
     * @param current 目前數值。null 代表未設定。
     * @param editor 整數欄位的範圍、倍數與可空規格。
     * @return 可再減少數值或切換成未設定時為 true。
     */
    fun canDecrease(
        current: Int?,
        editor: GameConfigEditorSpec.IntegerInput,
    ): Boolean {
        val lowest = lowestValid(editor) ?: return false
        return when {
            current == null -> false
            current > lowest -> true
            else -> editor.nullable
        }
    }

    /**
     * 判斷整數欄位是否仍有更高的合法狀態。
     *
     * @param current 目前數值。null 代表未設定。
     * @param editor 整數欄位的範圍與倍數規格。
     * @return 未設定或尚未達最大的合法值時為 true。
     */
    fun canIncrease(
        current: Int?,
        editor: GameConfigEditorSpec.IntegerInput,
    ): Boolean {
        val highest = highestValid(editor) ?: return false
        return current == null || current < highest
    }

    /**
     * 計算按下減號後的新值。
     *
     * @param current 目前數值。null 代表未設定。
     * @param editor 整數欄位的步長、範圍、倍數與可空規格。
     * @param shiftHeld 是否使用 Shift 加速調整。
     * @return 新值，限制在最小與最大的合法值之間。高於最大的合法值時回到最大的合法值。已經是最小的合法值且欄位可為
     *   null 時回傳 `null` 代表清成未設定，目前已是 `null` 時維持 `null`。範圍內沒有合法值時不變。
     */
    fun decrement(
        current: Int?,
        editor: GameConfigEditorSpec.IntegerInput,
        shiftHeld: Boolean,
    ): Int? {
        val lowest = lowestValid(editor) ?: return current
        val highest = highestValid(editor) ?: return current
        return when {
            current == null -> null
            editor.nullable && current <= lowest -> null
            current > highest -> highest
            else -> floorToMultiple(current - adjustment(editor = editor, shiftHeld = shiftHeld), editor.multipleOf)
                .coerceIn(lowest.toLong(), highest.toLong())
                .toInt()
        }
    }

    /**
     * 計算按下加號後的新值。
     *
     * @param current 目前數值。null 代表未設定。
     * @param editor 整數欄位的步長、範圍與倍數規格。
     * @param shiftHeld 是否使用 Shift 加速調整。
     * @return 新值，限制在最小與最大的合法值之間。目前為 `null` 或低於最小的合法值時回到最小的合法值。範圍內沒有合法值時
     *   不變。
     */
    fun increment(
        current: Int?,
        editor: GameConfigEditorSpec.IntegerInput,
        shiftHeld: Boolean,
    ): Int? {
        val lowest = lowestValid(editor) ?: return current
        val highest = highestValid(editor) ?: return current
        return if (current == null || current < lowest) {
            lowest
        } else {
            ceilToMultiple(current + adjustment(editor = editor, shiftHeld = shiftHeld), editor.multipleOf)
                .coerceIn(lowest.toLong(), highest.toLong())
                .toInt()
        }
    }

    /**
     * 範圍內最小的倍數。
     *
     * @param editor 整數欄位的範圍與倍數規格。
     * @return 最小的合法值。範圍內沒有倍數時為 null。
     */
    private fun lowestValid(editor: GameConfigEditorSpec.IntegerInput): Int? = ceilToMultiple(editor.minimum.toLong(), editor.multipleOf).takeIf { it <= editor.maximum }?.toInt()

    /**
     * 範圍內最大的倍數。
     *
     * @param editor 整數欄位的範圍與倍數規格。
     * @return 最大的合法值。範圍內沒有倍數時為 null。
     */
    private fun highestValid(editor: GameConfigEditorSpec.IntegerInput): Int? = floorToMultiple(editor.maximum.toLong(), editor.multipleOf).takeIf { it >= editor.minimum }?.toInt()

    /**
     * 不小於 [value] 的最小倍數。
     *
     * @param value 要取整的值。
     * @param multiple 倍數，正數。
     * @return 取整後的值。
     */
    private fun ceilToMultiple(value: Long, multiple: Int): Long = -floorToMultiple(-value, multiple)

    /**
     * 不大於 [value] 的最大倍數。
     *
     * @param value 要取整的值。
     * @param multiple 倍數，正數。
     * @return 取整後的值。
     */
    private fun floorToMultiple(value: Long, multiple: Int): Long = Math.floorDiv(value, multiple.toLong()) * multiple
}
