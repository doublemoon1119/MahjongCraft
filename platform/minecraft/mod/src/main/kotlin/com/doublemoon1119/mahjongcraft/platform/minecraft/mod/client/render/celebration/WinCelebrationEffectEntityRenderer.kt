package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.CanvasEntityRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.WorldCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.TridentModel
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.celebration.MahjongVisualEffectKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.celebration.WinCelebrationEffectEntity
import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.model.geom.ModelLayers
import net.minecraft.client.renderer.entity.EntityRendererProvider

/**
 * 對局中胡牌特效實體的畫法：依同步的絕對時間換算經過的 tick，交給 [WinCelebrationEffectGeometry] 畫出。
 *
 * @param context Minecraft renderer factory 提供的 client context。
 */
class WinCelebrationEffectEntityRenderer(
    context: EntityRendererProvider.Context,
) : CanvasEntityRenderer<WinCelebrationEffectEntity>(context) {
    /** 特效本身的畫法。 */
    private val geometry = WinCelebrationEffectGeometry(TridentModel(context.bakeLayer(ModelLayers.TRIDENT)))

    /** 依同步的絕對時間畫出特效。伺服器尚未確認、不是胡牌特效或不在播放時間內時不畫。 */
    override fun draw(
        entity: WinCelebrationEffectEntity,
        yaw: Float,
        tickDelta: Float,
        matrices: PoseStack,
        canvas: WorldCanvas,
        light: Int,
    ) {
        if (!entity.displayConfirmed) return
        if (entity.effectKey != MahjongVisualEffectKeys.WIN_CELEBRATION || !entity.isActive(tickDelta)) return
        geometry.render(
            elapsedTicks = entity.level().gameTime.toDouble() + tickDelta - entity.startGameTime,
            seed = entity.animationSeed,
            matrices = matrices,
            canvas = canvas,
            light = light,
        )
    }
}
