package com.doublemoon1119.mahjongcraft.example.minecraft.mod.furniture.client

import com.doublemoon1119.mahjongcraft.example.minecraft.mod.furniture.ExampleChairSeatEntity
import com.doublemoon1119.mahjongcraft.example.minecraft.mod.furniture.ExampleCushionEntity
import com.doublemoon1119.mahjongcraft.example.minecraft.mod.furniture.ExampleFurnitureEntities
import com.doublemoon1119.mahjongcraft.example.minecraft.mod.furniture.ExampleFurnitureItems
import com.doublemoon1119.mahjongcraft.example.minecraft.mod.registry.ExampleRendererRegistrar
import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.entity.EntityRenderer
import net.minecraft.client.renderer.entity.EntityRendererProvider
import net.minecraft.client.renderer.entity.state.EntityRenderState
import net.minecraft.client.renderer.entity.state.ThrownItemRenderState
import net.minecraft.client.renderer.state.level.CameraRenderState
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.world.item.ItemDisplayContext
import net.minecraft.world.item.ItemStack

/** 範例家具 entity 的 client renderer 註冊入口。 */
object ExampleFurnitureRenderers {
    /**
     * 登記範例椅子座位與坐墊的 client renderer。
     *
     * @param registrar 載入器的繪製器登記方式。
     */
    fun register(registrar: ExampleRendererRegistrar) {
        registrar.register(ExampleFurnitureEntities.chairSeat, ::ExampleChairSeatRenderer)
        registrar.register(ExampleFurnitureEntities.cushion, ::ExampleCushionRenderer)
    }
}

/**
 * 不繪製隱形椅子座位 entity 的 renderer。
 *
 * @param context Minecraft renderer factory 提供的 client context。
 */
private class ExampleChairSeatRenderer(
    context: EntityRendererProvider.Context,
) : EntityRenderer<ExampleChairSeatEntity, EntityRenderState>(context) {
    override fun createRenderState(): EntityRenderState = EntityRenderState()
}

/**
 * 使用坐墊物品模型繪製可保存坐墊 entity。
 *
 * @param context Minecraft renderer factory 提供的 client context。
 */
private class ExampleCushionRenderer(
    context: EntityRendererProvider.Context,
) : EntityRenderer<ExampleCushionEntity, ThrownItemRenderState>(context) {
    /** 原版物品模型的選取方式。 */
    private val itemModelResolver = context.itemModelResolver

    override fun createRenderState(): ThrownItemRenderState = ThrownItemRenderState()

    /** 記下坐墊的物品模型。 */
    override fun extractRenderState(entity: ExampleCushionEntity, state: ThrownItemRenderState, partialTicks: Float) {
        super.extractRenderState(entity, state, partialTicks)
        itemModelResolver.updateForNonLiving(state.item, ItemStack(ExampleFurnitureItems.cushion), ItemDisplayContext.NONE, entity)
    }

    /** 將坐墊物品模型放在 entity 的中心。 */
    override fun submit(state: ThrownItemRenderState, poseStack: PoseStack, collector: SubmitNodeCollector, camera: CameraRenderState) {
        super.submit(state, poseStack, collector, camera)
        poseStack.pushPose()
        poseStack.translate(0.0, 0.5, 0.0)
        state.item.submit(poseStack, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor)
        poseStack.popPose()
    }
}
