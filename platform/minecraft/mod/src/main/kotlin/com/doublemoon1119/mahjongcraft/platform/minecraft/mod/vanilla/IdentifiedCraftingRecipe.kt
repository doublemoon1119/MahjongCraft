package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla

import net.minecraft.world.item.ItemStack

/**
 * 一個合成配方中畫面需要的內容。
 *
 * @property id 配方識別碼。
 * @property output 成品。
 * @property width 有形配方一列的材料數。無形配方為 null。
 * @param resolveIngredients 展開各材料格可用的物品。只在第一次讀取 [ingredients] 時執行。
 */
class IdentifiedCraftingRecipe(
    val id: Identifier,
    val output: ItemStack,
    val width: Int?,
    resolveIngredients: () -> List<List<ItemStack>>,
) {
    /** 各材料格可用的物品，由左到右、由上到下。空格為空清單。 */
    val ingredients: List<List<ItemStack>> by lazy(LazyThreadSafetyMode.NONE, resolveIngredients)
}
