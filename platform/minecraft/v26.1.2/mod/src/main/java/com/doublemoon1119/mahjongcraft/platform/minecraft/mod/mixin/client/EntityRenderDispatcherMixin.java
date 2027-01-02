package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.mixin.client;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.MouseModeHook;
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.figure.FadedEntityRendering;
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.table.status.HiddenTableCenterEntities;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import kotlin.Unit;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 略過 {@link HiddenTableCenterEntities} 中的實體與擋住滑鼠模式鏡頭的人，其中一部分的人改為半透明；其他實體照原版繪製。 */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherMixin {
    /** 桌面局況面板顯示文字時，不畫桌子中央的牌與物件，光影的陰影那一輪也不畫。滑鼠模式中不畫站在鏡頭與牌桌之間的人，頭上的名字也不畫。 */
    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private void mahjongcraft$skipHidden(Entity entity, Frustum frustum, double x, double y, double z, CallbackInfoReturnable<Boolean> callbackInfo) {
        if (HiddenTableCenterEntities.isHidden(entity) || MouseModeHook.hides(entity)) callbackInfo.setReturnValue(false);
    }

    /** 取出這一幀要畫的實體時，記下滑鼠模式中擋住牌桌的人要多淡，見 {@link FadedEntityRendering}。 */
    @Inject(method = "extractEntity", at = @At("RETURN"))
    private void mahjongcraft$prepareFading(Entity entity, float partialTicks, CallbackInfoReturnable<EntityRenderState> callbackInfo) {
        FadedEntityRendering.prepare(entity, callbackInfo.getReturnValue());
    }

    /** 滑鼠模式中擋住牌桌的人畫成半透明，見 {@link FadedEntityRendering}。 */
    @WrapOperation(
        method = "submit",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/EntityRenderer;submit(Lnet/minecraft/client/renderer/entity/state/EntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V"
        )
    )
    private void mahjongcraft$fadeBlockingMouseMode(
        EntityRenderer<?, ?> renderer,
        EntityRenderState state,
        PoseStack poseStack,
        SubmitNodeCollector collector,
        CameraRenderState camera,
        Operation<Void> original
    ) {
        FadedEntityRendering.submit(state, poseStack, collector, (stack, target) -> {
            original.call(renderer, state, stack, target, camera);
            return Unit.INSTANCE;
        });
    }
}
