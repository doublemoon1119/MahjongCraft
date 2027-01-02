package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.mixin;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestCursor;
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestMouse;
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestRuntime;
import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 自動測試期間忽略滑鼠的點擊、捲動與移動，也不鎖定游標；畫面讀到的游標位置改用 {@link AutotestCursor} 指定的位置。 */
@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
    /** 忽略滑鼠按鍵。{@link AutotestMouse} 送出的點擊照常處理。 */
    @Inject(method = "onButton", at = @At("HEAD"), cancellable = true)
    private void mahjongcraft$ignorePress(long window, MouseButtonInfo button, int action, CallbackInfo callbackInfo) {
        if (AutotestRuntime.isActive() && !AutotestMouse.isPressing()) callbackInfo.cancel();
    }

    /** 忽略滑鼠滾輪。 */
    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void mahjongcraft$ignoreScroll(long window, double horizontal, double vertical, CallbackInfo callbackInfo) {
        if (AutotestRuntime.isActive()) callbackInfo.cancel();
    }

    /** 忽略滑鼠移動。 */
    @Inject(method = "onMove", at = @At("HEAD"), cancellable = true)
    private void mahjongcraft$ignoreMove(long window, double x, double y, CallbackInfo callbackInfo) {
        if (AutotestRuntime.isActive()) callbackInfo.cancel();
    }

    /** 不把游標鎖在遊戲視窗中。 */
    @Inject(method = "grabMouse", at = @At("HEAD"), cancellable = true)
    private void mahjongcraft$keepCursorFree(CallbackInfo callbackInfo) {
        if (AutotestRuntime.isActive()) callbackInfo.cancel();
    }

    /** 測試指定游標位置時，畫面讀到指定的水平位置。 */
    @Inject(method = "xpos", at = @At("HEAD"), cancellable = true)
    private void mahjongcraft$placedX(CallbackInfoReturnable<Double> callbackInfo) {
        Double placed = AutotestCursor.x();
        if (placed != null) callbackInfo.setReturnValue(placed);
    }

    /** 測試指定游標位置時，畫面讀到指定的垂直位置。 */
    @Inject(method = "ypos", at = @At("HEAD"), cancellable = true)
    private void mahjongcraft$placedY(CallbackInfoReturnable<Double> callbackInfo) {
        Double placed = AutotestCursor.y();
        if (placed != null) callbackInfo.setReturnValue(placed);
    }

    /** 測試指定游標位置時，這個版本的畫面依指定的水平位置繪製。 */
    @Inject(method = "getScaledXPos(Lcom/mojang/blaze3d/platform/Window;)D", at = @At("HEAD"), cancellable = true)
    private void mahjongcraft$placedScaledX(Window window, CallbackInfoReturnable<Double> callbackInfo) {
        Double placed = AutotestCursor.x();
        if (placed != null) callbackInfo.setReturnValue(MouseHandler.getScaledXPos(window, placed));
    }

    /** 測試指定游標位置時，這個版本的畫面依指定的垂直位置繪製。 */
    @Inject(method = "getScaledYPos(Lcom/mojang/blaze3d/platform/Window;)D", at = @At("HEAD"), cancellable = true)
    private void mahjongcraft$placedScaledY(Window window, CallbackInfoReturnable<Double> callbackInfo) {
        Double placed = AutotestCursor.y();
        if (placed != null) callbackInfo.setReturnValue(MouseHandler.getScaledYPos(window, placed));
    }
}
