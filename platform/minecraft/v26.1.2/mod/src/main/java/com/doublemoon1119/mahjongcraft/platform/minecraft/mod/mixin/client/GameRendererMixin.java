package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.mixin.client;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.SceneTargetPool;
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.MouseModeHook;
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.WorldRenderFinishedHook;
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.ClientHandTileLayoutBridge;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 在原版每一幀的各個階段通知本 mod，並讓滑鼠模式的畫面不受玩家動作影響。 */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    /** 目前的客戶端，由原版 renderer 持有。 */
    @Shadow @Final private Minecraft minecraft;

    /** 每幀先固定本人牌張的顯示結果，視線選取與 renderer 不各自重算。 */
    @Inject(method = "update", at = @At("HEAD"))
    private void mahjongcraft$beginHandDisplayFrame(DeltaTracker deltaTracker, boolean advanceGameTime, CallbackInfo callbackInfo) {
        // 與原版交給視線選取的進度相同。
        ClientHandTileLayoutBridge.beginFrame(minecraft, deltaTracker.getGameTimeDeltaPartialTick(false));
    }

    /** 開始收集這一幀的畫面內容前，收回上一幀畫介面中立體場景用的圖片。 */
    @Inject(method = "extract", at = @At("HEAD"))
    private void mahjongcraft$beginSceneFrame(DeltaTracker deltaTracker, boolean advanceGameTime, CallbackInfo callbackInfo) {
        SceneTargetPool.beginFrame();
    }

    /** 原版畫完整個世界後（光影模組的後製也已完成）、畫手上物品之前，通知世界繪製完成。 */
    @Inject(
        method = "renderLevel",
        at = @At(value = "INVOKE_STRING", target = "Lnet/minecraft/util/profiling/ProfilerFiller;popPush(Ljava/lang/String;)V", args = "ldc=hand")
    )
    private void mahjongcraft$afterLevelRender(DeltaTracker deltaTracker, CallbackInfo callbackInfo) {
        WorldRenderFinishedHook.fire();
    }

    /** 鏡頭不在玩家的視角時，不隨玩家走路或受傷搖晃，游標才會對準畫面上看到的牌。 */
    @Inject(method = {"bobHurt", "bobView"}, at = @At("HEAD"), cancellable = true)
    private void mahjongcraft$keepMouseModeCameraSteady(CallbackInfo callbackInfo) {
        if (MouseModeHook.isAway()) callbackInfo.cancel();
    }

    /** 鏡頭不在玩家的視角時，不畫玩家拿在手上的東西。 */
    @Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
    private void mahjongcraft$hideItemInHand(CallbackInfo callbackInfo) {
        if (MouseModeHook.isAway()) callbackInfo.cancel();
    }
}
