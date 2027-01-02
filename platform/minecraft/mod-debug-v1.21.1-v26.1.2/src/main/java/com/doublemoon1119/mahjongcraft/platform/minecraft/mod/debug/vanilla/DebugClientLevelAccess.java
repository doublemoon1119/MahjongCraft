package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla;

/** 自動測試讀用戶端世界的方塊預測序號，由用戶端世界的 mixin 實作。 */
public interface DebugClientLevelAccess {
    /** @return 目前的方塊預測序號（最近一次預測用的序號）。 */
    int mahjongcraft$predictionSequence();
}
