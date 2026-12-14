package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest

/**
 * 伺服器主迴圈每一輪開頭、排下一刻之前的通知，由除錯模組的主迴圈 mixin 在伺服器主執行緒上呼叫。
 *
 * 主迴圈每一輪排好下一刻的期限，下一輪開始時那個期限抵達、執行一刻。這一輪的通知同時描述：
 * - 這一輪要執行的刻抵達的期限，是以哪個間隔排的；
 * - 這一輪排下一刻用的間隔。
 */
fun interface ServerLoopSampleListener {
    /**
     * 主迴圈的一輪開始。
     *
     * @param arrivalIntervalNanos 排定這一輪抵達的期限所用的間隔（奈秒）。不知道時為 null，例如第一輪，或上一輪之後有一刻沒有經過
     *   這個通知（例如原版 sprint）。
     * @param scheduledIntervalNanos 這一輪排下一刻用的間隔（奈秒）。
     * @param frozen 世界是否凍結（包括單步）。沒有凍結功能的版本一律為 `false`。
     */
    fun onLoopSample(arrivalIntervalNanos: Long?, scheduledIntervalNanos: Long, frozen: Boolean)
}
