package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.item

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ItemModelRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.model.MahjongTileModelLoadingPlugin
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.table.MahjongRulerTint
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile.MahjongTileItemRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.item.MahjongScoringStickItem
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.ModItems
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId

/** 登記 MahjongCraft 物品的模型載入、顏色、模型屬性與特殊繪製方式。 */
internal object ItemModelRegistration {
    /**
     * 登記所有物品的外觀。在第一次載入資源之前呼叫一次。
     *
     * @param registrar 載入器提供的登記方式。
     */
    fun register(registrar: ItemModelRegistrar) {
        registrar.registerModelLoading(MahjongTileModelLoadingPlugin)
        registrar.registerItemRenderer(ModItems.MAHJONG_TILE, MahjongTileItemRenderer)
        registrar.registerItemProperty(
            item = ModItems.MAHJONG_SCORING_STICK,
            id = resourceId(MinecraftModMetadata.MOD_ID, "denomination"),
        ) { stack, _, _, _ -> MahjongScoringStickItem.readDenomination(stack).toModelPredicateValue() }
        ModItems.MAHJONG_RULERS.forEach { (color, item) ->
            registrar.registerItemColor(color = { _, _ -> MahjongRulerTint.itemTint(color) }, items = listOf(item))
        }
    }
}
