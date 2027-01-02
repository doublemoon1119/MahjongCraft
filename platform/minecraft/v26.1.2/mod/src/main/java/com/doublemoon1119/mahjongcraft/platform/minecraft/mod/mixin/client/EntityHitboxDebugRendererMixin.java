package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.mixin.client;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.HiddenDebugHitboxEntity;
import net.minecraft.client.renderer.debug.EntityHitboxDebugRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 碰撞箱除錯顯示略過 {@link HiddenDebugHitboxEntity}。 */
@Mixin(EntityHitboxDebugRenderer.class)
public abstract class EntityHitboxDebugRendererMixin {
    /** 實體不是 {@link HiddenDebugHitboxEntity} 時才畫碰撞箱。 */
    @Inject(method = "showHitboxes", at = @At("HEAD"), cancellable = true)
    private void mahjongcraft$skipHiddenDebugHitbox(Entity entity, float partialTicks, boolean isServerEntity, CallbackInfo callbackInfo) {
        if (entity instanceof HiddenDebugHitboxEntity) callbackInfo.cancel();
    }
}
