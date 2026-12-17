package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.DebugServerTickRateAccess
import net.minecraft.server.MinecraftServer

/** 原版的每刻毫秒。 */
private const val VANILLA_TICK_MILLIS = 50L

/** 每毫秒的奈秒數。 */
private const val NANOS_PER_MILLI = 1_000_000L

/** 原版的每刻間隔。 */
internal val baselineTickIntervalNanos: Long = VANILLA_TICK_MILLIS * NANOS_PER_MILLI

/**
 * 伺服器目前的每刻間隔。在伺服器主執行緒上呼叫。
 *
 * @param server 伺服器。
 * @return 每刻奈秒數。
 */
internal fun currentTickIntervalNanos(server: MinecraftServer): Long = (server as DebugServerTickRateAccess).`mahjongcraft$getConfiguredTickInterval`() * NANOS_PER_MILLI

/**
 * 以本專案的設定間隔入口寫入每刻間隔：測試的外部寫入，寫入的值保留。在伺服器主執行緒上呼叫。
 *
 * @param server 伺服器。
 * @param intervalNanos 每刻奈秒數，必須是整數毫秒。
 */
internal fun writeTickIntervalExternally(server: MinecraftServer, intervalNanos: Long) {
    require(intervalNanos % NANOS_PER_MILLI == 0L) { "This version takes whole milliseconds: $intervalNanos" }
    (server as DebugServerTickRateAccess).`mahjongcraft$setConfiguredTickInterval`(intervalNanos / NANOS_PER_MILLI)
}

/**
 * 這個版本可以在伺服器主執行緒上造成的刻速干擾：凍結（除錯模組加上的凍結，見 [DebugServerTickRateAccess]）後在同一個工作裡
 * 解凍。這個版本沒有單步與 sprint。
 *
 * @return 干擾案例。
 */
internal fun serverTickRateInterferences(): List<TickRateInterferenceCase> {
    val freeze = TickRateInterferenceCase(name = "freeze", reason = "Freeze change", runsSprintTick = false) { server ->
        val access = server as DebugServerTickRateAccess
        access.`mahjongcraft$setWorldFrozen`(true)
        access.`mahjongcraft$setWorldFrozen`(false)
    }
    return listOf(freeze)
}
