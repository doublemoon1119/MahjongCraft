package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

import net.minecraft.client.renderer.block.model.BlockModel
import net.minecraft.client.resources.model.UnbakedModel

/**
 * 讀取模型檔案的內容。
 *
 * @param name 模型的名稱，用於錯誤訊息。
 * @param json 模型檔案的內容。
 * @return 還沒烘焙的模型。
 */
internal fun unbakedModelOf(name: String, json: String): UnbakedModel = BlockModel.fromString(json).also { it.name = name }
