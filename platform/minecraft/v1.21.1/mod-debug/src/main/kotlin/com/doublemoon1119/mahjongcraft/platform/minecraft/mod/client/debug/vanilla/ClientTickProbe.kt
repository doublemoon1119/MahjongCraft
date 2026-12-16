package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate.AutotestClientTickRate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.DebugClientTickAccess
import net.minecraft.client.DeltaTracker
import net.minecraft.client.Minecraft
import net.minecraft.world.level.Level

/** 原版的每秒刻數。 */
private const val VANILLA_TICKS_PER_SECOND = 20f

/**
 * 用戶端的即時計時器。
 *
 * @param client 用戶端。
 * @return 計時器實例。
 */
internal fun liveClientTimer(client: Minecraft): Any = checkNotNull(client as? DebugClientTickAccess) { "The client tick mixin is not applied" }.`mahjongcraft$timer`()

/**
 * 以一個全新的計時器（起始時間 0、餘數 0）經過固定毫秒，走真的換算，回傳要求的刻數。這個版本走遊戲時間的分支，提供者是原版的
 * `getTickTargetMillis`（經過除錯 hook）。需要在用戶端執行緒、有世界時呼叫。
 *
 * @param client 用戶端。
 * @param elapsedMillis 經過的毫秒。
 * @param millis 套用的每刻毫秒；為 null 時走原版。
 * @return 要求的刻數與實際用的每刻毫秒。
 */
internal fun probeRequestedTicks(client: Minecraft, elapsedMillis: Long, millis: Float?): Pair<Int, Float?> {
    val access = checkNotNull(client as? DebugClientTickAccess) { "The client tick mixin is not applied" }
    val timer = DeltaTracker.Timer(VANILLA_TICKS_PER_SECOND, 0L) { access.`mahjongcraft$tickTargetMillis`(it) }
    return AutotestClientTickRate.probe(timer, millis) { timer.advanceTime(elapsedMillis, true) }
}

/**
 * 用戶端世界目前是否凍結（世界時間與實體都不推進）。需要在用戶端執行緒上呼叫。
 *
 * @param level 用戶端世界。
 * @return 凍結時為 true；沒有凍結的版本一律為 false。
 */
internal fun clientWorldFrozen(level: Level): Boolean = level.tickRateManager().isFrozen
