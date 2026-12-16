package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.environment

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepTickLease
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorld
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.AutotestTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.ensureGameRunning
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.holdLocalTurn
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.retentionPolicy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * 關服收尾逾時之後，在同一個遊戲程序重新進入世界，麻將功能仍可使用。
 *
 * - 離開世界前佔住牌譜保留政策的鎖，讓關服時解除牌譜寫入的步驟一直等到逾時。
 * - 確認離開後重新進入世界：麻將功能沒有被停用、牌譜寫入重新接上，而且本機玩家仍坐在牌桌對局中。
 * - 需要前面步驟開好的牌局。
 */
internal object AutotestStopTimeoutStep : AutotestStep {
    override val id: String = "stop-timeout"

    override val tickLease: AutotestStepTickLease = AutotestStepTickLease.NONE

    override suspend fun run(context: AutotestContext) {
        val client = context.client
        if (!context.check("A game is running at the table", context.ensureGameRunning())) return
        // 離開前的這一次存檔：只用來佔住它的鎖與完成它的收尾。
        val firstWorld = AutotestWorldServices.runtime()
        val coordinator = firstWorld.services.historyRetention
        val policy = firstWorld.services.configState.current.history.retentionPolicy()
        val holding = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        // 不屬於伺服器 session 的協程，關服時不會被取消，鎖一直佔到這個步驟放開為止。
        val holderScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        // 停在本機玩家這一輪直到離開世界，對局不會在離開前自己回房。
        val turn = context.holdLocalTurn() ?: return
        try {
            holderScope.launch {
                coordinator.apply(policy) {
                    holding.complete(Unit)
                    release.await()
                    true
                }
            }
            if (!context.check("The history retention lock is held", context.waitUntil { holding.isCompleted })) return
            AutotestWorld.saveAndQuit(client)
            if (!context.waitToLeaveWorld("Left the world after the stop cleanup timed out")) return
        } finally {
            turn.close()
            release.complete(Unit)
            holderScope.cancel()
        }
        if (!context.waitToEnterWorld("Entered the world again in the same process", AutotestWorld.reenter(client))) return
        // 重新進入後從新的整合伺服器重新查找，必須是另一次開啟的執行環境。
        val secondWorld = AutotestWorldServices.runtime()
        context.check("The world was opened again with a new world runtime", secondWorld !== firstWorld)
        context.check("Mahjong stays available", secondWorld.services.dataStatus.isMahjongAvailable)
        // 每次輪詢都重新查找；換成另一次開啟的執行環境時不算接上。
        val historyAttached = context.waitUntil {
            val current = AutotestWorldServices.runtime()
            current === secondWorld && current.services.historyWriter.currentSessionId != null
        }
        context.check("The history writer is attached again", historyAttached)
        val inGame = context.waitUntil { AutotestTable.isSeated(client) }
        if (!context.check("Still seated at the table in a game", inGame)) return
        context.check("The game is ready again", context.ensureGameRunning())
    }
}
