package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.DebugIntegratedServerAccess
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.DebugServerTickRateAccess
import net.minecraft.server.MinecraftServer

/** 每毫秒的奈秒數。 */
private const val NANOS_PER_MILLI = 1_000_000L

/** 除錯設定間隔的基準（毫秒），與原版的 50 毫秒相同。 */
private const val BASELINE_MILLIS = 50L

/**
 * 整合伺服器的刻速讀寫，供自動測試的刻速擁有者使用。這個版本沒有原版刻速功能，經除錯模組主迴圈 mixin 的設定間隔寫入，
 * 基準是 50 毫秒；間隔必須是整毫秒。都在伺服器主執行緒上呼叫。
 *
 * @param server 整合伺服器。
 * @return 刻速的讀寫。
 */
internal fun integratedTickRateControl(server: MinecraftServer): AutotestTickRateOwner.Control = object : AutotestTickRateOwner.Control {
    override fun baselineIntervalNanos(): Long = BASELINE_MILLIS * NANOS_PER_MILLI

    override fun write(intervalNanos: Long) {
        require(intervalNanos % NANOS_PER_MILLI == 0L) { "The interval must be whole milliseconds: $intervalNanos" }
        val access = checkNotNull(server as? DebugServerTickRateAccess) { "The server loop mixin is not applied" }
        access.`mahjongcraft$setConfiguredTickInterval`(intervalNanos / NANOS_PER_MILLI)
    }

    override fun ineligibility(): String? = when {
        (server as? DebugIntegratedServerAccess)?.`mahjongcraft$paused`() != false -> "Paused or not an integrated server"
        server.playerCount != 1 -> "Player count is ${server.playerCount}"
        server.isPublished -> "Published to LAN"
        else -> null
    }
}
