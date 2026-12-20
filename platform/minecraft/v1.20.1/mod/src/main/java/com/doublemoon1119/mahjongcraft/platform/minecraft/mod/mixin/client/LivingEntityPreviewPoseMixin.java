package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.mixin.client;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.character.PreviewStandingPose;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 房間卡片以站姿畫出生物時，回報沒有滑翔、游泳或激流旋轉；只在 {@link PreviewStandingPose} 生效期間改變原版行為。 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityPreviewPoseMixin {
    /** 生效時不在滑翔。 */
    @Inject(method = "isFallFlying", at = @At("HEAD"), cancellable = true)
    private void mahjongcraft$notFallFlying(CallbackInfoReturnable<Boolean> callback) {
        if (PreviewStandingPose.isActive(this)) callback.setReturnValue(false);
    }

    /** 生效時不在游泳動作中。 */
    @Inject(method = "getSwimAmount", at = @At("HEAD"), cancellable = true)
    private void mahjongcraft$notSwimming(float partialTick, CallbackInfoReturnable<Float> callback) {
        if (PreviewStandingPose.isActive(this)) callback.setReturnValue(0f);
    }

    /** 生效時不在激流旋轉中。 */
    @Inject(method = "isAutoSpinAttack", at = @At("HEAD"), cancellable = true)
    private void mahjongcraft$notSpinning(CallbackInfoReturnable<Boolean> callback) {
        if (PreviewStandingPose.isActive(this)) callback.setReturnValue(false);
    }
}
