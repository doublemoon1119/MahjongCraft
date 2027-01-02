package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla

import net.minecraft.resources.Identifier
import net.minecraft.server.MinecraftServer
import net.minecraft.world.item.crafting.Ingredient

/**
 * 伺服器載入的每個配方與它的材料格。這個版本不列出有形配方的空格。
 *
 * @param server 目前伺服器。
 * @return 配方識別碼對應它的材料格。
 */
fun loadedRecipeIngredients(server: MinecraftServer): Map<Identifier, List<Ingredient>> = server.recipeManager.recipes.associate { holder -> holder.id().identifier() to holder.value().placementInfo().ingredients() }
