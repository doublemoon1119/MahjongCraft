package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader

import com.mojang.serialization.MapCodec
import net.minecraft.client.renderer.item.properties.numeric.RangeSelectItemModelProperty
import net.minecraft.client.renderer.special.SpecialModelRenderer
import net.minecraft.resources.Identifier

/** 載入器提供的物品外觀登記。這個版本的物品外觀由資源包中的物品定義決定，程式只提供定義可以使用的種類。 */
interface ItemModelRegistrar {
    /**
     * 登記以程式繪製物品的種類。
     *
     * @param id 物品定義中使用的 ID。
     * @param codec 讀取這個種類的設定。
     */
    fun registerSpecialItemRenderer(id: Identifier, codec: MapCodec<out SpecialModelRenderer.Unbaked<*>>)

    /**
     * 登記物品定義依數值選擇模型時使用的屬性。
     *
     * @param id 物品定義中使用的 ID。
     * @param codec 讀取這個屬性的設定。
     */
    fun registerNumericItemProperty(id: Identifier, codec: MapCodec<out RangeSelectItemModelProperty>)

    /**
     * 登記參與每次資源重載的模型載入。
     *
     * @param loading 模型載入。
     */
    fun <T : Any> registerModelLoading(loading: ModelLoading<T>)
}
