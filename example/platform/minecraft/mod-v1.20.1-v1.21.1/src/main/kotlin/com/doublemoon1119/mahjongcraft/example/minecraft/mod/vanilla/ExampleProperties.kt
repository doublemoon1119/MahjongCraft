package com.doublemoon1119.mahjongcraft.example.minecraft.mod.vanilla

import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.world.item.Item
import net.minecraft.world.level.block.state.BlockBehaviour

/**
 * 一般物品的設定。
 *
 * @param id 物品的登記 ID。部分版本的原版要求建立物品時就指定。
 */
@Suppress("UNUSED_PARAMETER")
fun itemProperties(id: Identifier): Item.Properties = Item.Properties()

/**
 * 方塊物品的設定。
 *
 * @param id 物品的登記 ID，與方塊相同。
 */
@Suppress("UNUSED_PARAMETER")
fun blockItemProperties(id: Identifier): Item.Properties = Item.Properties()

/**
 * 指定這份設定屬於哪個方塊。
 *
 * @param id 方塊的登記 ID。部分版本的原版要求建立方塊時就指定。
 */
@Suppress("UNUSED_PARAMETER")
fun BlockBehaviour.Properties.registeredAs(id: Identifier): BlockBehaviour.Properties = this

/** 依識別碼取得物品，沒有登記時是空氣。 */
fun registeredItem(id: Identifier): Item = BuiltInRegistries.ITEM.get(id)
