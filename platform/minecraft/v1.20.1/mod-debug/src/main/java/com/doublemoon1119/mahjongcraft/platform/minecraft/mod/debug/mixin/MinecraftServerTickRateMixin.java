package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.mixin;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.ServerLoopSampleListener;
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate.AutotestObservationPauses;
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate.AutotestTickRateOwners;
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.DebugServerLoopSampleAccess;
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.DebugServerTickRateAccess;
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.ServerTickIntervals;
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.ServerWorldFreezeAccess;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.function.BooleanSupplier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 讓伺服器主迴圈的刻間隔可以調整、世界可以凍結，供自動測試加速牌局與觀察暫停。
 *
 * - 主迴圈每一輪讀「現在」之後立即取樣設定的間隔，見 {@link ServerTickIntervals#nextTickTimeAfterSample}。
 * - 主迴圈裡的四個 50 毫秒（落後刻數、跳過逾期的排程、排下一刻、延後工作的期限）都換成這一輪取樣的間隔。
 * - 沒有設定時間隔維持 50 毫秒，與原版相同。設定提交之後通知 {@link AutotestTickRateOwners}。
 * - 取樣後通知 {@link ServerLoopSampleListener}：這一輪抵達的期限是上一輪以它取樣的間隔排的；第一輪的期限是迴圈之前設的，不知道間隔。
 * - 凍結（見 {@link ServerWorldFreezeAccess}）：每一刻模擬世界之前決定這一刻是否模擬；不模擬時每個世界改走凍結的一刻
 *   （見 {@link #mahjongcraft$tickLevel}），函式、連線、玩家清單與排入的工作照常。這個版本的原版沒有凍結，只有 {@link DebugServerTickRateAccess} 會改變它。
 */
@Mixin(MinecraftServer.class)
public abstract class MinecraftServerTickRateMixin implements DebugServerTickRateAccess, DebugServerLoopSampleAccess, ServerWorldFreezeAccess {
    /** 排定的下一刻時間。 */
    @Shadow
    private long nextTickTime;

    /** 每毫秒的奈秒數。 */
    @Unique
    private static final long NANOS_PER_MILLI = 1_000_000L;

    /** 設定的間隔。 */
    @Unique
    private long mahjongcraft$configuredTickInterval = ServerTickIntervals.NORMAL_MILLIS;

    /** 這一輪取樣的間隔。 */
    @Unique
    private long mahjongcraft$loopTickInterval = ServerTickIntervals.NORMAL_MILLIS;

    /** 是否已有一輪取樣過。 */
    @Unique
    private boolean mahjongcraft$sampledTickInterval;

    /** 世界是否凍結。 */
    @Unique
    private boolean mahjongcraft$worldFrozen;

    /** 最近一刻是否模擬了世界。 */
    @Unique
    private boolean mahjongcraft$worldRanThisTick = true;

    /** 接收主迴圈通知的對象。 */
    @Unique
    private @Nullable ServerLoopSampleListener mahjongcraft$loopSampleListener;

    @Override
    public void mahjongcraft$setLoopSampleListener(@Nullable ServerLoopSampleListener listener) {
        mahjongcraft$loopSampleListener = listener;
        // 新的對象從不知道抵達間隔的一輪開始。
        mahjongcraft$sampledTickInterval = false;
    }

    @Override
    public boolean mahjongcraft$worldFrozen() {
        return mahjongcraft$worldFrozen;
    }

    @Override
    public boolean mahjongcraft$worldRanThisTick() {
        return mahjongcraft$worldRanThisTick;
    }

    @Override
    public void mahjongcraft$setWorldFrozen(boolean frozen) {
        MinecraftServer server = (MinecraftServer) (Object) this;
        if (!AutotestObservationPauses.isOwnChange(server)) AutotestTickRateOwners.poison(server, "Freeze change");
        mahjongcraft$worldFrozen = frozen;
    }

    @Override
    public long mahjongcraft$getConfiguredTickInterval() {
        return mahjongcraft$configuredTickInterval;
    }

    @Override
    public void mahjongcraft$setConfiguredTickInterval(long millis) {
        if (millis <= 0L) throw new IllegalArgumentException("The tick interval must be positive: " + millis);
        mahjongcraft$configuredTickInterval = millis;
        // 提交之後通知自動測試的刻速擁有者；同值也算一次。
        AutotestTickRateOwners.onCommittedWrite((MinecraftServer) (Object) this);
    }

    /** 主迴圈一輪開頭讀到「現在」之後取樣間隔，回傳原本的「現在」。 */
    @ModifyExpressionValue(
        method = "runServer()V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/Util;getMillis()J", ordinal = 1),
        require = 1,
        allow = 1
    )
    private long mahjongcraft$sampleTickInterval(long now) {
        long interval = mahjongcraft$configuredTickInterval;
        long previous = mahjongcraft$loopTickInterval;
        nextTickTime = ServerTickIntervals.nextTickTimeAfterSample(previous, interval, nextTickTime, now);
        mahjongcraft$loopTickInterval = interval;
        Long arrival = mahjongcraft$sampledTickInterval ? previous * NANOS_PER_MILLI : null;
        mahjongcraft$sampledTickInterval = true;
        ServerLoopSampleListener listener = mahjongcraft$loopSampleListener;
        if (listener != null) listener.onLoopSample(arrival, interval * NANOS_PER_MILLI, mahjongcraft$worldFrozen);
        return now;
    }

    /** 主迴圈裡的 50 毫秒改用這一輪取樣的間隔。 */
    @ModifyConstant(method = "runServer()V", constant = @Constant(longValue = 50L), require = 4, allow = 4)
    private long mahjongcraft$tickInterval(long original) {
        return mahjongcraft$loopTickInterval;
    }

    /** 這一刻模擬世界之前，決定這一刻是否模擬。 */
    @Inject(method = "tickChildren(Ljava/util/function/BooleanSupplier;)V", at = @At("HEAD"), require = 1, allow = 1)
    private void mahjongcraft$decideWorldSimulation(BooleanSupplier hasTimeLeft, CallbackInfo ci) {
        mahjongcraft$worldRanThisTick = !mahjongcraft$worldFrozen;
    }

    /**
     * 世界的一刻。不模擬的一刻改成凍結的一刻：區塊照常（載入、方塊變化與實體追蹤的同步，見 {@link ServerChunkCacheFreezeMixin}），
     * 實體管理照常（載入、卸載與追蹤狀態），不推進時間、天氣、方塊與流體的排程刻、襲擊、方塊事件、實體與方塊實體，和原版 1.21
     * 之後的凍結一樣。
     */
    @WrapOperation(
        method = "tickChildren(Ljava/util/function/BooleanSupplier;)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;tick(Ljava/util/function/BooleanSupplier;)V"),
        require = 1,
        allow = 1
    )
    private void mahjongcraft$tickLevel(ServerLevel level, BooleanSupplier hasTimeLeft, Operation<Void> original) {
        if (mahjongcraft$worldRanThisTick) {
            original.call(level, hasTimeLeft);
            return;
        }
        level.getChunkSource().tick(hasTimeLeft, true);
        ((ServerLevelEntityManagerAccessor) level).mahjongcraft$entityManager().tick();
    }
}
