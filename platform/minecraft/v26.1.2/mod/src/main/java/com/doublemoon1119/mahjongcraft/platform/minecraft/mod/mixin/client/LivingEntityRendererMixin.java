package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.mixin.client;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.character.PreviewStandingPose;
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.SceneEntityTranslucency;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.CapeLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 改變場景生物與房間卡片上人物的畫法，其他時候維持原版行為。
 *
 * <ul>
 *   <li>{@link SceneEntityTranslucency} 生效期間，只畫披風這一種附加圖層，頭上不畫名字。</li>
 *   <li>{@link PreviewStandingPose} 生效期間，房間卡片上的人物頭上不畫名字。</li>
 * </ul>
 */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {
    /** 房間卡片上的人物與半透明的人物頭上不畫名字。原版先看計分板隊伍的設定，所以在判斷之前就攔下。 */
    @Inject(method = "shouldShowName(Lnet/minecraft/world/entity/LivingEntity;D)Z", at = @At("HEAD"), cancellable = true)
    private void mahjongcraft$previewWithoutName(LivingEntity entity, double distanceToCameraSq, CallbackInfoReturnable<Boolean> callback) {
        if (PreviewStandingPose.isActive(entity) || SceneEntityTranslucency.isActive()) callback.setReturnValue(false);
    }

    /** 生效時只畫能以半透明畫出的附加圖層，例如披風；盔甲、手持物品等其他圖層不畫。 */
    @WrapWithCondition(
        method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/layers/RenderLayer;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/EntityRenderState;FF)V"
        )
    )
    private boolean mahjongcraft$translucentLayersOnly(
        RenderLayer<?, ?> layer,
        PoseStack poseStack,
        SubmitNodeCollector collector,
        int light,
        EntityRenderState state,
        float yRot,
        float xRot
    ) {
        return !SceneEntityTranslucency.isActive() || layer instanceof CapeLayer;
    }
}
