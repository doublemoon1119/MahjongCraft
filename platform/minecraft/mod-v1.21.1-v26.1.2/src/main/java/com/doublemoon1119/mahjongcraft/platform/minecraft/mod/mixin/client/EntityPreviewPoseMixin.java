package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.mixin.client;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.character.PreviewStandingPose;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 房間卡片以站姿畫出實體時，回報站立而且沒有坐在其他實體上；只在 {@link PreviewStandingPose} 生效期間改變原版行為。 */
@Mixin(Entity.class)
public abstract class EntityPreviewPoseMixin {
    /** 生效時姿勢為站立，不蹲下、不游泳、不躺下。 */
    @Inject(method = "getPose", at = @At("HEAD"), cancellable = true)
    private void mahjongcraft$standingPose(CallbackInfoReturnable<Pose> callback) {
        if (PreviewStandingPose.isActive(this)) callback.setReturnValue(Pose.STANDING);
    }

    /** 生效時不坐在其他實體上，繪製器不畫成坐姿。 */
    @Inject(method = "isPassenger", at = @At("HEAD"), cancellable = true)
    private void mahjongcraft$notRiding(CallbackInfoReturnable<Boolean> callback) {
        if (PreviewStandingPose.isActive(this)) callback.setReturnValue(false);
    }
}
