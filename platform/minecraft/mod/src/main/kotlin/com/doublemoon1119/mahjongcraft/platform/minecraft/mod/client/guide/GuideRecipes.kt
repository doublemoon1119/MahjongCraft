package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide

import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.item.ModItemTags
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.craftingRecipes
import net.minecraft.client.Minecraft
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.crafting.Ingredient
import net.minecraft.world.item.crafting.ShapedRecipe

/**
 * 一個合成配方在 3×3 材料格中的擺法。
 *
 * @property slots 九個材料格由左到右、由上到下的可用材料。空格為空清單。
 * @property output 成品。
 */
internal data class GuideRecipe(val slots: List<List<ItemStack>>, val output: ItemStack)

/** 從目前世界的配方中找出成品在 [ModItemTags.MAHJONG_TABLES] 或 [ModItemTags.MAHJONG_STOOLS] 的合成配方。 */
internal object GuideRecipes {
    /**
     * 目前世界中成品為麻將桌或麻將凳的合成配方，排列順序見 [sortedByGuideOrder]。
     *
     * 資料包可以增刪配方，因此每次開啟畫面時重新查詢。
     *
     * @param client 客戶端。
     * @return 配方。沒有世界或找不到時為空清單。
     */
    fun find(client: Minecraft): List<GuideRecipe> {
        val world = client.level ?: return emptyList()
        val registries = world.registryAccess()
        return craftingRecipes(world)
            .mapNotNull { (id, recipe) ->
                val output = recipe.getResultItem(registries)
                val order = when {
                    output.`is`(ModItemTags.MAHJONG_TABLES) -> TABLE_ORDER
                    output.`is`(ModItemTags.MAHJONG_STOOLS) -> STOOL_ORDER
                    else -> return@mapNotNull null
                }
                val width = (recipe as? ShapedRecipe)?.width ?: GuideRecipeLayout.GRID_SIZE
                Triple(order, id.toString(), GuideRecipe(slots = gridSlots(recipe.ingredients, width), output = output.copy()))
            }
            .sortedByGuideOrder()
    }

    /**
     * 依指南的順序排列配方：
     * - 麻將桌在前，麻將凳在後。
     * - 同類中木製的內建配方在前，其餘依配方識別碼排序，例如資料包加入的配方。
     *
     * @param T 配方內容。
     * @receiver 每個配方的種類順序、配方識別碼與內容。
     * @return 排好的配方內容。
     */
    internal fun <T> List<Triple<Int, String, T>>.sortedByGuideOrder(): List<T> = sortedWith(compareBy({ it.first }, { it.second !in WOODEN_RECIPE_IDS }, { it.second })).map { it.third }

    /**
     * 把配方材料放進 3×3 材料格。有形配方依寬度換行，無形配方由左到右依序放。
     *
     * @param ingredients 配方材料。
     * @param width 一列的材料數。
     * @return 九個材料格的可用材料。
     */
    private fun gridSlots(ingredients: List<Ingredient>, width: Int): List<List<ItemStack>> {
        val slots = MutableList(GuideRecipeLayout.GRID_SIZE * GuideRecipeLayout.GRID_SIZE) { emptyList<ItemStack>() }
        ingredients.forEachIndexed { index, ingredient ->
            val row = index / width
            val column = index % width
            if (row < GuideRecipeLayout.GRID_SIZE && column < GuideRecipeLayout.GRID_SIZE) {
                slots[row * GuideRecipeLayout.GRID_SIZE + column] = ingredient.items.filterNot(ItemStack::isEmpty)
            }
        }
        return slots
    }

    /** 麻將桌配方的排序。 */
    internal const val TABLE_ORDER = 0

    /** 麻將凳配方的排序。 */
    internal const val STOOL_ORDER = 1

    /** 同類中排在最前面的內建木製桌椅配方。 */
    private val WOODEN_RECIPE_IDS = setOf(MahjongCraftMetadata.id("wooden_mahjong_table"), MahjongCraftMetadata.id("wooden_mahjong_stool"))
}
