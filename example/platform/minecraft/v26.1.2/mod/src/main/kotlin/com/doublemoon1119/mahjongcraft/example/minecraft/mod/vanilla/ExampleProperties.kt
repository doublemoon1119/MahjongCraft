package com.doublemoon1119.mahjongcraft.example.minecraft.mod.vanilla

import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.core.registries.Registries
import net.minecraft.resources.ResourceKey
import net.minecraft.world.item.Item
import net.minecraft.world.level.block.state.BlockBehaviour

/**
 * 一般物品的設定。
 *
 * @param id 物品的登記 ID。部分版本的原版要求建立物品時就指定。
 */
fun itemProperties(id: Identifier): Item.Properties = Item.Properties().setId(ResourceKey.create(Registries.ITEM, id))

/**
 * 方塊物品的設定。
 *
 * @param id 物品的登記 ID，與方塊相同。
 */
fun blockItemProperties(id: Identifier): Item.Properties = itemProperties(id).useBlockDescriptionPrefix()

/**
 * 指定這份設定屬於哪個方塊。
 *
 * @param id 方塊的登記 ID。部分版本的原版要求建立方塊時就指定。
 */
fun BlockBehaviour.Properties.registeredAs(id: Identifier): BlockBehaviour.Properties = setId(ResourceKey.create(Registries.BLOCK, id))

/** 依識別碼取得物品，沒有登記時是空氣。 */
fun registeredItem(id: Identifier): Item = BuiltInRegistries.ITEM.getValue(id)
