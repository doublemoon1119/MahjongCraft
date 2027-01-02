package com.doublemoon1119.mahjongcraft.example.fabric

import com.doublemoon1119.mahjongcraft.example.minecraft.mod.registry.ExampleRegistrar
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab
import net.minecraft.core.Registry
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.resources.ResourceKey
import net.minecraft.world.item.CreativeModeTab

/** 以 Fabric 的方式實作 [ExampleRegistrar]：呼叫當下就寫入原版登記表。 */
object FabricExampleRegistrar : ExampleRegistrar {
    override fun <T : Any> register(registry: ResourceKey<out Registry<in T>>, id: Identifier, factory: () -> T, onRegistered: (T) -> Unit) {
        @Suppress("UNCHECKED_CAST")
        val target = checkNotNull(BuiltInRegistries.REGISTRY.getValue(registry.identifier()) as Registry<in T>?) { "Unknown registry ${registry.identifier()}" }
        onRegistered(Registry.register(target, id, factory()))
    }

    override fun creativeModeTabBuilder(): CreativeModeTab.Builder = FabricCreativeModeTab.builder()
}
