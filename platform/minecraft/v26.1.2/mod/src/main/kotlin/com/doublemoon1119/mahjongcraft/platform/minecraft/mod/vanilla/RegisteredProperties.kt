package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla

import net.minecraft.core.registries.Registries
import net.minecraft.resources.ResourceKey
import net.minecraft.world.item.Item
import net.minecraft.world.level.block.state.BlockBehaviour

/**
 * 建立一般物品的設定。
 *
 * @param id 物品的登記 ID。部分版本的原版要求建立物品時就指定，用來決定名稱與模型。
 * @return 可以繼續調整的物品設定。
 */
fun itemProperties(id: Identifier): Item.Properties = Item.Properties().setId(ResourceKey.create(Registries.ITEM, id))

/**
 * 建立方塊物品的設定，物品與方塊使用相同的名稱。
 *
 * @param id 物品的登記 ID，與方塊相同。
 * @return 可以繼續調整的物品設定。
 */
fun blockItemProperties(id: Identifier): Item.Properties = itemProperties(id).useBlockDescriptionPrefix()

/**
 * 指定方塊設定所屬的方塊。部分版本的原版要求建立方塊時就指定，用來決定名稱與掉落物。
 *
 * @param id 方塊的登記 ID。
 * @return 這份設定。
 */
fun BlockBehaviour.Properties.registeredAs(id: Identifier): BlockBehaviour.Properties = setId(ResourceKey.create(Registries.BLOCK, id))
