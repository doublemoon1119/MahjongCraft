package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfigState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryOutboxWriter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryRetentionCoordinator
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.retentionPolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence.MahjongDataStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.koin.core.context.GlobalContext
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * 關服收尾逾時之後，在同一個遊戲程序重新進入世界，麻將功能仍可使用。
 *
 * - 離開世界前佔住牌譜保留政策的鎖，讓關服時解除牌譜寫入的步驟一直等到逾時。
 * - 確認離開後重新進入世界：麻將功能沒有被停用、牌譜寫入重新接上，而且本機玩家仍坐在牌桌對局中。
 * - 需要前面步驟開好的牌局。
 */
internal object AutotestStopTimeoutStep : AutotestStep {
    override val id: String = "stop-timeout"

    override suspend fun run(context: AutotestContext) {
        val client = context.client
        if (!context.check("A game is running at the table", context.ensureGameRunning())) return
        val koin = GlobalContext.get()
        val coordinator = koin.get<HistoryRetentionCoordinator>()
        val policy = koin.get<MinecraftServerConfigState>().current.history.retentionPolicy()
        val holding = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        // 不屬於伺服器 session 的協程，關服時不會被取消，鎖一直佔到這個步驟放開為止。
        val holderScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            holderScope.launch {
                coordinator.apply(policy) {
                    holding.complete(Unit)
                    release.await()
                }
            }
            if (!context.check("The history retention lock is held", context.waitUntil(SYNC_TIMEOUT) { holding.isCompleted })) return
            AutotestWorld.saveAndQuit(client)
            val left = context.waitUntil(1.minutes) { client.level == null && client.singleplayerServer == null }
            if (!context.check("Left the world after the stop cleanup timed out", left)) return
        } finally {
            release.complete(Unit)
            holderScope.cancel()
        }
        AutotestWorld.reenter(client)
        val entered = context.waitUntil(2.minutes) { client.level != null && client.player != null && client.screen == null && client.overlay == null }
        if (!context.check("Entered the world again in the same process", entered)) return
        context.check("Mahjong stays available", koin.get<MahjongDataStatus>().isMahjongAvailable)
        val historyAttached = context.waitUntil(SYNC_TIMEOUT) { koin.get<HistoryOutboxWriter>().currentSessionId != null }
        context.check("The history writer is attached again", historyAttached)
        val inGame = context.waitUntil(SYNC_TIMEOUT) { AutotestTable.isSeated(client) }
        if (!context.check("Still seated at the table in a game", inGame)) return
        context.check("The game is ready again", context.ensureGameRunning())
    }

    /** 等伺服器狀態同步的最長時間。 */
    private val SYNC_TIMEOUT = 30.seconds
}
