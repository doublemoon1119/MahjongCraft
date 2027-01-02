package com.doublemoon1119.mahjongcraft.platform.fabric.client.loader

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.ResourceModel
import net.fabricmc.fabric.api.client.model.loading.v1.UnbakedExtraModel
import net.minecraft.client.renderer.block.dispatch.BlockModelRotation
import net.minecraft.client.resources.model.ModelBaker
import net.minecraft.client.resources.model.ResolvableModel
import net.minecraft.client.resources.model.ResolvedModel
import net.minecraft.client.resources.model.UnbakedModel
import net.minecraft.resources.Identifier

/**
 * 一個額外載入的模型。
 *
 * @property id 模型 ID。
 * @property provided 程式提供的模型。沒有時為 null，改用模型檔。
 */
internal class UnbakedResourceModel(private val id: Identifier, private val provided: UnbakedModel?) : UnbakedExtraModel<ResourceModel> {
    override fun resolveDependencies(resolver: ResolvableModel.Resolver) {
        resolver.markDependency(if (provided == null) id else checkNotNull(provided.parent()) { "Model $id has no parent" })
    }

    override fun bake(baker: ModelBaker): ResourceModel {
        val model = provided?.let { ProvidedModel(id = id, model = it, parent = baker.getModel(checkNotNull(it.parent()))) } ?: baker.getModel(id)
        return ResourceModel(
            quads = model.bakeTopGeometry(model.topTextureSlots, baker, BlockModelRotation.IDENTITY).all,
            transforms = model.topTransforms,
        )
    }

    /**
     * 程式提供的模型接上它的父模型。
     *
     * @property id 模型 ID，只用在原版的記錄訊息。
     * @property model 程式提供的模型。
     * @property parent 父模型。
     */
    private class ProvidedModel(private val id: Identifier, private val model: UnbakedModel, private val parent: ResolvedModel) : ResolvedModel {
        override fun wrapped(): UnbakedModel = model

        override fun parent(): ResolvedModel = parent

        override fun debugName(): String = id.toString()
    }
}
