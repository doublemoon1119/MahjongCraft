package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.mixin;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate.AutotestClientFreezes;
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate.AutotestClientTickRate;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.function.BooleanSupplier;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 用戶端世界的刻速 hook（見 {@link AutotestClientTickRate}）與凍結（見 {@link AutotestClientFreezes}）。
 *
 * - 每一刻開始時通知這一刻會不會推進時間：沒有凍結時每一刻都推進。
 * - 時間真的推進了一刻時通知。
 * - 凍結時不推進時間，不讓停住的實體執行這一刻，和原版凍結一樣。
 */
@Mixin(ClientLevel.class)
public abstract class ClientLevelTickRateMixin {
    /** 每一刻開始。 */
    @Inject(method = "tick(Ljava/util/function/BooleanSupplier;)V", at = @At("HEAD"), require = 1, allow = 1)
    private void mahjongcraft$onLevelTick(BooleanSupplier hasTimeLeft, CallbackInfo ci) {
        AutotestClientTickRate.onLevelTick(this, !AutotestClientFreezes.levelFrozen());
    }

    /** 推進時間；凍結時略過。 */
    @WrapOperation(
        method = "tick(Ljava/util/function/BooleanSupplier;)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;tickTime()V"),
        require = 1,
        allow = 1
    )
    private void mahjongcraft$tickTime(ClientLevel level, Operation<Void> original) {
        if (!AutotestClientFreezes.levelFrozen()) original.call(level);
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

    /** 停住的實體不執行這一刻。 */
    @Inject(method = "tickNonPassenger(Lnet/minecraft/world/entity/Entity;)V", at = @At("HEAD"), cancellable = true, require = 1, allow = 1)
    private void mahjongcraft$skipFrozenEntity(Entity entity, CallbackInfo ci) {
        if (AutotestClientFreezes.entityFrozen(entity)) ci.cancel();
    }
}
