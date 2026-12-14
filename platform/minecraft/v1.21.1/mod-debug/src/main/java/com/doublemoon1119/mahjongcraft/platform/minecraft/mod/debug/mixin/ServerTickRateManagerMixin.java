package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.mixin;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate.AutotestObservationPauses;
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate.AutotestTickRateOwners;
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.DebugServerTickRateManagerAccess;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerTickRateManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 凍結、單步與 sprint 的要求一出現就讓自動測試的刻速租約失效；自動測試觀察暫停自己的凍結與解除除外。 */
@Mixin(ServerTickRateManager.class)
public abstract class ServerTickRateManagerMixin implements DebugServerTickRateManagerAccess {
    /** 所屬的伺服器。 */
    @Shadow
    @Final
    private MinecraftServer server;

    @Override
    public MinecraftServer mahjongcraft$server() {
        return server;
    }

    /** 凍結或解除凍結。 */
    @Inject(method = "setFrozen(Z)V", at = @At("HEAD"), require = 1, allow = 1)
    private void mahjongcraft$onSetFrozen(boolean frozen, CallbackInfo ci) {
        if (!AutotestObservationPauses.isOwnChange(server)) AutotestTickRateOwners.poison(server, "Freeze change");
    }

    /** 單步。 */
    @Inject(method = "stepGameIfPaused(I)Z", at = @At("HEAD"), require = 1, allow = 1)
    private void mahjongcraft$onStep(int ticks, CallbackInfoReturnable<Boolean> cir) {
        AutotestTickRateOwners.poison(server, "Step");
    }

    /** sprint 要求。 */
    @Inject(method = "requestGameToSprint(I)Z", at = @At("HEAD"), require = 1, allow = 1)
    private void mahjongcraft$onSprintRequest(int ticks, CallbackInfoReturnable<Boolean> cir) {
        AutotestTickRateOwners.poison(server, "Sprint request");
    }
}
