package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.report

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.game.cleanup.AbortNotAdoptedReason
import com.doublemoon1119.mahjongcraft.flow.server.game.cleanup.GameFailureDiagnosticsReporter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import kotlin.uuid.Uuid

/** 把對局中止與未採用的命令結果記成 warn，未採用的中止記成 info，收尾步驟失敗記成 error。 */
class LoggingGameFailureDiagnosticsReporter : GameFailureDiagnosticsReporter {
    /** 記錄對局中止、未採用的中止、未採用的命令結果與收尾步驟失敗。 */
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

    override fun onAbortNotAdopted(
        gameId: Uuid,
        basis: Game?,
        ruleModuleId: String?,
        reasonId: String,
        notAdoptedReason: AbortNotAdoptedReason,
        diagnostic: String,
        failure: Throwable?,
    ) {
        logger.info(
            "Mahjong game abort not adopted gameId={} matchId={} round={} rule={} reason={} notAdopted={} diagnostic={}",
            gameId,
            basis?.matchId,
            basis?.tableState?.roundNumber,
            ruleModuleId,
            reasonId,
            notAdoptedReason,
            diagnostic,
        )
    }

    // 只記命令與結果的型別，不記命令內容。
    override fun onCommandResultNotAdopted(
        gameId: Uuid,
        matchId: Uuid,
        playerId: Uuid,
        command: GameCommand,
        recorded: GameError.WallExhausted,
        returned: Outcome<Unit, GameError>?,
    ) {
        val returnedType = when (returned) {
            null -> "none"
            is Outcome.Success -> "Success"
            is Outcome.Error -> returned.error::class.simpleName
        }
        logger.warn(
            "Mahjong command result not adopted after the wall was exhausted gameId={} matchId={} player={} command={} returned={}",
            gameId,
            matchId,
            playerId,
            command::class.simpleName,
            returnedType,
        )
    }

    override fun onCleanupStepFailed(venueId: Uuid, step: String, recipientId: Uuid?, failure: Throwable) {
        logger.error("Mahjong cleanup step failed gameId={} step={} recipient={}", venueId, step, recipientId, failure)
    }
}
