package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.mixin;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.ServerLoopSampleListener;
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate.AutotestTickRateOwners;
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.DebugServerLoopSampleAccess;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerTickRateManager;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 伺服器主迴圈每一輪開頭的通知，供自動測試記錄加速時實際抵達的快刻。不改變原版的排程。
 *
 * - 一般（非 sprint）的一輪讀取每刻間隔、排下一刻之前通知 {@link ServerLoopSampleListener}；排程的間隔就是讀到的值。
 * - 這一輪抵達的期限是上一個通知的那一輪排的；兩次通知之間伺服器多跑了別的刻（原版 sprint 的一輪不讀這個間隔）時不知道間隔。
 *   以伺服器的刻數判斷：每執行一刻加一，相鄰兩次通知只差一刻時才相連。
 * - 凍結狀態在通知時讀取，包括單步。
 * - 走 sprint 分支的一輪通知 {@link AutotestTickRateOwners}。
 */
@Mixin(MinecraftServer.class)
public abstract class MinecraftServerTickSampleMixin implements DebugServerLoopSampleAccess {
    /** 已執行的刻數。 */
    @Shadow
    private int tickCount;

    @Shadow
    public abstract ServerTickRateManager tickRateManager();

    /** 上一次通知時讀到的間隔；還沒有通知過時為 null。 */
    @Unique
    private @Nullable Long mahjongcraft$previousTickInterval;

    /** 上一次通知時的刻數。 */
    @Unique
    private int mahjongcraft$previousTickCount;

    /** 接收主迴圈通知的對象。 */
    @Unique
    private @Nullable ServerLoopSampleListener mahjongcraft$loopSampleListener;

    @Override
    public void mahjongcraft$setLoopSampleListener(@Nullable ServerLoopSampleListener listener) {
        mahjongcraft$loopSampleListener = listener;
        // 新的對象從不知道抵達間隔的一輪開始。
        mahjongcraft$previousTickInterval = null;
    }

    /** 一般的一輪讀到每刻間隔後通知，回傳原本的值。 */
    @ModifyExpressionValue(
        method = "runServer()V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/server/ServerTickRateManager;nanosecondsPerTick()J"),
        require = 1,
        allow = 1
    )
    private long mahjongcraft$sampleTickInterval(long interval) {
        Long previous = mahjongcraft$previousTickInterval;
        Long arrival = previous != null && tickCount == mahjongcraft$previousTickCount + 1 ? previous : null;
        mahjongcraft$previousTickInterval = interval;
        mahjongcraft$previousTickCount = tickCount;
        ServerLoopSampleListener listener = mahjongcraft$loopSampleListener;
        if (listener != null) listener.onLoopSample(arrival, interval, tickRateManager().isFrozen());
        return interval;
    }

    /** 這一輪走 sprint 分支時通知自動測試的刻速擁有者，回傳原本的值。 */
    @ModifyExpressionValue(
        method = "runServer()V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/server/ServerTickRateManager;checkShouldSprintThisTick()Z"),
        require = 1,
        allow = 1
    )
    private boolean mahjongcraft$observeSprint(boolean sprint) {
        if (sprint) AutotestTickRateOwners.onSprintTick((MinecraftServer) (Object) this);
        return sprint;
    }
}
