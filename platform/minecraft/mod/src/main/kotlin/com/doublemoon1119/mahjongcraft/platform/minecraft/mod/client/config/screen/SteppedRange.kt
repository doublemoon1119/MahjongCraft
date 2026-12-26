package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

/**
 * 以加減按鈕調整的整數範圍。
 *
 * @property values 可以使用的範圍。
 * @property step 每次點擊的調整量。
 * @property shiftStep 按住 Shift 時每次點擊的調整量。
 */
internal data class SteppedRange(val values: IntRange, val step: Int, val shiftStep: Int) {
    /**
     * 往上或往下調整一次。目前的值不是調整量的倍數時，停在往那個方向的下一個倍數。
     *
     * @param current 目前的值。
     * @param upward 是否往上。
     * @param shiftHeld 是否按住 Shift。
     * @return 調整後的值，不超出範圍。
     */
    fun next(current: Int, upward: Boolean, shiftHeld: Boolean): Int {
        val amount = if (shiftHeld) shiftStep else step
        val index = if (upward) Math.floorDiv(current, amount) + 1 else -Math.floorDiv(-current, amount) - 1
        return (index * amount).coerceIn(values)
    }
}
