package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.ServerWorldFreezeAccess;

/**
 * 伺服器主迴圈的刻間隔與世界凍結，由除錯模組的 mixin 加在伺服器實例上。新的伺服器實例從每刻 50 毫秒、沒有凍結開始。
 * 只在伺服器主執行緒上使用。
 */
public interface DebugServerTickRateAccess {
    /**
     * 凍結或解除凍結世界，從下一刻開始生效，見 {@link ServerWorldFreezeAccess}。不是觀察暫停自己發出的改變會讓自動測試的
     * 刻速租約失效。
     *
     * @param frozen 是否凍結。
     */
    void mahjongcraft$setWorldFrozen(boolean frozen);

    /**
     * 設定的刻間隔。主迴圈在下一輪開頭才取樣。
     *
     * @return 每刻毫秒數。
     */
    long mahjongcraft$getConfiguredTickInterval();

    /**
     * 設定刻間隔，主迴圈在下一輪開頭取樣。
     *
     * @param millis 每刻毫秒數，必須為正。
     */
    void mahjongcraft$setConfiguredTickInterval(long millis);
}
