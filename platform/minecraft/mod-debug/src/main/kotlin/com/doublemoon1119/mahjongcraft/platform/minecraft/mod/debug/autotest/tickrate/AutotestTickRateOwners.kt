package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.ServerLoopSampleListener
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.setServerLoopSampleListener
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest.AutotestBotPlayer
import net.minecraft.network.Connection
import net.minecraft.server.MinecraftServer
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * 每個整合伺服器實例的刻速擁有者（[AutotestTickRateOwner]），以及版本轉接 mixin 呼叫的入口。
 *
 * - 只有用戶端自動測試在整合伺服器上建立擁有者；專用伺服器的自動測試沿用自己的刻速控制，兩者不會在同一個伺服器上（以伺服器種類分開）。
 * - 建立時把擁有者掛成這個伺服器的主迴圈通知對象；刻結束時告訴它主世界這一刻是否推進（主世界遊戲時間比上一次刻結束時多一）；
 *   伺服器停止時先交給它的停止路徑，再移除。
 * - 區網開放的嘗試數記在這裡、與擁有者共用：開始時先遞增再讓擁有者失效，結束時遞減，擁有者建立之前的嘗試也算在內。
 * - mixin 的入口在沒有擁有者的伺服器上不做事。
 */
object AutotestTickRateOwners {
    /**
     * 一個伺服器的擁有者與上一次刻結束時的主世界遊戲時間。
     *
     * @property owner 擁有者。
     */
    private class Entry(val owner: AutotestTickRateOwner) {
        /** 上一次刻結束時的主世界遊戲時間；還沒有時為 null。 */
        var lastGameTime: Long? = null
    }

    /** 伺服器實例對應的擁有者。 */
    private val entries: MutableMap<MinecraftServer, Entry> = Collections.synchronizedMap(WeakHashMap())

    /** 伺服器實例進行中的區網開放嘗試數，與擁有者共用；擁有者建立之前開始的嘗試也記在這裡。 */
    private val lanAttempts: MutableMap<MinecraftServer, AtomicInteger> = Collections.synchronizedMap(WeakHashMap())

    /**
     * 登記刻結束與停止的處理。程序初始化時呼叫一次。
     *
     * @param events 伺服器事件。
     */
    fun register(events: ServerEvents) {
        events.onServerTickEnd { server ->
            val entry = entries[server] ?: return@onServerTickEnd
            val gameTime = server.overworld().gameTime
            val advanced = entry.lastGameTime?.let { gameTime == it + 1 } ?: false
            entry.lastGameTime = gameTime
            entry.owner.onTickEnd(worldAdvanced = advanced)
        }
        events.onServerStopping { server ->
            // 停止路徑的改回要經過 [onCommittedWrite] 找到擁有者，所以先處理再移除。
            entries[server]?.owner?.serverStopped()
            entries.remove(server)
        }
    }

    /**
     * 取得或建立整合伺服器的擁有者。需要在這個伺服器的主執行緒上呼叫。
     *
     * @param server 整合伺服器。
     * @param control 讀寫這個伺服器的刻速。只在建立時使用。
     * @return 擁有者；伺服器是專用伺服器或沒有掛上主迴圈 mixin 時為 null。
     */
    internal fun obtain(server: MinecraftServer, control: () -> AutotestTickRateOwner.Control): AutotestTickRateOwner? {
        if (server.isDedicatedServer) return null
        entries[server]?.let { return it.owner }
        val owner = AutotestTickRateOwner(control(), lanAttempts(server))
        val listener = ServerLoopSampleListener { arrival, scheduled, frozen ->
            owner.onLoopSample(scheduledIntervalNanos = scheduled, arrivalKnown = arrival != null, frozen = frozen)
        }
        if (!setServerLoopSampleListener(server, listener)) return null
        entries[server] = Entry(owner)
        return owner
    }

    /**
     * 伺服器的擁有者。
     *
     * @param server 伺服器。
     * @return 擁有者；沒有時為 null。
     */
    internal fun get(server: MinecraftServer): AutotestTickRateOwner? = entries[server]?.owner

    /**
     * 刻速寫入提交之後（伺服器主執行緒）。
     *
     * @param server 伺服器。
     */
    @JvmStatic
    fun onCommittedWrite(server: MinecraftServer) {
        get(server)?.onCommittedWrite()
    }

    /**
     * 主迴圈走了 sprint 分支的一刻（伺服器主執行緒）。
     *
     * @param server 伺服器。
     */
    @JvmStatic
    fun onSprintTick(server: MinecraftServer) {
        get(server)?.onSprintTick()
    }

    /**
     * 記下干擾（任何執行緒）。
     *
     * @param server 伺服器。
     * @param reason 干擾的說明。
     */
    @JvmStatic
    fun poison(server: MinecraftServer, reason: String) {
        get(server)?.poison(reason)
    }

    /**
     * 玩家剛放進玩家清單（伺服器主執行緒）。租約只在本機一名玩家時有效，所以記下干擾；
     * 自動測試自己加入的機器人玩家除外：它收到的封包都直接丟掉，看不到加速。
     *
     * @param server 伺服器。
     * @param connection 加入的連線。
     */
    @JvmStatic
    fun playerAdmitted(server: MinecraftServer, connection: Connection) {
        if (!AutotestBotPlayer.isJoining(connection)) poison(server, "Player joined")
    }

    /**
     * 區網開放開始（呼叫它的執行緒，在開始監聽之前）。
     *
     * @param server 伺服器。
     */
    @JvmStatic
    fun lanAttemptStarted(server: MinecraftServer) {
        startLanAttempt(lanAttempts(server)) { get(server) }
    }

    /**
     * 區網開放開始的順序：先遞增共用的嘗試數，再找擁有者並讓它失效。在這之前通過資格檢查的取得會被這次失效抓到，之後的取得看得到
     * 嘗試數。
     *
     * @param attempts 伺服器共用的嘗試數。
     * @param owner 找擁有者；沒有時回傳 null。
     */
    internal fun startLanAttempt(attempts: AtomicInteger, owner: () -> AutotestTickRateOwner?) {
        attempts.incrementAndGet()
        owner()?.poison("LAN publication")
    }

    /**
     * 區網開放結束（成功、失敗或丟例外）。
     *
     * @param server 伺服器。
     */
    @JvmStatic
    fun lanAttemptFinished(server: MinecraftServer) {
        lanAttempts(server).decrementAndGet()
    }

    /** 伺服器的區網開放嘗試數。 */
    private fun lanAttempts(server: MinecraftServer): AtomicInteger = synchronized(lanAttempts) { lanAttempts.getOrPut(server) { AtomicInteger() } }
}
