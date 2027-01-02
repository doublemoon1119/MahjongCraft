package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla

import net.minecraft.core.RegistryAccess
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.crafting.CraftingRecipe
import net.minecraft.world.item.crafting.RecipeType
import net.minecraft.world.item.crafting.ShapedRecipe
import net.minecraft.world.level.Level

/**
 * 世界目前載入的全部合成配方。
 *
 * @param world 世界。
 * @return 配方與識別碼。
 */
fun craftingRecipes(world: Level): List<IdentifiedCraftingRecipe> = world.recipeManager.getAllRecipesFor(RecipeType.CRAFTING)
    .map { identified(id = it.id(), recipe = it.value(), registries = world.registryAccess()) }

/**
 * 取出配方的成品與材料。
 *
 * @param id 配方識別碼。
 * @param recipe 合成配方。
 * @param registries 成品使用的登記表。
 * @return 配方內容。
 */
private fun identified(id: ResourceLocation, recipe: CraftingRecipe, registries: RegistryAccess) = IdentifiedCraftingRecipe(
    id = id,
    output = recipe.getResultItem(registries),
    width = (recipe as? ShapedRecipe)?.width,
    resolveIngredients = { recipe.ingredients.map { ingredient -> ingredient.items.filterNot(ItemStack::isEmpty) } },
)
