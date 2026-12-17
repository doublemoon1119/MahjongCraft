package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.report

import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiDecisionReporter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import kotlin.uuid.Uuid

/** 把 AI 決策沒有等到策略結果的情況記成 warn。 */
class LoggingAiDecisionReporter : AiDecisionReporter {
    /** AI 決策逾時的專用 logger。 */
    private val logger = mahjongCraftLogger(LoggingAiDecisionReporter::class)

    override fun onTimedOut(gameId: Uuid, playerId: Uuid, strategyKey: String?) {
        logger.warn("AI decision for player {} in game {} with strategy {} timed out; using the fixed command", playerId, gameId, strategyKey)
    }

    override fun onPreviousStillRunning(gameId: Uuid, playerId: Uuid, strategyKey: String?) {
        logger.warn(
            "A timed out AI decision in game {} is still running; using the fixed command for player {} with strategy {} until it ends",
            gameId,
            playerId,
            strategyKey,
        )
    }

    override fun onStrategyFailed(
        gameId: Uuid,
        playerId: Uuid,
        strategyKey: String?,
        failure: Throwable,
    ) {
        logger.warn(
            "AI strategy for player {} in game {} with strategy {} failed; using the fixed command",
            playerId,
            gameId,
            strategyKey,
            failure,
        )
    }
}
