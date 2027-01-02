package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.renderer.texture.TextureAtlas
import net.minecraft.client.resources.model.cuboid.ItemTransforms
import net.minecraft.client.resources.model.geometry.BakedQuad
import net.minecraft.resources.Identifier
import net.minecraft.world.item.ItemDisplayContext

/**
 * 由資源包的模型檔案烘焙成的模型。
 *
 * @property quads 模型的每一面。
 * @property transforms 模型在各種位置的顯示方式。
 */
class ResourceModel(val quads: List<BakedQuad>, val transforms: ItemTransforms)

/**
 * 套用模型在指定位置的顯示方式，原點在模型中心。
 *
 * @param mode 顯示的位置。
 * @param matrices 要改變的座標轉換。
 */
internal fun ResourceModel.applyDisplay(mode: ItemDisplayContext, matrices: PoseStack) {
    transforms.getTransform(mode).apply(false, matrices.last())
    // 這個版本的原版套用後會一併移到模型的角落，移回中心。
    matrices.translate(0.5f, 0.5f, 0.5f)
}

/** 代替找不到的模型。這個版本找不到時不畫出任何東西，所以為 null。 */
internal val missingResourceModel: ResourceModel? get() = null

/** 模型的貼圖所在的圖集，有同名的貼圖時使用前面的。這個版本把物品與方塊的貼圖分開存放。 */
@Suppress("DEPRECATION")
internal val MODEL_ATLASES: List<Identifier> = listOf(TextureAtlas.LOCATION_ITEMS, TextureAtlas.LOCATION_BLOCKS)
