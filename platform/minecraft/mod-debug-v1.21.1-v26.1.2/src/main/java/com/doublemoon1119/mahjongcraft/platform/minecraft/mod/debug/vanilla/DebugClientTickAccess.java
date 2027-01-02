package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla;

/** 除錯模組的 mixin 加在用戶端上的計時器存取。 */
public interface DebugClientTickAccess {
    /** @return 用戶端的即時計時器。 */
    Object mahjongcraft$timer();

    /**
     * 呼叫原版的每刻毫秒換算（`getTickTargetMillis`），供探測計時器使用。
     *
     * @param defaultMillis 預設的每刻毫秒。
     * @return 原版換算的結果（經過除錯 hook）。
     */
    float mahjongcraft$tickTargetMillis(float defaultMillis);
}
