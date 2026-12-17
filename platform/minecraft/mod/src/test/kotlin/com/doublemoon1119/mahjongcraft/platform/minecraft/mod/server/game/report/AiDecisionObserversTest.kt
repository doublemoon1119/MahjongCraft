package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.report

import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiDecisionObserver
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiDecisionOutcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.milliseconds
import kotlin.uuid.Uuid

/** 驗證 AI 決策的轉送點只轉給登記中的接收者。 */
class AiDecisionObserversTest {
    /** 登記後收到每次決策與它的那一場，撤除後不再收到；沒有登記時不做事。 */
    @Test
    fun `decisions reach registered observers until they are removed`() {
        val observers = AiDecisionObservers()
        val received = mutableListOf<Pair<Uuid, AiDecisionOutcome>>()
        val game = Uuid.random()
        val match = Uuid.random()
        observers.onDecision(game, match, AiDecisionOutcome.DECIDED, 1.milliseconds)

        val registration = observers.register(AiDecisionObserver { _, matchId, outcome, _ -> received += matchId to outcome })
        observers.onDecision(game, match, AiDecisionOutcome.TIMED_OUT, 1.milliseconds)
        registration.close()
        observers.onDecision(game, match, AiDecisionOutcome.STRATEGY_FAILED, 1.milliseconds)

        assertEquals(listOf(match to AiDecisionOutcome.TIMED_OUT), received)
    }
}
