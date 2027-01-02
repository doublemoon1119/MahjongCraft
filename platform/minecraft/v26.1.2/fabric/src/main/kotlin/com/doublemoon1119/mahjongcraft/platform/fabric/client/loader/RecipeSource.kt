package com.doublemoon1119.mahjongcraft.platform.fabric.client.loader

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.SyncedCraftingRecipes
import net.minecraft.world.item.crafting.RecipeType

/** 設定用戶端合成配方的來源：Fabric API 從伺服器同步過來的配方。 */
internal fun installRecipeSource() {
    SyncedCraftingRecipes.source = SyncedCraftingRecipes { world -> world.recipeAccess().synchronizedRecipes.getAllOfType(RecipeType.CRAFTING) }
}
