package com.doublemoon1119.mahjongcraft.platform.fabric.client.loader

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ModelLoading
import com.mojang.serialization.MapCodec
import net.fabricmc.fabric.api.client.model.loading.v1.PreparableModelLoadingPlugin
import net.minecraft.client.renderer.entity.EntityRendererProvider
import net.minecraft.client.renderer.entity.EntityRenderers
import net.minecraft.client.renderer.item.properties.numeric.RangeSelectItemModelProperties
import net.minecraft.client.renderer.item.properties.numeric.RangeSelectItemModelProperty
import net.minecraft.client.renderer.special.SpecialModelRenderer
import net.minecraft.client.renderer.special.SpecialModelRenderers
import net.minecraft.resources.Identifier
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityType

/** 以 Fabric API 實作 [ClientRegistrar]：呼叫當下就完成登記。 */
object FabricClientRegistrar : ClientRegistrar {
    override fun <T : Entity> registerEntityRenderer(type: EntityType<out T>, provider: EntityRendererProvider<T>) {
        EntityRenderers.register(type, provider)
    }

    /** Fabric API 開放原版的登記表，讓模組直接加入。 */
    override fun registerSpecialItemRenderer(id: Identifier, codec: MapCodec<out SpecialModelRenderer.Unbaked<*>>) {
        SpecialModelRenderers.ID_MAPPER.put(id, codec)
    }

    /** Fabric API 開放原版的登記表，讓模組直接加入。 */
    override fun registerNumericItemProperty(id: Identifier, codec: MapCodec<out RangeSelectItemModelProperty>) {
        RangeSelectItemModelProperties.ID_MAPPER.put(id, codec)
    }

    override fun <T : Any> registerModelLoading(loading: ModelLoading<T>) {
        PreparableModelLoadingPlugin.register(
            { state, executor -> loading.prepare(state.resourceManager(), executor) },
        ) { data, context ->
            loading.additionalModels(data).forEach { id ->
                context.addModel(FabricBakedModelLookup.key(id), UnbakedResourceModel(id, loading.resolveModel(data, id)))
            }
        }
    }
}
