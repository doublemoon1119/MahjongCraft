package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas

import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.entity.EntityRenderer
import net.minecraft.client.renderer.entity.EntityRendererProvider
import net.minecraft.client.renderer.state.level.CameraRenderState
import net.minecraft.util.Mth
import net.minecraft.world.entity.Entity

/**
 * 以 [WorldCanvas] 繪製的實體繪製器。
 *
 * @param context 原版建立繪製器時提供的資料。
 */
abstract class CanvasEntityRenderer<T : Entity>(context: EntityRendererProvider.Context) : EntityRenderer<T, CanvasEntityRenderState<T>>(context) {
    /**
     * 畫出實體。
     *
     * @param entity 實體。
     * @param yaw 實體的朝向。
     * @param tickDelta 這一幀在遊戲刻中的進度。
     * @param matrices 原點在實體位置的座標轉換。
     * @param canvas 繪製環境。
     * @param light 實體位置的光照值。
     */
    protected open fun draw(entity: T, yaw: Float, tickDelta: Float, matrices: PoseStack, canvas: WorldCanvas, light: Int) = Unit

    /**
     * 是否畫出原版的附加內容，例如名牌。
     *
     * @param entity 實體。
     */
    protected open fun drawsNameTag(entity: T): Boolean = true

    final override fun createRenderState(): CanvasEntityRenderState<T> = CanvasEntityRenderState()

    final override fun extractRenderState(entity: T, state: CanvasEntityRenderState<T>, partialTicks: Float) {
        super.extractRenderState(entity, state, partialTicks)
        state.entity = entity
        state.tickDelta = partialTicks
        state.yaw = Mth.lerp(partialTicks, entity.yRotO, entity.yRot)
    }

    final override fun submit(state: CanvasEntityRenderState<T>, poseStack: PoseStack, collector: SubmitNodeCollector, camera: CameraRenderState) {
        val entity = state.entity ?: return
        if (drawsNameTag(entity)) super.submit(state, poseStack, collector, camera)
        draw(entity, state.yaw, state.tickDelta, poseStack, WorldCanvas(collector), state.lightCoords)
    }
}
