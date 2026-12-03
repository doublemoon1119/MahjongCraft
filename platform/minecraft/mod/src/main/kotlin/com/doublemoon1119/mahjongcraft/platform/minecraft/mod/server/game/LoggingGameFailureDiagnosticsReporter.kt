package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game

import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameFailureDiagnosticsReporter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import kotlin.uuid.Uuid

/** 把對局中止記成 warn，收尾步驟失敗記成 error。 */
class LoggingGameFailureDiagnosticsReporter : GameFailureDiagnosticsReporter {
    /** 記錄對局中止與收尾步驟失敗。 */
    private val logger = mahjongCraftLogger(LoggingGameFailureDiagnosticsReporter::class)

    override fun onMatchAborted(gameId: Uuid, matchId: Uuid, ruleModuleId: String?, reasonId: String, diagnostic: String) {
        logger.warn(
            "Mahjong game aborted gameId={} matchId={} rule={} reason={} diagnostic={}",
            gameId,
            matchId,
            ruleModuleId,
            reasonId,
            diagnostic,
        )
    }

    override fun onCleanupStepFailed(venueId: Uuid, step: String, recipientId: Uuid?, failure: Throwable) {
        logger.error("Mahjong cleanup step failed gameId={} step={} recipient={}", venueId, step, recipientId, failure)
    }
}
