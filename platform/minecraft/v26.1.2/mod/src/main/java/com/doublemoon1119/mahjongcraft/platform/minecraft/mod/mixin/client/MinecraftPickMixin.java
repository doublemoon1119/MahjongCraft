package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.mixin.client;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.MouseModeHook;
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.ClientHandTileLayoutBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 讓本地手牌的 render 位移也參與原版視線選取。 */
@Mixin(Minecraft.class)
public abstract class MinecraftPickMixin {
    /** 準星指著的東西。 */
    @Shadow public @Nullable HitResult hitResult;

    /** 準星指著的實體。 */
    @Shadow public @Nullable Entity crosshairPickEntity;

    /** 原版完成選取後，以本人實際看到的牌張位置修正命中。滑鼠模式中改為游標指著的東西。 */
    @Inject(method = "pick", at = @At("TAIL"))
    private void mahjongcraft$adjustHandTileTarget(float partialTicks, CallbackInfo callbackInfo) {
        Minecraft minecraft = (Minecraft) (Object) this;
        HitResult pointed = MouseModeHook.pick(minecraft);
        HitResult adjusted = pointed != null ? pointed : ClientHandTileLayoutBridge.adjustTarget(minecraft, hitResult, partialTicks);
        if (adjusted != null) {
            hitResult = adjusted;
            crosshairPickEntity = adjusted instanceof EntityHitResult entityHit ? entityHit.getEntity() : null;
        }
    }
}
