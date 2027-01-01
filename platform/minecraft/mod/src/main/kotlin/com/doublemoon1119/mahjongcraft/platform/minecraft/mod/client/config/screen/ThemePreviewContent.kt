package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier

/**
 * 一頁預覽用到的模型與圖片。
 *
 * @property definitions 方塊狀態與模型檔案。它們用到的其他模型與圖片會自動找出。
 * @property textures 不由模型檔案指定、但畫在模型上的圖片，例如牌面。
 * @property images 不經過模型、直接以圖片檔案畫出的圖片，例如操作面板上的牌。
 * @property backgrounds 一起畫出的面板底圖，由介面預覽代替，這裡只用來判斷主題有沒有更換這一頁。
 */
internal data class ThemePreviewContent(
    val definitions: Set<Identifier> = emptySet(),
    val textures: Set<Identifier> = emptySet(),
    val images: Set<Identifier> = emptySet(),
    val backgrounds: Set<Identifier> = emptySet(),
) {
    /**
     * 合併另一份內容。
     *
     * @param other 另一份內容。
     * @return 兩份內容用到的全部檔案。
     */
    operator fun plus(other: ThemePreviewContent): ThemePreviewContent = ThemePreviewContent(
        definitions = definitions + other.definitions,
        textures = textures + other.textures,
        images = images + other.images,
        backgrounds = backgrounds + other.backgrounds,
    )
}
