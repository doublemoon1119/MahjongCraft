package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.report

import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiDecisionObserver
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiDecisionOutcome
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Duration
import kotlin.uuid.Uuid

/**
 * 把一個存檔中每次有結果的 AI 決策轉送給目前登記的接收者。沒有登記任何接收者時不做事。
 *
 * 登記與撤除可以在任何執行緒上進行；轉送在 AI 決策的呼叫端執行緒上進行，接收者要自己處理跨執行緒讀取。
 */
class AiDecisionObservers : AiDecisionObserver {
    /** 目前登記的接收者。 */
    private val observers = CopyOnWriteArrayList<AiDecisionObserver>()

    /**
     * 登記一個接收者。
     *
     * @param observer 接收每次有結果的決策。
     * @return 撤除這次登記的動作。
     */
    fun register(observer: AiDecisionObserver): AutoCloseable {
        observers += observer
        return AutoCloseable { observers -= observer }
    }

    override fun onDecision(gameId: Uuid, matchId: Uuid, outcome: AiDecisionOutcome, latency: Duration) {
        observers.forEach { it.onDecision(gameId, matchId, outcome, latency) }
    }
}
