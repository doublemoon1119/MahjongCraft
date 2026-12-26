package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.mixin.client;

import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.CameraPose;
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.MouseModeHook;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 滑鼠模式期間把鏡頭移到牌桌上方。原版每一幀都會先把鏡頭放在玩家的視角。 */
@Mixin(Camera.class)
public abstract class CameraMixin {
    /** 鏡頭是否不在玩家身上。在玩家身上時，光影模組會自己畫出玩家的手。 */
    @Shadow private boolean detached;

    /** 原版設定鏡頭方向的方法。 */
    @Shadow protected abstract void setRotation(float yaw, float pitch);

    /** 原版設定鏡頭位置的方法。 */
    @Shadow protected abstract void setPosition(double x, double y, double z);

    /** 原版放好鏡頭後移到牌桌上方，並當作不在玩家身上，不畫自己的手。自己的身體由 {@link MouseModeHook#hides} 藏起來。 */
    @Inject(method = "setup", at = @At("RETURN"))
    private void mahjongcraft$moveToTable(BlockGetter level, Entity entity, boolean thirdPerson, boolean mirrored, float tickDelta, CallbackInfo callbackInfo) {
        CameraPose pose = MouseModeHook.nextFrame((Camera) (Object) this);
        if (pose == null) return;
        detached = true;
        setRotation((float) pose.getYaw(), (float) pose.getPitch());
        setPosition(pose.getX(), pose.getY(), pose.getZ());
    }
}
