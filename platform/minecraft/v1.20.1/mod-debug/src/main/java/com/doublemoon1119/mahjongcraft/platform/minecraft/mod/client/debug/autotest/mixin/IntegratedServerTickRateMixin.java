package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.mixin;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate.AutotestTickRateOwners;
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.DebugIntegratedServerAccess;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.util.function.BooleanSupplier;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.GameType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 整合伺服器上讓自動測試的刻速租約失效的事件：
 *
 * - 區網開放：開始監聽之前記下「進行中」並讓租約失效；成功、失敗或丟例外都在最後清掉「進行中」。
 * - 暫停：每一輪走暫停分支時讓租約失效。
 */
@Mixin(IntegratedServer.class)
public abstract class IntegratedServerTickRateMixin implements DebugIntegratedServerAccess {
    /** 是否暫停。 */
    @Shadow
    private boolean paused;

    @Override
    public boolean mahjongcraft$paused() {
        return paused;
    }

    /** 區網開放的整段。 */
    @WrapMethod(method = "publishServer(Lnet/minecraft/world/level/GameType;ZI)Z", require = 1, allow = 1)
    private boolean mahjongcraft$trackLanAttempt(GameType gameMode, boolean cheats, int port, Operation<Boolean> original) {
        MinecraftServer server = (MinecraftServer) (Object) this;
        AutotestTickRateOwners.lanAttemptStarted(server);
        try {
            return original.call(gameMode, cheats, port);
        } finally {
            AutotestTickRateOwners.lanAttemptFinished(server);
        }
    }

    /** 走暫停分支的一輪。 */
    @Inject(
        method = "tickServer(Ljava/util/function/BooleanSupplier;)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/server/IntegratedServer;tickPaused()V"),
        require = 1,
        allow = 1
    )
    private void mahjongcraft$onPausedTick(BooleanSupplier hasTimeLeft, CallbackInfo ci) {
        AutotestTickRateOwners.poison((MinecraftServer) (Object) this, "Paused");
    }
}
