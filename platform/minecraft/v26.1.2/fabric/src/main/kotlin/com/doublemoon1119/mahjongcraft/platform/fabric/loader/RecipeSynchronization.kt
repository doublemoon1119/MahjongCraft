package com.doublemoon1119.mahjongcraft.platform.fabric.loader

import net.fabricmc.fabric.api.recipe.v1.sync.RecipeSynchronization
import net.minecraft.world.item.crafting.ShapedRecipe
import net.minecraft.world.item.crafting.ShapelessRecipe

/** 讓伺服器把合成配方傳給用戶端。這個版本的原版只傳解鎖的配方，其餘由 Fabric API 依配方的種類傳送。 */
internal fun synchronizeRecipes() {
    RecipeSynchronization.synchronizeRecipeSerializer(ShapedRecipe.SERIALIZER)
    RecipeSynchronization.synchronizeRecipeSerializer(ShapelessRecipe.SERIALIZER)
}
