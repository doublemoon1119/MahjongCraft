package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import net.minecraft.resources.ResourceLocation

/**
 * 一頁預覽在所選主題下的狀態。
 *
 * @property files 用到的全部檔案。
 * @property isVisible 不必先套用就能看到。
 */
internal data class ThemePreviewModelState(
    val files: Set<ResourceLocation>,
    val isVisible: Boolean,
)
