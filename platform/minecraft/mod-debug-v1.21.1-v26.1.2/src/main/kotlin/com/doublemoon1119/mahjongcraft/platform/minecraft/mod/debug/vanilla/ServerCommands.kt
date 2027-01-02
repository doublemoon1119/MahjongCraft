package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.ServerLoopSampleListener
import net.minecraft.commands.CommandSourceStack
import net.minecraft.server.MinecraftServer
import java.nio.file.Path

/**
 * 以指定的指令來源執行一個伺服器指令，指令可以帶或不帶開頭斜線。需要在伺服器主執行緒上呼叫。
 *
 * @param server 目前伺服器。
 * @param source 指令來源。
 * @param command 指令。
 * @return 指令的回傳值，指令執行失敗時為 0。
 */
fun performCommand(server: MinecraftServer, source: CommandSourceStack, command: String): Int = run {
    // 這個版本的原版不回傳指令結果，改由指令來源的回呼取得；沒有呼叫回呼時視為失敗。
    var result = 0
    server.commands.performPrefixedCommand(source.withCallback { _, value -> result = value }, command)
    result
}

/**
 * 伺服器的執行資料夾，例如世界與設定檔所在的位置。
 *
 * @param server 目前伺服器。
 * @return 資料夾路徑。
 */
fun serverDirectory(server: MinecraftServer): Path = server.serverDirectory

/**
 * 伺服器是否正在以原版 `/tick sprint` 加速。需要在伺服器主執行緒上呼叫。
 *
 * @param server 目前伺服器。
 * @return 正在加速時為 `true`。
 */
fun serverSprinting(server: MinecraftServer): Boolean? = server.tickRateManager().isSprinting

/**
 * 伺服器目前的刻速（每秒刻數）。需要在伺服器主執行緒上呼叫。
 *
 * @param server 目前伺服器。
 * @return 每秒刻數。
 */
fun serverTickRate(server: MinecraftServer): Float? = server.tickRateManager().tickrate()

/**
 * 設定伺服器的刻速（每秒刻數），與原版 `/tick rate` 相同。需要在伺服器主執行緒上呼叫。
 *
 * - 刻內的處理不變；原版已排好的下一刻時間不重算，新刻速最遲在再下一刻生效。
 * - 原版同時向玩家同步刻速，並依新刻速縮短自動存檔的倒數。
 *
 * @param server 目前伺服器。
 * @param ticksPerSecond 每秒刻數。
 * @return 一律為 `true`。
 */
fun setServerTickRate(server: MinecraftServer, ticksPerSecond: Float): Boolean {
    server.tickRateManager().setTickRate(ticksPerSecond)
    return true
}

/**
 * 伺服器是否以原版 `/tick freeze` 凍結。需要在伺服器主執行緒上呼叫。
 *
 * @param server 目前伺服器。
 * @return 凍結時為 `true`。
 */
fun serverFrozen(server: MinecraftServer): Boolean? = server.tickRateManager().isFrozen

/**
 * 凍結或解除凍結世界模擬，與原版 `/tick freeze`、`/tick unfreeze` 相同；原版同時把凍結狀態同步給玩家。需要在伺服器主執行緒上呼叫。
 *
 * @param server 目前伺服器。
 * @param frozen 是否凍結。
 * @return 有設定時為 `true`；這個版本沒有凍結時為 `false`。
 */
fun setServerFrozen(server: MinecraftServer, frozen: Boolean): Boolean {
    server.tickRateManager().setFrozen(frozen)
    return true
}

/**
 * [setServerFrozen] 是否自己把凍結狀態同步給玩家的用戶端。原版的凍結會送出凍結封包。
 *
 * @return 一律為 `true`。
 */
fun serverFreezeReachesClients(): Boolean = true

/**
 * 設定接收伺服器主迴圈每一輪開頭通知的對象，取代之前的對象。需要在伺服器主執行緒上呼叫。
 *
 * @param server 目前伺服器。
 * @param listener 接收通知的對象；null 時不再通知。
 * @return 有設定時為 `true`；伺服器沒有掛上除錯模組的主迴圈 mixin 時為 `false`。
 */
fun setServerLoopSampleListener(server: MinecraftServer, listener: ServerLoopSampleListener?): Boolean {
    val access = server as? DebugServerLoopSampleAccess ?: return false
    access.`mahjongcraft$setLoopSampleListener`(listener)
    return true
}
