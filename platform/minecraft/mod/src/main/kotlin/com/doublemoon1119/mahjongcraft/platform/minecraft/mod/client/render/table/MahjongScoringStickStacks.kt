package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.table

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.item.MahjongScoringStickItem
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.ModItems
import com.doublemoon1119.mahjongcraft.platform.minecraft.stick.MahjongScoringStickDenomination
import net.minecraft.world.item.ItemStack

/** 每個面額共用一個只供繪製使用的點棒 [ItemStack]。桌上的點棒與面板上的點棒圖示畫同一個物品，外觀一致。 */
object MahjongScoringStickStacks {
    /** 物品登記完成後第一次繪製時才建立。 */
    private val stacks: Map<MahjongScoringStickDenomination, ItemStack> by lazy {
        MahjongScoringStickDenomination.entries.associateWith { denomination ->
            ItemStack(ModItems.MAHJONG_SCORING_STICK).also { MahjongScoringStickItem.writeDenomination(it, denomination) }
        }
    }

    /**
     * @param denomination 面額。
     * @return 這個面額的點棒物品。呼叫端不得修改。
     */
    fun of(denomination: MahjongScoringStickDenomination): ItemStack = stacks.getValue(denomination)
}
