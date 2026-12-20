package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.GuideRecipes.sortedByGuideOrder
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證指南中合成配方的排列順序。 */
class GuideRecipesTest {
    /** 麻將桌在前；同類中木製的內建配方在前，其餘依配方識別碼排序。 */
    @Test
    fun `wooden recipes come first within tables and stools`() {
        val recipes = listOf(
            "mahjongcraft:plastic_mahjong_stool" to GuideRecipes.STOOL_ORDER,
            "mahjongcraft:wooden_mahjong_stool" to GuideRecipes.STOOL_ORDER,
            "mahjongcraft:concrete_mahjong_table" to GuideRecipes.TABLE_ORDER,
            "example:amber_mahjong_table" to GuideRecipes.TABLE_ORDER,
            "mahjongcraft:wooden_mahjong_table" to GuideRecipes.TABLE_ORDER,
        ).map { (id, order) -> Triple(order, id, id) }

        assertEquals(
            expected = listOf(
                "mahjongcraft:wooden_mahjong_table",
                "example:amber_mahjong_table",
                "mahjongcraft:concrete_mahjong_table",
                "mahjongcraft:wooden_mahjong_stool",
                "mahjongcraft:plastic_mahjong_stool",
            ),
            actual = recipes.sortedByGuideOrder(),
        )
    }
}
