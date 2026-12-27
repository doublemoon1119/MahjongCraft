package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.mixin.client;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.MouseModeHook;
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.figure.FadedEntityRendering;
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.table.status.HiddenTableCenterEntities;
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.HiddenDebugHitboxEntity;
import com.llamalad7.mixinextras.injector.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import kotlin.Unit;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 碰撞箱除錯顯示略過 {@link HiddenDebugHitboxEntity}，並略過 {@link HiddenTableCenterEntities} 中的實體與擋住滑鼠模式鏡頭的人，其中一部分的人改為半透明；其他實體照原版繪製。 */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherMixin {
    /** 實體不是 {@link HiddenDebugHitboxEntity} 時才畫碰撞箱。 */
    @WrapWithCondition(
        method = "render(Lnet/minecraft/world/entity/Entity;DDDFFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/EntityRenderDispatcher;renderHitbox(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/world/entity/Entity;FFFF)V"
        )
    )
    private boolean mahjongcraft$skipHiddenDebugHitbox(
        PoseStack poseStack,
        VertexConsumer vertexConsumer,
        Entity entity,
        float partialTick,
        float red,
        float green,
        float blue
    ) {
        return !(entity instanceof HiddenDebugHitboxEntity);
    }

    /** 桌面局況面板顯示文字時，不畫桌子中央的牌與物件，光影的陰影那一輪也不畫。 */
    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private void mahjongcraft$skipHiddenTableCenter(
        Entity entity,
        Frustum frustum,
        double x,
        double y,
        double z,
        CallbackInfoReturnable<Boolean> callbackInfo
    ) {
        if (HiddenTableCenterEntities.isHidden(entity)) callbackInfo.setReturnValue(false);
    }

    /** 滑鼠模式中不畫站在鏡頭與牌桌之間的人，頭上的名字也不畫。 */
    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private void mahjongcraft$skipBlockingMouseMode(
        Entity entity,
        Frustum frustum,
        double x,
        double y,
        double z,
        CallbackInfoReturnable<Boolean> callbackInfo
    ) {
        if (MouseModeHook.hides(entity)) callbackInfo.setReturnValue(false);
    }

    /** 滑鼠模式中擋住牌桌的人畫成半透明，見 {@link FadedEntityRendering}。 */
    @WrapOperation(
        method = "render(Lnet/minecraft/world/entity/Entity;DDDFFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/EntityRenderer;render(Lnet/minecraft/world/entity/Entity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"
        )
    )
    private void mahjongcraft$fadeBlockingMouseMode(
        EntityRenderer<Entity> renderer,
        Entity entity,
        float yaw,
        float partialTick,
        PoseStack poseStack,
        MultiBufferSource buffers,
        int light,
        Operation<Void> original
    ) {
        FadedEntityRendering.render(entity, poseStack, buffers, (stack, consumers) -> {
            original.call(renderer, entity, yaw, partialTick, stack, consumers, light);
            return Unit.INSTANCE;
        });
    }

    /** 變淡的人身上不畫火焰，才不會擋住牌桌。 */
    @WrapOperation(
        method = "render(Lnet/minecraft/world/entity/Entity;DDDFFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;displayFireAnimation()Z")
    )
    private boolean mahjongcraft$hideFadedFire(Entity entity, Operation<Boolean> original) {
        return FadedEntityRendering.showsFire(entity, original.call(entity));
    }
}
