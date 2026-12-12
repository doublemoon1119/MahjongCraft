package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla

import net.minecraft.server.MinecraftServer

/**
 * 剛結束的伺服器 tick 是否有模擬世界。這個版本沒有凍結與單步，伺服器每個 tick 都模擬世界。
 *
 * @param server 目前伺服器。
 * @return 一律為 `true`。
 */
@Suppress("UnusedParameter", "FunctionOnlyReturningConstant") // 與其他版本相同的簽名。
fun worldRanThisTick(server: MinecraftServer): Boolean = true

/**
 * 即將開始的伺服器 tick 是否會模擬世界。這個版本沒有凍結與單步，伺服器每個 tick 都模擬世界。
 *
 * @param server 目前伺服器。
 * @return 一律為 `true`。
 */
@Suppress("UnusedParameter", "FunctionOnlyReturningConstant") // 與其他版本相同的簽名。
fun worldSimulatesThisTick(server: MinecraftServer): Boolean = true
