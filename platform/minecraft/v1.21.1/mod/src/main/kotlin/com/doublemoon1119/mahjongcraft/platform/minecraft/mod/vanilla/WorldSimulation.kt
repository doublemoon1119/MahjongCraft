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

/**
 * 世界照常模擬時，每一秒實際時間經過幾秒的遊戲時間。需要在伺服器主執行緒上呼叫。
 *
 * - 每個世界模擬的 tick 算 50 毫秒的遊戲時間，所以等於原版的刻速（`/tick rate`）除以每秒 20 刻。
 * - 衝刺（`/tick sprint`）時伺服器盡快執行，實際速度無法預先得知，仍回傳設定的刻速。
 *
 * @param server 目前伺服器。
 * @return 遊戲時間相對實際時間的速率，正常刻速時為 1。
 */
fun worldTimePace(server: MinecraftServer): Double = server.tickRateManager().tickrate().toDouble() / NOMINAL_TICKS_PER_SECOND

/**
 * 世界是否凍結（原版 `/tick freeze`），不論這一刻是否正在單步。需要在伺服器主執行緒上呼叫。
 *
 * @param server 目前伺服器。
 * @return 凍結時為 `true`。
 */
fun worldFrozen(server: MinecraftServer): Boolean = server.tickRateManager().isFrozen

/**
 * 伺服器是否正在衝刺（原版 `/tick sprint`），盡快執行而不依刻速等待。需要在伺服器主執行緒上呼叫。
 *
 * @param server 目前伺服器。
 * @return 正在衝刺時為 `true`。
 */
fun worldSprinting(server: MinecraftServer): Boolean = server.tickRateManager().isSprinting

/** 正常刻速下每秒的伺服器 tick 數。 */
private const val NOMINAL_TICKS_PER_SECOND = 20.0
