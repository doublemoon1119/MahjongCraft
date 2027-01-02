package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.mixin;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate.AutotestClientTickRate;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import java.util.function.BooleanSupplier;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 用戶端世界的刻速 hook（見 {@link AutotestClientTickRate}）：這一刻原版會不會推進時間，以及時間真的推進了。 */
@Mixin(ClientLevel.class)
public abstract class ClientLevelTickRateMixin {
    /** 這一刻原版會不會推進時間。 */
    @ModifyExpressionValue(
        method = "tick(Ljava/util/function/BooleanSupplier;)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/TickRateManager;runsNormally()Z"),
        require = 1,
        allow = 1
    )
    private boolean mahjongcraft$onLevelTick(boolean runsNormally) {
        AutotestClientTickRate.onLevelTick(this, runsNormally);
        return runsNormally;
    }

    /** 時間推進了一刻。 */
    @Inject(
        method = "tickTime()V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel$ClientLevelData;setGameTime(J)V", shift = At.Shift.AFTER),
        require = 1,
        allow = 1
    )
    private void mahjongcraft$onWorldTimeAdvanced(CallbackInfo ci) {
        AutotestClientTickRate.onWorldTimeAdvanced(this);
    }
}
