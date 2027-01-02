package com.doublemoon1119.mahjongcraft.platform.fabric.loader

import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents
import net.minecraft.core.Registry
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.ResourceKey
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.item.CreativeModeTab
import net.minecraft.world.level.chunk.LevelChunk

/**
 * 取得原版的登記表。
 *
 * @param key 登記表的鍵。
 * @return 登記表。沒有這個登記表時為 null。
 */
@Suppress("UNCHECKED_CAST")
internal fun <R : Any> registryOf(key: ResourceKey<out Registry<R>>): Registry<R>? = BuiltInRegistries.REGISTRY.getValue(key.identifier()) as Registry<R>?

/** 開始建立創造模式的物品分頁。 */
internal fun newCreativeModeTab(): CreativeModeTab.Builder = FabricCreativeModeTab.builder()

/**
 * 登記區塊載入後的處理。
 *
 * @param listener 收到世界與載入的區塊。
 */
internal fun registerChunkLoad(listener: (ServerLevel, LevelChunk) -> Unit) = ServerChunkEvents.CHUNK_LOAD.register { world, chunk, _ -> listener(world, chunk) }
