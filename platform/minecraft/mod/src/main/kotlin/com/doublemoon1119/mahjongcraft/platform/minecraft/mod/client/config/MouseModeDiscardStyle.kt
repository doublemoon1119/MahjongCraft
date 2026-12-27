package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 滑鼠模式中點手牌時怎麼打出。 */
@Serializable
enum class MouseModeDiscardStyle {
    /** 點一下就打出。 */
    @SerialName("single-click")
    SINGLE_CLICK,

    /** 第一下讓牌升起，再點同一張才打出。 */
    @SerialName("double-click")
    DOUBLE_CLICK,
}
