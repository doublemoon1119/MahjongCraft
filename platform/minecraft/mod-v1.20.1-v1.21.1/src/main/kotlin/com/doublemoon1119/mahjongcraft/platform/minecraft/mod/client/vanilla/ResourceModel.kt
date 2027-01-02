package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.Minecraft
import net.minecraft.client.resources.model.BakedModel
import net.minecraft.world.inventory.InventoryMenu
import net.minecraft.world.item.ItemDisplayContext

/** 由資源包的模型檔案烘焙成的模型。共用的程式一律使用這個名稱。 */
typealias ResourceModel = BakedModel

/**
 * 套用模型在指定位置的顯示方式，原點在模型中心。
 *
 * @param mode 顯示的位置。
 * @param matrices 要改變的座標轉換。
 */
internal fun ResourceModel.applyDisplay(mode: ItemDisplayContext, matrices: PoseStack) = transforms.getTransform(mode).apply(false, matrices)

/** 代替找不到的模型。這些版本使用原版的紫黑格模型。 */
internal val missingResourceModel: ResourceModel? get() = Minecraft.getInstance().modelManager.missingModel

/** 模型的貼圖所在的圖集，有同名的貼圖時使用前面的。這些版本把物品與方塊的貼圖放在一起。 */
internal val MODEL_ATLASES: List<Identifier> = listOf(InventoryMenu.BLOCK_ATLAS)
