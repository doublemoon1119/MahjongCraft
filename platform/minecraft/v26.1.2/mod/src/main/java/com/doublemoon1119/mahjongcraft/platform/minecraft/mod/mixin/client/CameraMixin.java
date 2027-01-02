package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.mixin.client;

import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.CameraPose;
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.MouseModeHook;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 滑鼠模式期間把鏡頭移到牌桌上方。原版每一幀都會先把鏡頭放在玩家的視角。 */
@Mixin(Camera.class)
public abstract class CameraMixin {
    /** 鏡頭是否不在玩家身上。在玩家身上時，光影模組會自己畫出玩家的手。 */
    @Shadow private boolean detached;

    /** 原版設定鏡頭方向的方法。 */
    @Shadow protected abstract void setRotation(float yRot, float xRot);

    /** 原版設定鏡頭位置的方法。 */
    @Shadow protected abstract void setPosition(double x, double y, double z);

    /** 原版放好鏡頭後移到牌桌上方，並當作不在玩家身上，不畫自己的手。自己的身體由 {@link MouseModeHook#hides} 藏起來。 */
    @Inject(method = "alignWithEntity", at = @At("RETURN"))
    private void mahjongcraft$moveToTable(float partialTicks, CallbackInfo callbackInfo) {
        CameraPose pose = MouseModeHook.nextFrame((Camera) (Object) this);
        if (pose == null) return;
        detached = true;
        setRotation((float) pose.getYaw(), (float) pose.getPitch());
        setPosition(pose.getX(), pose.getY(), pose.getZ());
    }

    /** 滑鼠模式的鏡頭使用自己的視野角度。手上物品的視野不受影響。 */
    @Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
    private void mahjongcraft$useMouseModeFov(float partialTicks, CallbackInfoReturnable<Float> callbackInfo) {
        callbackInfo.setReturnValue((float) MouseModeHook.fov(callbackInfo.getReturnValueF()));
    }
}
