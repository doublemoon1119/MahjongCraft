package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla

import net.minecraft.server.MinecraftServer

/**
 * 剛結束的伺服器 tick 是否有模擬世界。需要在伺服器主執行緒上，於這個 tick 結束時呼叫。
 *
 * - 讀取原版在每個 tick 開始時決定的「這一刻是否正常模擬世界」：`/tick freeze` 時不模擬，`/tick step` 的步數內照常模擬。
 *   凍結時原版仍會處理少數東西（例如玩家），但不算正常模擬。
 *   所有維度共用伺服器的刻速管理器。
 * - tick 中途改變凍結狀態，到下一個 tick 才生效，所以結束時讀到的就是這一刻的狀態。
 *
 * @param server 目前伺服器。
 * @return 這一刻有模擬世界時為 `true`。
 */
fun worldRanThisTick(server: MinecraftServer): Boolean = server.tickRateManager().runsNormally()

/**
 * 即將開始的伺服器 tick 是否會模擬世界。需要在伺服器主執行緒上，於這個 tick 開始、原版決定之前呼叫。
 *
 * - 與原版在 tick 開始時的決定相同：沒有凍結，或凍結中還有單步的步數。
 * - 之後同一個 tick 內改變凍結或單步，到下一個 tick 才生效。
 *
 * @param server 目前伺服器。
 * @return 這一刻會模擬世界時為 `true`。
 */
fun worldSimulatesThisTick(server: MinecraftServer): Boolean = server.tickRateManager().let { !it.isFrozen || it.isSteppingForward }
