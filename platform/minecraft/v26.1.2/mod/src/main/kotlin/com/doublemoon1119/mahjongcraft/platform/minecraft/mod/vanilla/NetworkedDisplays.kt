package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla

import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import com.mojang.brigadier.exceptions.CommandSyntaxException
import com.mojang.serialization.JsonOps
import net.minecraft.core.HolderLookup
import net.minecraft.nbt.NbtOps
import net.minecraft.nbt.TagParser
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.ComponentSerialization
import net.minecraft.world.item.ItemStack

/**
 * 轉成可以放進網路訊息的文字。
 *
 * @param text 文字元件。
 * @param registries 登記表的內容。
 * @return 文字元件的 JSON。
 */
fun encodeText(text: Component, registries: HolderLookup.Provider): String = ComponentSerialization.CODEC.encodeStart(registries.createSerializationContext(JsonOps.INSTANCE), text).getOrThrow().toString()

/**
 * 還原 [encodeText] 的文字。
 *
 * @param json 文字元件的 JSON。
 * @param registries 登記表的內容。
 * @return 文字元件。無法讀取時為空白。
 */
fun decodeText(json: String, registries: HolderLookup.Provider): Component = try {
    ComponentSerialization.CODEC.parse(registries.createSerializationContext(JsonOps.INSTANCE), JsonParser.parseString(json)).result().orElseGet { Component.empty() }
} catch (_: JsonParseException) {
    Component.empty()
}

/**
 * 把物品轉成可以放進網路訊息的文字。
 *
 * @param stack 物品。
 * @param registries 登記表的內容。
 * @return 物品的文字格式 NBT。沒有物品時為空字串。
 */
fun encodeItem(stack: ItemStack, registries: HolderLookup.Provider): String = if (stack.isEmpty) "" else ItemStack.CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), stack).getOrThrow().toString()

/**
 * 還原 [encodeItem] 的物品。
 *
 * @param text 物品的文字格式 NBT。
 * @param registries 登記表的內容。
 * @return 物品。無法讀取或沒有這種物品時為空。
 */
fun decodeItem(text: String, registries: HolderLookup.Provider): ItemStack = try {
    if (text.isEmpty()) ItemStack.EMPTY else ItemStack.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), TagParser.parseCompoundFully(text)).result().orElse(ItemStack.EMPTY)
} catch (_: CommandSyntaxException) {
    ItemStack.EMPTY
}
