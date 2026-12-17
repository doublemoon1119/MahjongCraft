package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate.AutotestClientFreezes
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate.AutotestClientTickRate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.DebugClientTickAccess
import net.minecraft.client.Minecraft
import net.minecraft.client.Timer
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
 * 以一個全新的計時器（起始時間 0、餘數 0）經過固定毫秒，走真的換算，回傳要求的刻數。這個版本的計時器每幀都讀自己的每刻毫秒。
 * 需要在用戶端執行緒上呼叫。
 *
 * @param client 用戶端（這個版本不需要，與其他版本的介面一致）。
 * @param elapsedMillis 經過的毫秒。
 * @param millis 套用的每刻毫秒；為 null 時走原版。
 * @return 要求的刻數與實際用的每刻毫秒。
 */
@Suppress("UNUSED_PARAMETER")
internal fun probeRequestedTicks(client: Minecraft, elapsedMillis: Long, millis: Float?): Pair<Int, Float?> {
    val timer = Timer(VANILLA_TICKS_PER_SECOND, 0L)
    return AutotestClientTickRate.probe(timer, millis) { timer.advanceTime(elapsedMillis) }
}

/**
 * 用戶端世界目前是否凍結（世界時間與實體都不推進）。這個版本的原版沒有凍結，依伺服器的凍結通知判斷，見
 * [AutotestClientFreezes]。需要在用戶端執行緒上呼叫。
 *
 * @param level 用戶端世界。
 * @return 是目前的世界而且凍結時為 true。
 */
internal fun clientWorldFrozen(level: Level): Boolean = level === Minecraft.getInstance().level && AutotestClientFreezes.levelFrozen()
