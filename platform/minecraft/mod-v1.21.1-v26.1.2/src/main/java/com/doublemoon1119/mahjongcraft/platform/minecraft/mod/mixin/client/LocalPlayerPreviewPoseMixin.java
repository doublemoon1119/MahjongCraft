package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.mixin.client;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.character.PreviewStandingPose;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 房間卡片以站姿畫出本人時，回報沒有蹲下；只在 {@link PreviewStandingPose} 生效期間改變原版行為。
 * 本人的蹲下狀態不看姿勢，而是看自己的按鍵狀態，所以另外處理。
 */
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerPreviewPoseMixin {
    /** 生效時不蹲下。 */
    @Inject(method = "isCrouching", at = @At("HEAD"), cancellable = true)
    private void mahjongcraft$notCrouching(CallbackInfoReturnable<Boolean> callback) {
        if (PreviewStandingPose.isActive(this)) callback.setReturnValue(false);
    }
}
