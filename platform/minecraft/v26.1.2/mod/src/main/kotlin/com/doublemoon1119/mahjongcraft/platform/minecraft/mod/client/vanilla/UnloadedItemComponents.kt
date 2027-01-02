package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

import net.minecraft.core.component.DataComponentMap
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries

/** 讓還沒載入過世界時也能建立物品堆疊，供標題畫面打開的設定畫面畫出物品。 */
internal object UnloadedItemComponents {
    /**
     * 替還沒有預設資料的物品補上畫出外觀所需的資料。
     *
     * - 這個版本的原版在載入世界的資料時才設定物品的預設資料，在那之前建立物品堆疊會失敗。
     * - 進入世界時，原版以完整的資料取代這裡補上的內容。
     * - 物品都已有資料時不做任何事。
     */
    fun ensureDrawable() {
        BuiltInRegistries.ITEM.listElements().filter { !it.areComponentsBound() }.forEach { item ->
            val components = DataComponentMap.builder().addAll(DataComponents.COMMON_ITEM_COMPONENTS).set(DataComponents.ITEM_MODEL, item.key().identifier())
            item.bindComponents(components.build())
        }
    }
}
