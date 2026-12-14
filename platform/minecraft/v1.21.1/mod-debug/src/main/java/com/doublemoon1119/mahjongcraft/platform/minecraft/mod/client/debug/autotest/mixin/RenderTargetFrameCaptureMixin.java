package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.mixin;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture.AutotestFrameCapture;
import com.mojang.blaze3d.pipeline.RenderTarget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 繪製目標配置或釋放緩衝，見 {@link AutotestFrameCapture}。 */
@Mixin(RenderTarget.class)
public abstract class RenderTargetFrameCaptureMixin {
    /** 配置緩衝。 */
    @Inject(method = "createBuffers(IIZ)V", at = @At("HEAD"), require = 1, allow = 1)
    private void mahjongcraft$onCreateBuffers(int width, int height, boolean clearError, CallbackInfo ci) {
        AutotestFrameCapture.onTargetReallocated((RenderTarget) (Object) this);
    }

    /** 釋放緩衝。 */
    @Inject(method = "destroyBuffers()V", at = @At("HEAD"), require = 1, allow = 1)
    private void mahjongcraft$onDestroyBuffers(CallbackInfo ci) {
        AutotestFrameCapture.onTargetReallocated((RenderTarget) (Object) this);
    }
}
