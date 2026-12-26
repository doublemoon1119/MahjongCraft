package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 滑鼠模式中觸發快速操作的方式。 */
@Serializable
enum class MouseModeQuickInput {
    /** 不使用快速操作。 */
    @SerialName("off")
    OFF,

    /** 按滑鼠右鍵。 */
    @SerialName("right-click")
    RIGHT_CLICK,

    /** 在沒有牌也沒有按鈕的地方連點兩下。 */
    @SerialName("double-click-blank")
    DOUBLE_CLICK_BLANK,
}
