package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.item

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import net.minecraft.core.registries.Registries
import net.minecraft.tags.TagKey
import net.minecraft.world.item.Item

/** 本 mod 定義、程式會讀取的物品標籤。內容由資料包決定，其他資料包與模組也能增減。 */
object ModItemTags {
    /** 麻將桌物品，例如指南據此列出麻將桌的合成配方。 */
    val MAHJONG_TABLES: TagKey<Item> = TagKey.create(Registries.ITEM, resourceId(MinecraftModMetadata.MOD_ID, "mahjong_tables"))

    /** 麻將凳物品，例如指南據此列出麻將凳的合成配方。 */
    val MAHJONG_STOOLS: TagKey<Item> = TagKey.create(Registries.ITEM, resourceId(MinecraftModMetadata.MOD_ID, "mahjong_stools"))
}
