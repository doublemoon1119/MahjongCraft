package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.server

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ServerConfigSetting
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ServerConfigSettingInput
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.row.ConfigRow
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.nameText
import net.minecraft.network.chat.Component

/** 伺服器設定畫面中的一列。 */
internal sealed interface ServerConfigRow {
    /** 這一列的名稱。 */
    val name: Component

    /**
     * 與客戶端設定畫面相同的標題、開關或選項。
     *
     * @property row 這一列的內容。
     * @property unavailableReason 不能操作的原因。可以操作時為 null。
     */
    data class Standard(val row: ConfigRow, val unavailableReason: Component? = null) : ServerConfigRow {
        override val name: Component
            get() = row.name
    }

    /**
     * 以多選畫面選擇的開放規則。
     *
     * @property setting 對應的設定。
     */
    data class Rules(val setting: ServerConfigSetting) : ServerConfigRow {
        override val name: Component
            get() = setting.nameText
    }

    /**
     * 可以直接輸入的整數。
     *
     * @property setting 對應的設定。
     * @property input 可以使用的範圍與調整量。
     * @property unavailableReason 不能操作的原因。可以操作時為 null。
     */
    data class Number(
        val setting: ServerConfigSetting,
        val input: ServerConfigSettingInput.Number,
        val unavailableReason: Component? = null,
    ) : ServerConfigRow {
        override val name: Component
            get() = setting.nameText

        /**
         * 往上或往下調整一次。目前的值不是調整量的倍數時，停在往那個方向的下一個倍數。
         *
         * @param current 目前的值。
         * @param upward 是否往上。
         * @param shiftHeld 是否按住 Shift。
         * @return 調整後的值，不超出範圍。
         */
        fun next(current: Long, upward: Boolean, shiftHeld: Boolean): Long {
            val amount = if (shiftHeld) shiftStep else input.step
            val boundary = if (upward) input.range.last else input.range.first
            if (if (upward) boundary - current < amount else current - boundary < amount) return boundary
            val index = if (upward) Math.floorDiv(current, amount) + 1 else -Math.floorDiv(-current, amount) - 1
            return (index * amount).coerceIn(input.range)
        }

        /** 按住 Shift 時每次點擊的調整量。 */
        val shiftStep: Long
            get() = input.step * SHIFT_FACTOR
    }
}

/** 按住 Shift 時調整量的倍數。 */
private const val SHIFT_FACTOR = 10L
