package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla

import net.minecraft.world.item.crafting.CraftingRecipe
import net.minecraft.world.item.crafting.RecipeHolder
import net.minecraft.world.item.crafting.display.RecipeDisplay
import net.minecraft.world.item.crafting.display.ShapedCraftingRecipeDisplay
import net.minecraft.world.item.crafting.display.ShapelessCraftingRecipeDisplay
import net.minecraft.world.item.crafting.display.SlotDisplay
import net.minecraft.world.item.crafting.display.SlotDisplayContext
import net.minecraft.world.level.Level

/**
 * 客戶端世界中的合成配方。這個版本的原版不把配方傳給客戶端，由載入器的配方同步功能提供。
 */
fun interface SyncedCraftingRecipes {
    /**
     * @param world 客戶端世界。
     * @return 伺服器同步過來的合成配方。
     */
    fun of(world: Level): Collection<RecipeHolder<CraftingRecipe>>

    /** 目前載入器提供的來源。 */
    companion object {
        /** 載入器在客戶端啟動時設定。 */
        @Volatile
        var source: SyncedCraftingRecipes = SyncedCraftingRecipes { emptyList() }
    }
}

/**
 * 客戶端世界中的所有合成配方。
 *
 * @param world 客戶端世界。
 * @return 每個合成配方的識別碼、成品與材料。
 */
fun craftingRecipes(world: Level): List<IdentifiedCraftingRecipe> {
    val context = SlotDisplayContext.fromLevel(world)

    fun identified(holder: RecipeHolder<CraftingRecipe>, display: RecipeDisplay, slots: List<SlotDisplay>, width: Int?) = IdentifiedCraftingRecipe(
        id = holder.id().identifier(),
        output = display.result().resolveForFirstStack(context),
        width = width,
        resolveIngredients = { slots.map { it.resolveForStacks(context) } },
    )
    return SyncedCraftingRecipes.source.of(world).mapNotNull { holder ->
        when (val display = holder.value().display().firstOrNull()) {
            is ShapedCraftingRecipeDisplay -> identified(holder, display, display.ingredients(), display.width())
            is ShapelessCraftingRecipeDisplay -> identified(holder, display, display.ingredients(), null)
            else -> null
        }
    }
}
