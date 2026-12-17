package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.mixin;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate.AutotestClientFreezes;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 凍結時（見 {@link AutotestClientFreezes}）停住的實體畫在最後一刻的位置，不在兩刻之間內插，和原版凍結一樣，所以畫面不再變化。
 */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererFreezeMixin {
    /** 畫一個實體。 */
    @WrapOperation(
        method = "renderLevel",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/LevelRenderer;renderEntity(Lnet/minecraft/world/entity/Entity;DDDFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;)V"
        ),
        require = 1,
        allow = 1
    )
    private void mahjongcraft$renderEntity(
        LevelRenderer renderer,
        Entity entity,
        double cameraX,
        double cameraY,
        double cameraZ,
        float partialTick,
        PoseStack poseStack,
        MultiBufferSource bufferSource,
        Operation<Void> original
    ) {
        float tick = AutotestClientFreezes.entityFrozen(entity) ? 1.0F : partialTick;
        original.call(renderer, entity, cameraX, cameraY, cameraZ, tick, poseStack, bufferSource);
    }
}
