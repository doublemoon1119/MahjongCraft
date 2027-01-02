package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.item

import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.InteractionResultHolder
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.Level

/**
 * 拿在手上對空氣按右鍵時有作用的物品：子類別在 [useInAir] 處理，各版本的原版使用方法都交給它。
 *
 * @param properties 原版物品設定。
 */
abstract class MahjongUsableItem(properties: Properties) : Item(properties) {
    /**
     * 玩家對空氣使用這個物品時呼叫。
     *
     * @param world 互動所在世界。
     * @param user 使用物品的玩家。
     * @param stack 手上的物品，可以直接修改。
     * @return 互動結果。
     */
    protected abstract fun useInAir(world: Level, user: Player, stack: ItemStack): InteractionResult

    final override fun use(world: Level, user: Player, hand: InteractionHand): InteractionResultHolder<ItemStack> {
        val stack = user.getItemInHand(hand)
        return InteractionResultHolder(useInAir(world, user, stack), stack)
    }
}
