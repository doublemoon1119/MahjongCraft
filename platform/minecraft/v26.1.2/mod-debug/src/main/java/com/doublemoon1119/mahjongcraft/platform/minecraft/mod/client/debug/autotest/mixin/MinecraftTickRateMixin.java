package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.mixin;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate.AutotestClientTickRate;
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.DebugClientTickAccess;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 用戶端的刻速 hook（見 {@link AutotestClientTickRate}）：
 *
 * - {@code getTickTargetMillis} 開頭算出原版會不會走到 {@code Math.max}，{@code Math.max} 記下真的走到；
 * - 刻迴圈的上限判斷（每圈重算）交給租約決定是否截掉；
 * - 每次呼叫 {@code tick()} 之前通知。
 */
@Mixin(Minecraft.class)
public abstract class MinecraftTickRateMixin implements DebugClientTickAccess {
    /** 即時計時器。 */
    @Shadow
    @Final
    private DeltaTracker.Timer deltaTracker;

    /** 用戶端世界。 */
    @Shadow
    public @Nullable ClientLevel level;

    /** 原版的每刻毫秒換算。 */
    @Shadow
    private float getTickTargetMillis(float defaultMillis) {
        throw new AssertionError();
    }

    @Override
    public Object mahjongcraft$timer() {
        return deltaTracker;
    }

    @Override
    public float mahjongcraft$tickTargetMillis(float defaultMillis) {
        return getTickTargetMillis(defaultMillis);
    }

    /** 原版會不會走到 {@code Math.max}。 */
    @Inject(method = "getTickTargetMillis(F)F", at = @At("HEAD"), require = 1, allow = 1)
    private void mahjongcraft$onTickTargetEntry(float defaultMillis, CallbackInfoReturnable<Float> cir) {
        AutotestClientTickRate.onTickTargetEntry(level != null && level.tickRateManager().runsNormally());
    }

    /** 走到 {@code Math.max}。 */
    @WrapOperation(method = "getTickTargetMillis(F)F", at = @At(value = "INVOKE", target = "Ljava/lang/Math;max(FF)F"), require = 1, allow = 1)
    private float mahjongcraft$onBranchReached(float defaultMillis, float rateMillis, Operation<Float> original) {
        AutotestClientTickRate.onBranchReached();
        return original.call(defaultMillis, rateMillis);
    }

    /** 刻迴圈的上限。 */
    @WrapOperation(method = "runTick(Z)V", at = @At(value = "INVOKE", target = "Ljava/lang/Math;min(II)I"), require = 1, allow = 1)
    private int mahjongcraft$tickLoopBound(int cap, int requested, Operation<Integer> original) {
        return AutotestClientTickRate.tickLoopBound(original.call(cap, requested));
    }

    /** 呼叫 {@code tick()} 之前。 */
    @Inject(method = "runTick(Z)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;tick()V"), require = 1, allow = 1)
    private void mahjongcraft$beforeClientTick(boolean renderLevel, CallbackInfo ci) {
        AutotestClientTickRate.beforeClientTick();
    }
}
