package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla

import net.minecraft.server.MinecraftServer

/**
 * 剛結束的伺服器 tick 是否有模擬世界。這個版本沒有原版的凍結與單步；伺服器有 [ServerWorldFreezeAccess] 時依它，否則每個
 * tick 都模擬世界。
 *
 * @param server 目前伺服器。
 * @return 有模擬時為 `true`。
 */
fun worldRanThisTick(server: MinecraftServer): Boolean = (server as? ServerWorldFreezeAccess)?.`mahjongcraft$worldRanThisTick`() ?: true

/**
 * 即將開始的伺服器 tick 是否會模擬世界。這個版本沒有單步，世界凍結時不模擬，見 [worldFrozen]。
 *
 * @param server 目前伺服器。
 * @return 會模擬時為 `true`。
 */
fun worldSimulatesThisTick(server: MinecraftServer): Boolean = !worldFrozen(server)

/**
 * 世界照常模擬時，每一秒實際時間經過幾秒的遊戲時間。這個版本的刻速固定。
 *
 * @param server 目前伺服器。
 * @return 一律為 1。
 */
@Suppress("UnusedParameter", "FunctionOnlyReturningConstant") // 與其他版本相同的簽名。
fun worldTimePace(server: MinecraftServer): Double = 1.0

/**
 * 世界是否凍結。這個版本沒有原版的凍結；伺服器有 [ServerWorldFreezeAccess] 時依它，否則從不凍結。
 *
 * @param server 目前伺服器。
 * @return 凍結時為 `true`。
 */
fun worldFrozen(server: MinecraftServer): Boolean = (server as? ServerWorldFreezeAccess)?.`mahjongcraft$worldFrozen`() == true

/**
 * 伺服器是否正在衝刺。這個版本沒有衝刺。
 *
 * @param server 目前伺服器。
 * @return 一律為 `false`。
 */
@Suppress("UnusedParameter", "FunctionOnlyReturningConstant") // 與其他版本相同的簽名。
fun worldSprinting(server: MinecraftServer): Boolean = false
