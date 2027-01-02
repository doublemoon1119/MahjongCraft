package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

import net.minecraft.client.resources.model.UnbakedModel
import net.minecraft.client.resources.model.cuboid.CuboidModel
import java.io.StringReader

/**
 * 讀取模型檔案的內容。
 *
 * @param name 模型的名稱。這個版本由載入流程決定，不需要指定。
 * @param json 模型檔案的內容。
 * @return 還沒烘焙的模型。
 */
@Suppress("UnusedParameter")
internal fun unbakedModelOf(name: String, json: String): UnbakedModel = CuboidModel.fromStream(StringReader(json))
