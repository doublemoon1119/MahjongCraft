package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.DebugIntegratedServerAccess
import net.minecraft.server.MinecraftServer
import net.minecraft.util.TimeUtil

/** 原版的每秒刻數。 */
private const val VANILLA_TICKS_PER_SECOND = 20L

/**
 * 整合伺服器的刻速讀寫，供自動測試的刻速擁有者使用。這個版本經原版刻速管理器寫入（與 `/tick rate` 相同），基準是每秒 20 刻。
 * 都在伺服器主執行緒上呼叫。
 *
 * @param server 整合伺服器。
 * @return 刻速的讀寫。
 */
internal fun integratedTickRateControl(server: MinecraftServer): AutotestTickRateOwner.Control = object : AutotestTickRateOwner.Control {
    override fun baselineIntervalNanos(): Long = TimeUtil.NANOSECONDS_PER_SECOND / VANILLA_TICKS_PER_SECOND

    override fun write(intervalNanos: Long) {
        server.tickRateManager().setTickRate(TimeUtil.NANOSECONDS_PER_SECOND.toFloat() / intervalNanos)
    }

    override fun ineligibility(): String? {
        val manager = server.tickRateManager()
        return when {
            manager.isFrozen -> "Frozen"
            manager.isSprinting -> "Sprinting"
            manager.isSteppingForward -> "Stepping"
            (server as? DebugIntegratedServerAccess)?.`mahjongcraft$paused`() != false -> "Paused or not an integrated server"
            server.playerCount != 1 -> "Player count is ${server.playerCount}"
            server.isPublished -> "Published to LAN"
            else -> null
        }
    }
}
