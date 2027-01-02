package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.mixin;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture.AutotestFrameCapture;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 一輪 {@code runTick} 的開頭、{@code GameRenderer.render} 返回與 {@code blitToScreen} 之前，見 {@link AutotestFrameCapture}。 */
@Mixin(Minecraft.class)
public abstract class MinecraftFrameCaptureMixin {
    /** 一輪開始：清掉上一輪的紀錄。 */
    @Inject(method = "runTick(Z)V", at = @At("HEAD"), require = 1, allow = 1)
    private void mahjongcraft$onFrameStart(boolean tick, CallbackInfo ci) {
        AutotestFrameCapture.onFrameStart();
    }

    /** {@code GameRenderer.render} 返回。 */
    @Inject(method = "renderFrame(Z)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;render(Lnet/minecraft/client/DeltaTracker;Z)V", shift = At.Shift.AFTER), require = 1, allow = 1)
    private void mahjongcraft$onRenderReturned(boolean tick, CallbackInfo ci) {
        AutotestFrameCapture.onRenderReturned();
    }

    /** 送上螢幕之前（載入器的繪製後事件之後）：判斷並擷取這一幀。 */
    @Inject(method = "renderFrame(Z)V", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/pipeline/RenderTarget;blitToScreen()V"), require = 1, allow = 1)
    private void mahjongcraft$beforeBlit(boolean tick, CallbackInfo ci) {
        AutotestFrameCapture.beforeBlit();
    }
}
