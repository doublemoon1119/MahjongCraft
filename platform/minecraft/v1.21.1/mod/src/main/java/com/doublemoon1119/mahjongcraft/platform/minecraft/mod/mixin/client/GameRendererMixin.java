package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.mixin.client;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.WorldRenderFinishedHook;
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.MouseModeHook;
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.ClientHandTileLayoutBridge;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 讓本地手牌的 render 位移也參與原版視線選取。 */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    /** 目前的客戶端，由原版 renderer 持有。 */
    @Shadow @Final private Minecraft minecraft;

    /** 每幀先固定本人牌張的顯示結果，視線選取與 renderer 不各自重算。 */
    @Inject(method = "render", at = @At("HEAD"))
    private void mahjongcraft$beginHandDisplayFrame(DeltaTracker deltaTracker, boolean tick, CallbackInfo callbackInfo) {
        // 與原版 renderLevel 交給視線選取的進度相同。
        ClientHandTileLayoutBridge.beginFrame(minecraft, deltaTracker.getGameTimeDeltaPartialTick(true));
    }

    /** 原版畫完整個世界後（光影模組的後製也已完成）、畫手上物品之前，通知世界繪製完成。 */
    @Inject(
        method = "renderLevel",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/LevelRenderer;renderLevel(Lnet/minecraft/client/DeltaTracker;ZLnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/GameRenderer;Lnet/minecraft/client/renderer/LightTexture;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;)V",
            shift = At.Shift.AFTER
        )
    )
    private void mahjongcraft$afterLevelRender(DeltaTracker deltaTracker, CallbackInfo callbackInfo) {
        WorldRenderFinishedHook.fire();
    }

    /** 原版完成選取後，以本人實際看到的牌張位置修正命中。滑鼠模式中改為游標指著的東西。 */
    @Inject(method = "pick", at = @At("TAIL"))
    private void mahjongcraft$adjustHandTileTarget(float tickDelta, CallbackInfo callbackInfo) {
        HitResult pointed = MouseModeHook.pick(minecraft);
        HitResult adjusted = pointed != null ? pointed : ClientHandTileLayoutBridge.adjustTarget(
            minecraft,
            minecraft.hitResult,
            tickDelta
        );
        if (adjusted != null) {
            minecraft.hitResult = adjusted;
            minecraft.crosshairPickEntity = adjusted instanceof EntityHitResult entityHit ? entityHit.getEntity() : null;
        }
    }

    /** 滑鼠模式的鏡頭使用自己的視野角度。手上物品的視野不受影響。 */
    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
    private void mahjongcraft$useMouseModeFov(Camera camera, float tickDelta, boolean useFovSetting, CallbackInfoReturnable<Double> callbackInfo) {
        if (useFovSetting) callbackInfo.setReturnValue(MouseModeHook.fov(callbackInfo.getReturnValueD()));
    }

    /** 鏡頭不在玩家的視角時，不隨玩家走路或受傷搖晃，游標才會對準畫面上看到的牌。 */
    @Inject(method = {"bobHurt", "bobView"}, at = @At("HEAD"), cancellable = true)
    private void mahjongcraft$keepMouseModeCameraSteady(PoseStack matrices, float tickDelta, CallbackInfo callbackInfo) {
        if (MouseModeHook.isAway()) callbackInfo.cancel();
    }

    /** 鏡頭不在玩家的視角時，不畫玩家拿在手上的東西。 */
    @Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
    private void mahjongcraft$hideItemInHand(Camera camera, float tickDelta, Matrix4f projection, CallbackInfo callbackInfo) {
        if (MouseModeHook.isAway()) callbackInfo.cancel();
    }
}
