package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla;

/**
 * 伺服器的世界凍結狀態。這個版本的原版沒有凍結，由除錯模組加在伺服器實例上；沒有實作的伺服器世界從不凍結。
 *
 * - 凍結時伺服器每一刻照常結束，但不模擬世界：世界時間、實體與方塊都停住，連線與排入的工作照常處理。
 * - 一刻是否模擬世界在這一刻模擬世界之前決定，同一刻之內改變凍結，到下一刻才影響。
 * - 只在伺服器主執行緒上使用。
 */
public interface ServerWorldFreezeAccess {
    /**
     * 世界是否凍結。
     *
     * @return 凍結時為 true。
     */
    boolean mahjongcraft$worldFrozen();

    /**
     * 最近一刻是否模擬了世界。還沒有任何一刻時為 true。
     *
     * @return 有模擬時為 true。
     */
    boolean mahjongcraft$worldRanThisTick();
}
