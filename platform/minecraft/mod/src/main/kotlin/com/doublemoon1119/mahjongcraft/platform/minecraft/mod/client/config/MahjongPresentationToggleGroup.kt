package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys

/**
 * 設定畫面同一個分頁中，把相關的顯示開關放在一起的段落。
 *
 * @property translationKey 段落標題的翻譯鍵。
 */
internal enum class MahjongPresentationToggleGroup(val translationKey: String) {
    /** 對局進行中與開始前的資訊。 */
    MATCH_INFO(MinecraftClientConfigScreenKeys.HEADING_MATCH_INFO),

    /** 胡牌、流局與整場的結算。 */
    SETTLEMENT(MinecraftClientConfigScreenKeys.HEADING_SETTLEMENT),

    /** 牌桌上各張牌的提示。 */
    TILE_HINTS(MinecraftClientConfigScreenKeys.HEADING_TILE_HINTS),

    /** 不屬於其他段落的提示。 */
    OTHER(MinecraftClientConfigScreenKeys.HEADING_OTHER),
}
