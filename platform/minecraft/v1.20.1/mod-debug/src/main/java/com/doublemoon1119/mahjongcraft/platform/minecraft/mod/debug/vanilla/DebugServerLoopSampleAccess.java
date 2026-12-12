package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.ServerLoopSampleListener;
import org.jetbrains.annotations.Nullable;

/** 伺服器主迴圈每一輪開頭的通知，由除錯模組的 mixin 加在伺服器實例上。只在伺服器主執行緒上使用。 */
public interface DebugServerLoopSampleAccess {
    /**
     * 設定接收主迴圈通知的對象，取代之前的對象。
     *
     * @param listener 接收通知的對象；null 時不再通知。
     */
    void mahjongcraft$setLoopSampleListener(@Nullable ServerLoopSampleListener listener);
}
