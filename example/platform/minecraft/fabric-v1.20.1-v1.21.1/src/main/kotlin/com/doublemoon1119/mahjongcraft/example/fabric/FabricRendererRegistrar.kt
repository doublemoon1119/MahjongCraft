package com.doublemoon1119.mahjongcraft.example.fabric

import com.doublemoon1119.mahjongcraft.example.minecraft.mod.registry.ExampleRendererRegistrar
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry
import net.minecraft.client.renderer.entity.EntityRendererProvider
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityType

/** 呼叫當下就交給 Fabric renderer 登記表的 [ExampleRendererRegistrar]。 */
internal object FabricRendererRegistrar : ExampleRendererRegistrar {
    override fun <T : Entity> register(type: EntityType<out T>, provider: EntityRendererProvider<T>) {
        EntityRendererRegistry.register(type, provider)
    }
}
