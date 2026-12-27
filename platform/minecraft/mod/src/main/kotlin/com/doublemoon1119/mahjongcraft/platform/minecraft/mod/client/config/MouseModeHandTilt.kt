package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 滑鼠模式中自己的手牌往後傾斜多少。
 *
 * @property degrees 傾斜的角度，0 為直立。
 */
@Serializable
enum class MouseModeHandTilt(val degrees: Int) {
    /** 直立。 */
    @SerialName("upright")
    UPRIGHT(degrees = 0),

    /** 往後傾斜 30 度。 */
    @SerialName("tilted-30")
    TILTED_30(degrees = 30),

    /** 往後傾斜 45 度。 */
    @SerialName("tilted-45")
    TILTED_45(degrees = 45),
}
