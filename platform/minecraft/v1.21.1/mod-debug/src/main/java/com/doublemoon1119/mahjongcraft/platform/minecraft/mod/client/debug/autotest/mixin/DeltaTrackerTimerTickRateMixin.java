package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.mixin;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate.AutotestClientTickRate;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import it.unimi.dsi.fastutil.floats.FloatUnaryOperator;
import net.minecraft.client.DeltaTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 計時器的刻速 hook（見 {@link AutotestClientTickRate}）：每幀開始、遊戲時間換算用的每刻毫秒、這一幀要求的刻數。
 * 換算在計時器自己的提供者呼叫處決定，所以知道是哪一個計時器。
 */
@Mixin(DeltaTracker.Timer.class)
public abstract class DeltaTrackerTimerTickRateMixin {
    /** 每幀開始。 */
    @Inject(method = "advanceTime(JZ)I", at = @At("HEAD"), require = 1, allow = 1)
    private void mahjongcraft$onAdvance(long time, boolean advanceGameTime, CallbackInfoReturnable<Integer> cir) {
        AutotestClientTickRate.onAdvance(this, advanceGameTime);
    }

    /** 遊戲時間換算用的每刻毫秒。 */
    @WrapOperation(
        method = "advanceGameTime(J)I",
        at = @At(value = "INVOKE", target = "Lit/unimi/dsi/fastutil/floats/FloatUnaryOperator;apply(F)F"),
        require = 1,
        allow = 1
    )
    private float mahjongcraft$conversionMillis(FloatUnaryOperator provider, float defaultMillis, Operation<Float> original) {
        return AutotestClientTickRate.conversionMillis(this, original.call(provider, defaultMillis), true);
    }

    /** 這一幀要求的刻數。 */
    @ModifyReturnValue(method = "advanceGameTime(J)I", at = @At("RETURN"), require = 1, allow = 1)
    private int mahjongcraft$onRequested(int requested) {
        AutotestClientTickRate.onRequested(this, requested);
        return requested;
    }
}
