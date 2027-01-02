package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.item

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ItemModelRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.model.MahjongTileModelLoadingPlugin
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId

/** 登記 MahjongCraft 物品的模型載入，以及物品定義使用的種類。 */
internal object ItemModelRegistration {
    /**
     * 登記所有物品的外觀。在第一次載入資源之前呼叫一次。
     *
     * @param registrar 載入器提供的登記方式。
     */
    fun register(registrar: ItemModelRegistrar) {
        registrar.registerModelLoading(MahjongTileModelLoadingPlugin)
        registrar.registerSpecialItemRenderer(resourceId(MinecraftModMetadata.MOD_ID, "mahjong_tile"), MahjongTileSpecialRenderer.Unbaked.CODEC)
        registrar.registerNumericItemProperty(resourceId(MinecraftModMetadata.MOD_ID, "denomination"), ScoringStickDenominationProperty.CODEC)
    }
}
