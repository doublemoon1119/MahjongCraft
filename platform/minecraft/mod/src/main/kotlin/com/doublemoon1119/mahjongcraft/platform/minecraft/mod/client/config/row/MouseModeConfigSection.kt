package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.row

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys

/**
 * 滑鼠模式選項的段落，依顯示順序排列。
 *
 * @property translationKey 段落標題的翻譯鍵。
 */
internal enum class MouseModeConfigSection(val translationKey: String) {
    /** 鏡頭。 */
    CAMERA(MinecraftClientConfigScreenKeys.HEADING_CAMERA),

    /** 遊玩與旁觀都會用到的牌桌顯示。 */
    TABLE(MinecraftClientConfigScreenKeys.HEADING_TABLE_DISPLAY),

    /** 只在自己遊玩時有作用的選項。 */
    PLAYING(MinecraftClientConfigScreenKeys.HEADING_PLAYING),

    /** 只在旁觀時有作用的選項。 */
    SPECTATING(MinecraftClientConfigScreenKeys.HEADING_SPECTATING),
    ;

    /**
     * 這個段落的選項目前是否有作用。
     *
     * @param spectating 是否正在旁觀。
     * @return 有作用時為 true。
     */
    fun appliesTo(spectating: Boolean): Boolean = when (this) {
        CAMERA, TABLE -> true
        PLAYING -> !spectating
        SPECTATING -> spectating
    }
}
