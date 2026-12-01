@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntime
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeHolder
import net.minecraft.server.MinecraftServer
import kotlin.uuid.toJavaUuid
import kotlin.uuid.toKotlinUuid

/**
 * 第二段最後一次關服時，確認存檔在關服途中仍收得到玩家離線，關服完成後才撤除。
 *
 * - 一位專用的機器人在關服前保持在線，它在先前步驟的離線不算在內：只記錄它加入之後的事件。
 * - stopping 與 stopped 的監聽器向載入器登記，排在事件路由之後；玩家離線的監聽器登記在這個存檔，排在本體的處理之後。
 * - 每個事件依發生順序取一個序號：機器人的離線必須在 stopping 之後、stopped 之前。
 * - 全部操作都在伺服器主執行緒上執行。
 * - 存檔清理後不再保存它的執行環境，只保留它的 scope ID 作為比對用的純值。
 *
 * @property holder 保存目前執行環境的 [WorldRuntimeHolder]。
 */
internal class AutotestShutdownOrder(private val holder: WorldRuntimeHolder) {
    /** 下一個事件的序號。 */
    private var nextOrder = 0

    /** 這一段開啟的存檔。開啟前與清理後為 null。 */
    private var runtime: WorldRuntime? = null

    /** 這一段開啟的存檔的 scope ID。開啟前為 null。 */
    private var runtimeId: String? = null

    /** 機器人加入後才開始記錄。 */
    private var armed = false

    /** stopping 的序號。還沒 stopping 時為 null。 */
    private var stoppingOrder: Int? = null

    /** stopping 時的狀態。還沒 stopping 時為 null。 */
    private var stopping: String? = null

    /** stopping 時的狀態是否符合預期。 */
    private var stoppingAsExpected = false

    /** 機器人的離線事件，記錄序號與送達的執行環境的 scope ID。 */
    private val disconnects = mutableListOf<Pair<Int, String?>>()

    /** stopped 的序號與當時查找表是否已經為空。還沒 stopped 時為 null。 */
    private var stopped: Pair<Int, Boolean>? = null

    /**
     * 在開啟的存檔登記機器人的離線監聽器。
     *
     * @param runtime 正在組裝的存檔執行環境。
     */
    fun attach(runtime: WorldRuntime) {
        this.runtime = runtime
        val scopeId = runtime.resources.scopeId
        runtimeId = scopeId
        runtime.events.onPlayerDisconnect { player ->
            if (armed && player.server === runtime.server && player.uuid.toKotlinUuid() == BOT_ID) disconnects += nextOrder++ to scopeId
        }
        runtime.resources.onReleased { if (this.runtime === runtime) this.runtime = null }
    }

    /**
     * 其他機器人先離線，再讓專用的機器人加入，確認它是唯一在線的玩家而且連線開啟，之後開始記錄。
     *
     * 原版關服時依清單位置逐一中斷玩家。機器人的連線在記憶體中，中斷時立刻離開清單，後面的玩家往前遞補而被略過；只有一位玩家在線時
     * 不會略過它。
     *
     * @param server 目前伺服器。
     */
    fun AutotestServerContext.joinBot(server: MinecraftServer) {
        server.playerList.players.toList().forEach(AutotestBotPlayer::leave)
        if (!check("Every other bot is offline", server.playerList.players.isEmpty(), "${server.playerList.players.map { it.gameProfile.name }}")) return
        val bot = AutotestBotPlayer.join(server, BOT_NAME)
        check("The shutdown bot is the only player online", server.playerList.players == listOf(bot))
        check("The shutdown bot's connection is open", bot.connection.isAcceptingMessages)
        armed = true
    }

    /**
     * 記錄 stopping 時的狀態。需要在事件路由轉送之後呼叫。
     *
     * @param server 正在關閉的伺服器。
     */
    fun onStopping(server: MinecraftServer) {
        if (!armed) return
        val open = runtime
        val serverCleared = open?.services?.serverHolder?.current() == null
        val kept = open != null && holder.find(server) === open
        val botOnline = server.playerList.getPlayer(BOT_ID.toJavaUuid()) != null
        stoppingAsExpected = serverCleared && kept && botOnline
        val order = nextOrder++
        stoppingOrder = order
        stopping = "#$order server cleared $serverCleared, runtime kept $kept, bot online $botOnline"
    }

    /**
     * 記錄 stopped 時查找表是否已經為空。需要在事件路由轉送之後呼叫。
     *
     * @param server 已經關閉的伺服器。
     */
    fun onStopped(server: MinecraftServer) {
        if (armed) stopped = nextOrder++ to (holder.find(server) == null)
    }

    /** 判定關服途中的順序。機器人沒有加入時不檢查。 */
    fun AutotestServerContext.verify() {
        if (!armed) return
        check("After stopping, the server is cleared, the world stays open and the bot is still online", stoppingAsExpected, stopping ?: "stopping never fired")
        val delivered = disconnects.map { (order, target) -> "#$order to ${if (target == runtimeId) "this world" else "another world"}" }
        val disconnect = disconnects.singleOrNull()
        val stoppingAt = stoppingOrder
        val stoppedAt = stopped?.first
        check(
            name = "The shutdown bot's disconnect reaches this world once, between stopping and stopped",
            passed = disconnect != null &&
                disconnect.second == runtimeId &&
                stoppingAt != null &&
                stoppedAt != null &&
                disconnect.first in (stoppingAt + 1) until stoppedAt,
            detail = "stopping $stopping; disconnects $delivered; stopped $stoppedAt",
        )
        check("The world is removed by the time the server has stopped", stopped?.second == true, "stopped ${stopped?.let { "#${it.first}" }}")
    }

    private companion object {
        /** 關服前保持在線的機器人名稱。 */
        const val BOT_NAME = "MahjongShutdownBot"

        /** 關服前保持在線的機器人識別碼。 */
        val BOT_ID = AutotestBotPlayer.playerIdOf(BOT_NAME)
    }
}
