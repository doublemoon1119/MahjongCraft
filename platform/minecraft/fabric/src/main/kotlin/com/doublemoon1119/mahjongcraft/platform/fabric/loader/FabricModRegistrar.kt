package com.doublemoon1119.mahjongcraft.platform.fabric.loader

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ModRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.RegisteredEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import net.minecraft.core.Registry
import net.minecraft.resources.ResourceKey
import net.minecraft.world.item.CreativeModeTab

/** 以 Fabric 的方式實作 [ModRegistrar]：呼叫當下就寫入登記表。 */
object FabricModRegistrar : ModRegistrar {
    override fun <R : Any, T : R> register(
        registry: ResourceKey<out Registry<R>>,
        id: Identifier,
        factory: () -> T,
    ): RegisteredEntry<T> {
        val target = checkNotNull(registryOf(registry)) { "Unknown registry $registry" }
        val value = Registry.register(target, id, factory())
        return RegisteredEntry { value }
    }

    override fun afterRegistration(action: () -> Unit) {
        action()
    }

    override fun creativeModeTabBuilder(): CreativeModeTab.Builder = newCreativeModeTab()
}
