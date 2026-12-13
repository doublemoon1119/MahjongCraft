package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.mixin;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate.AutotestTickRateOwners;
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.DebugServerTickRateManagerAccess;
import net.minecraft.world.TickRateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 伺服器刻速的寫入提交之後通知自動測試的刻速擁有者。提交點是原版寫入每刻奈秒數的那一刻，在之後的回呼與同步封包之前；
 * 同值的寫入也算一次。只處理伺服器的管理器。
 */
@Mixin(TickRateManager.class)
public abstract class TickRateManagerWriteMixin {
    /** JVM 的 putfield 指令碼；編譯路徑上沒有 ASM 的常數類別。 */
    private static final int PUTFIELD = 181;

    /** 寫入每刻奈秒數之後。 */
    @Inject(
        method = "setTickRate(F)V",
        at = @At(value = "FIELD", target = "Lnet/minecraft/world/TickRateManager;nanosecondsPerTick:J", opcode = PUTFIELD, shift = At.Shift.AFTER),
        require = 1,
        allow = 1
    )
    private void mahjongcraft$afterCommittedWrite(float tickRate, CallbackInfo ci) {
        if ((Object) this instanceof DebugServerTickRateManagerAccess access) AutotestTickRateOwners.onCommittedWrite(access.mahjongcraft$server());
    }
}
