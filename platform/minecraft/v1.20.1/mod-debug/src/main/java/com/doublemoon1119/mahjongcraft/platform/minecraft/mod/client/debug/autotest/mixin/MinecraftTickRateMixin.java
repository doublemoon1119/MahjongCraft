package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.mixin;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate.AutotestClientTickRate;
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.DebugClientTickAccess;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Timer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 用戶端的刻速 hook（見 {@link AutotestClientTickRate}）：刻迴圈的上限判斷（每圈重算）交給租約決定是否截掉；每次呼叫
 * {@code tick()} 之前通知。
 */
@Mixin(Minecraft.class)
public abstract class MinecraftTickRateMixin implements DebugClientTickAccess {
    /** 即時計時器。 */
    @Shadow
    @Final
    private Timer timer;

    @Override
    public Object mahjongcraft$timer() {
        return timer;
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
