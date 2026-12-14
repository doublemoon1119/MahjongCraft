package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.mixin;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate.AutotestClientTickRate;
import java.util.function.BooleanSupplier;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 用戶端世界的刻速 hook（見 {@link AutotestClientTickRate}）：每一刻（這個版本每一刻都推進時間），以及時間真的推進了。 */
@Mixin(ClientLevel.class)
public abstract class ClientLevelTickRateMixin {
    /** 每一刻開始。 */
    @Inject(method = "tick(Ljava/util/function/BooleanSupplier;)V", at = @At("HEAD"), require = 1, allow = 1)
    private void mahjongcraft$onLevelTick(BooleanSupplier hasTimeLeft, CallbackInfo ci) {
        AutotestClientTickRate.onLevelTick(this, true);
    }

    /** 時間推進了一刻。 */
    @Inject(
        method = "tickTime()V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;setGameTime(J)V", shift = At.Shift.AFTER),
        require = 1,
        allow = 1
    )
    private void mahjongcraft$onWorldTimeAdvanced(CallbackInfo ci) {
        AutotestClientTickRate.onWorldTimeAdvanced(this);
    }
}
