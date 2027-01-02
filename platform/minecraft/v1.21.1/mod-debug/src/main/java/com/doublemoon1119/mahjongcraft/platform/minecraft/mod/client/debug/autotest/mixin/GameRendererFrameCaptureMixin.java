package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.mixin;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture.AutotestFrameCapture;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 畫世界時傳入的鏡頭、世界畫完與畫載入覆蓋層，見 {@link AutotestFrameCapture}。 */
@Mixin(GameRenderer.class)
public abstract class GameRendererFrameCaptureMixin {
    /** 傳給世界繪製的鏡頭。 */
    @Shadow
    @Final
    private Camera mainCamera;

    /** 畫世界之前：記下這次實際用的鏡頭。 */
    @Inject(method = "renderLevel(Lnet/minecraft/client/DeltaTracker;)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;renderLevel(Lnet/minecraft/client/DeltaTracker;ZLnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/GameRenderer;Lnet/minecraft/client/renderer/LightTexture;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;)V"), require = 1, allow = 1)
    private void mahjongcraft$beforeWorldDraw(CallbackInfo ci) {
        AutotestFrameCapture.beforeWorldDraw(mainCamera);
    }

    /** 世界畫完，接著畫介面與畫面。 */
    @Inject(method = "renderLevel(Lnet/minecraft/client/DeltaTracker;)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;renderLevel(Lnet/minecraft/client/DeltaTracker;ZLnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/GameRenderer;Lnet/minecraft/client/renderer/LightTexture;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;)V", shift = At.Shift.AFTER), require = 1, allow = 1)
    private void mahjongcraft$afterWorldDraw(CallbackInfo ci) {
        AutotestFrameCapture.afterWorldDraw();
        AutotestFrameCapture.beforeScreenDraw();
    }

    /** 畫載入覆蓋層。 */
    @Inject(method = "render(Lnet/minecraft/client/DeltaTracker;Z)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Overlay;render(Lnet/minecraft/client/gui/GuiGraphics;IIF)V"), require = 1, allow = 1)
    private void mahjongcraft$onOverlayDraw(CallbackInfo ci) {
        AutotestFrameCapture.onOverlayDraw();
    }
}
