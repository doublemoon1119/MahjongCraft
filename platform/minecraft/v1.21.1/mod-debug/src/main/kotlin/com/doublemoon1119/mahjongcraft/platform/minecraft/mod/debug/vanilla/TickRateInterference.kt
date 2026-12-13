package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate.TickRateInterferenceCase
import net.minecraft.server.MinecraftServer
import net.minecraft.util.TimeUtil

/** 原版的每秒刻數。 */
private const val VANILLA_TICKS_PER_SECOND = 20L

/** 原版的每刻間隔。 */
internal val baselineTickIntervalNanos: Long = TimeUtil.NANOSECONDS_PER_SECOND / VANILLA_TICKS_PER_SECOND

/**
 * 伺服器目前的每刻間隔。在伺服器主執行緒上呼叫。
 *
 * @param server 伺服器。
 * @return 每刻奈秒數。
 */
internal fun currentTickIntervalNanos(server: MinecraftServer): Long = server.tickRateManager().nanosecondsPerTick()

/**
 * 以原版的入口（與 `/tick rate` 相同）寫入每刻間隔：測試的外部寫入，寫入的值保留。在伺服器主執行緒上呼叫。
 *
 * @param server 伺服器。
 * @param intervalNanos 每刻奈秒數。
 */
internal fun writeTickIntervalExternally(server: MinecraftServer, intervalNanos: Long) {
    server.tickRateManager().setTickRate(TimeUtil.NANOSECONDS_PER_SECOND.toFloat() / intervalNanos)
}

/**
 * 這個版本可以在伺服器主執行緒上造成的刻速干擾：
 *
 * - 凍結：凍結後在同一個工作裡解凍；
 * - 單步要求：沒有凍結時原版拒絕單步，只驗證要求的 hook；
 * - sprint 要求：原版在之後的主迴圈跑一刻 sprint 再自己結束，要另外確認 sprint 分支的 hook。
 *
 * @return 干擾案例。
 */
internal fun serverTickRateInterferences(): List<TickRateInterferenceCase> = listOf(
    TickRateInterferenceCase(name = "freeze", reason = "Freeze change", runsSprintTick = false) { server ->
        server.tickRateManager().setFrozen(true)
        server.tickRateManager().setFrozen(false)
    },
    TickRateInterferenceCase(name = "step request", reason = "Step", runsSprintTick = false) { server -> server.tickRateManager().stepGameIfPaused(1) },
    TickRateInterferenceCase(name = "sprint request", reason = "Sprint request", runsSprintTick = true) { server -> server.tickRateManager().requestGameToSprint(1) },
)
