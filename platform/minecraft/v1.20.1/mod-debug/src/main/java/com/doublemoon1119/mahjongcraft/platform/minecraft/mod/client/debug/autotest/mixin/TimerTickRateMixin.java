package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.mixin;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate.AutotestClientTickRate;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.Timer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 計時器的刻速 hook（見 {@link AutotestClientTickRate}）：每幀開始、換算讀到的每刻毫秒、這一幀要求的刻數。這個版本每幀都換算。
 */
@Mixin(Timer.class)
public abstract class TimerTickRateMixin {
    /** JVM 的 getfield 指令碼；編譯路徑上沒有 ASM 的常數類別。 */
    private static final int GETFIELD = 180;

    /** 每幀開始。 */
    @Inject(method = "advanceTime(J)I", at = @At("HEAD"), require = 1, allow = 1)
    private void mahjongcraft$onAdvance(long time, CallbackInfoReturnable<Integer> cir) {
        AutotestClientTickRate.onAdvance(this, true);
    }

    /** 換算讀到的每刻毫秒。 */
    @ModifyExpressionValue(
        method = "advanceTime(J)I",
        at = @At(value = "FIELD", target = "Lnet/minecraft/client/Timer;msPerTick:F", opcode = GETFIELD),
        require = 1,
        allow = 1
    )
    private float mahjongcraft$conversionMillis(float msPerTick) {
        return AutotestClientTickRate.conversionMillis(this, msPerTick, false);
    }

    /** 這一幀要求的刻數。 */
    @ModifyReturnValue(method = "advanceTime(J)I", at = @At("RETURN"), require = 1, allow = 1)
    private int mahjongcraft$onRequested(int requested) {
        AutotestClientTickRate.onRequested(this, requested);
        return requested;
    }
}
