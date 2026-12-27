package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode.MinecraftMouseModeKeys

/**
 * 嘗試進入滑鼠模式的結果。
 *
 * @property messageKey 說明為什麼不能進入的翻譯鍵。已經進入或不需要說明時為 null。
 */
internal enum class MouseModeEntry(val messageKey: String? = null) {
    /** 已經進入。 */
    ENTERED,

    /** 玩家已經死亡，或還沒有進入世界。 */
    PLAYER_UNAVAILABLE,

    /** 沒有正在進行的對局，附近也沒有可以旁觀的對局。 */
    NO_MATCH(MinecraftMouseModeKeys.NO_MATCH),

    /** 離牌桌太遠。 */
    TOO_FAR(MinecraftMouseModeKeys.TOO_FAR),
}
