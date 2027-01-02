package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier

/**
 * 一組模型用到的檔案。
 *
 * @property definitions 方塊狀態與模型檔案的內容，包含上層模型。
 * @property textures 模型使用的圖片檔案。
 */
internal data class ModelAssets(
    val definitions: Map<Identifier, String>,
    val textures: Set<Identifier>,
) {
    /** 用到的全部檔案。 */
    val files: Set<Identifier>
        get() = definitions.keys + textures
}
