package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla;

/**
 * 伺服器主迴圈的刻間隔，由除錯模組的 mixin 加在伺服器實例上。新的伺服器實例從每刻 50 毫秒開始。只在伺服器主執行緒上使用。
 */
public interface DebugServerTickRateAccess {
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
