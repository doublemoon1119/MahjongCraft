package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.ServerLoopSampleListener
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.ServerWorldFreezeAccess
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
fun performCommand(server: MinecraftServer, source: CommandSourceStack, command: String): Int = server.commands.performPrefixedCommand(source, command)

/**
 * 伺服器的執行資料夾，例如世界與設定檔所在的位置。
 *
 * @param server 目前伺服器。
 * @return 資料夾路徑。
 */
fun serverDirectory(server: MinecraftServer): Path = server.serverDirectory.toPath()

/**
 * 伺服器是否正在以原版 `/tick sprint` 加速。這個版本沒有這個功能。
 *
 * @param server 目前伺服器。
 * @return 一律為 null。
 */
@Suppress("UnusedParameter") // 與其他版本相同的簽名。
fun serverSprinting(server: MinecraftServer): Boolean? = null

/**
 * 伺服器設定的刻速（每秒刻數），由除錯模組的主迴圈 mixin 提供。立即反映 [setServerTickRate] 的設定；主迴圈在下一輪開頭才取樣。
 * 需要在伺服器主執行緒上呼叫。
 *
 * @param server 目前伺服器。
 * @return 每秒刻數；伺服器沒有掛上主迴圈 mixin 時為 null。
 */
fun serverTickRate(server: MinecraftServer): Float? = (server as? DebugServerTickRateAccess)?.let { ServerTickIntervals.ticksPerSecond(it.`mahjongcraft$getConfiguredTickInterval`()) }

/**
 * 設定伺服器的刻速（每秒刻數），由除錯模組的主迴圈 mixin 在下一輪開頭取樣。需要在伺服器主執行緒上呼叫。
 *
 * @param server 目前伺服器。
 * @param ticksPerSecond 每秒刻數，必須是能整除 1000 的正整數，見 [ServerTickIntervals.millisFor]。
 * @return 有設定時為 `true`；刻速不能表示，或伺服器沒有掛上主迴圈 mixin 時為 `false`。
 */
fun setServerTickRate(server: MinecraftServer, ticksPerSecond: Float): Boolean {
    val access = server as? DebugServerTickRateAccess ?: return false
    val millis = ServerTickIntervals.millisFor(ticksPerSecond) ?: return false
    access.`mahjongcraft$setConfiguredTickInterval`(millis)
    return true
}

/**
 * 伺服器的世界是否凍結，由除錯模組的主迴圈 mixin 提供（見 [ServerWorldFreezeAccess]）。這個版本沒有原版的 `/tick`，凍結只由
 * [setServerFrozen] 改變。需要在伺服器主執行緒上呼叫。
 *
 * @param server 目前伺服器。
 * @return 是否凍結；伺服器沒有掛上主迴圈 mixin 時為 null。
 */
fun serverFrozen(server: MinecraftServer): Boolean? = (server as? ServerWorldFreezeAccess)?.`mahjongcraft$worldFrozen`()

/**
 * 凍結或解除凍結世界模擬，從下一刻開始生效。這個版本不會把凍結狀態同步給玩家，見 [serverFreezeReachesClients]。需要在伺服器主執行緒上呼叫。
 *
 * @param server 目前伺服器。
 * @param frozen 是否凍結。
 * @return 有設定時為 `true`；伺服器沒有掛上主迴圈 mixin 時為 `false`。
 */
fun setServerFrozen(server: MinecraftServer, frozen: Boolean): Boolean {
    val access = server as? DebugServerTickRateAccess ?: return false
    access.`mahjongcraft$setWorldFrozen`(frozen)
    return true
}

/**
 * [setServerFrozen] 是否自己把凍結狀態同步給玩家的用戶端。這個版本沒有原版的凍結封包。
 *
 * @return 一律為 `false`。
 */
fun serverFreezeReachesClients(): Boolean = false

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
