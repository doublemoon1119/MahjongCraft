package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import net.minecraft.resources.ResourceLocation

/**
 * 一組模型用到的檔案。
 *
 * @property definitions 方塊狀態與模型檔案的內容，包含上層模型。
 * @property textures 模型使用的圖片檔案。
 */
internal data class ModelAssets(
    val definitions: Map<ResourceLocation, String>,
    val textures: Set<ResourceLocation>,
) {
    /** 用到的全部檔案。 */
    val files: Set<ResourceLocation>
        get() = definitions.keys + textures
}
