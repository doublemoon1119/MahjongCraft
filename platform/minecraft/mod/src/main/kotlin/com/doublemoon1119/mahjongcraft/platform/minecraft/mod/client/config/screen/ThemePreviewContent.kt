package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import net.minecraft.resources.ResourceLocation

/**
 * 一頁預覽用到的模型與圖片。
 *
 * @property definitions 方塊狀態與模型檔案。它們用到的其他模型與圖片會自動找出。
 * @property textures 不由模型檔案指定的圖片。
 */
internal data class ThemePreviewContent(
    val definitions: Set<ResourceLocation>,
    val textures: Set<ResourceLocation> = emptySet(),
)
