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
    @Inject(method = "renderLevel(Lnet/minecraft/client/DeltaTracker;)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;renderLevel(Lcom/mojang/blaze3d/resource/GraphicsResourceAllocator;Lnet/minecraft/client/DeltaTracker;ZLnet/minecraft/client/renderer/state/level/CameraRenderState;Lorg/joml/Matrix4fc;Lcom/mojang/blaze3d/buffers/GpuBufferSlice;Lorg/joml/Vector4f;ZLnet/minecraft/client/renderer/chunk/ChunkSectionsToRender;)V"), require = 1, allow = 1)
    private void mahjongcraft$beforeWorldDraw(CallbackInfo ci) {
        AutotestFrameCapture.beforeWorldDraw(mainCamera);
    }

    /** 世界畫完。 */
    @Inject(method = "renderLevel(Lnet/minecraft/client/DeltaTracker;)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;renderLevel(Lcom/mojang/blaze3d/resource/GraphicsResourceAllocator;Lnet/minecraft/client/DeltaTracker;ZLnet/minecraft/client/renderer/state/level/CameraRenderState;Lorg/joml/Matrix4fc;Lcom/mojang/blaze3d/buffers/GpuBufferSlice;Lorg/joml/Vector4f;ZLnet/minecraft/client/renderer/chunk/ChunkSectionsToRender;)V", shift = At.Shift.AFTER), require = 1, allow = 1)
    private void mahjongcraft$afterWorldDraw(CallbackInfo ci) {
        AutotestFrameCapture.afterWorldDraw();
    }

    /** 整理介面與畫面之前。這個版本在畫世界之前就整理好它們。 */
    @Inject(method = "extract(Lnet/minecraft/client/DeltaTracker;Z)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;extractGui(Lnet/minecraft/client/DeltaTracker;ZZ)V"), require = 1, allow = 1)
    private void mahjongcraft$beforeScreenDraw(CallbackInfo ci) {
        AutotestFrameCapture.beforeScreenDraw();
    }

    /** 畫載入覆蓋層。 */
    @Inject(method = "extractGui(Lnet/minecraft/client/DeltaTracker;ZZ)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Overlay;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V"), require = 1, allow = 1)
    private void mahjongcraft$onOverlayDraw(CallbackInfo ci) {
        AutotestFrameCapture.onOverlayDraw();
    }
}
