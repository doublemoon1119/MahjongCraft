package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.item

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.item.MahjongScoringStickItem
import com.mojang.serialization.MapCodec
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.renderer.item.properties.numeric.RangeSelectItemModelProperty
import net.minecraft.world.entity.ItemOwner
import net.minecraft.world.item.ItemStack

/** 物品定義用來選擇點棒模型的數值：依點棒保存的面額。 */
object ScoringStickDenominationProperty : RangeSelectItemModelProperty {
    /** 讀取物品定義的方式，沒有設定。 */
    val CODEC: MapCodec<ScoringStickDenominationProperty> = MapCodec.unit(this)

    override fun get(itemStack: ItemStack, level: ClientLevel?, owner: ItemOwner?, seed: Int): Float = MahjongScoringStickItem.readDenomination(itemStack).toModelPredicateValue()

    override fun type(): MapCodec<ScoringStickDenominationProperty> = CODEC
}
