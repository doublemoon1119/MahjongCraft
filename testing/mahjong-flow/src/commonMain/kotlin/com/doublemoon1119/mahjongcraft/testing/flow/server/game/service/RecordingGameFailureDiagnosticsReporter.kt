package com.doublemoon1119.mahjongcraft.testing.flow.server.game.service

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.game.service.AbortNotAdoptedReason
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameFailureDiagnosticsReporter
import kotlin.uuid.Uuid

/**
 * 依呼叫順序記下中止診斷、未採用的中止、未採用的命令結果與收尾失敗的測試用回報器。
 *
 * @property onCleanupFailure 記下收尾失敗後執行的動作，可模擬回報器本身失敗。
 * @property onCommandResultNotAdopted 記下未採用的命令結果後執行的動作，可模擬回報器本身失敗。
 */
class RecordingGameFailureDiagnosticsReporter(
    private val onCleanupFailure: (CleanupFailure) -> Unit = {},
    private val onCommandResultNotAdopted: (CommandResultNotAdopted) -> Unit = {},
) : GameFailureDiagnosticsReporter {
    /**
     * 一次中止診斷。
     *
     * @property gameId 中止的場地。
     * @property matchId 中止的場次。
     * @property ruleModuleId 規則模組。無法解析時為 null。
     * @property reasonId 終止原因識別碼。
     * @property diagnostic 管理診斷。
     */
    data class MatchAborted(val gameId: Uuid, val matchId: Uuid, val ruleModuleId: String?, val reasonId: String, val diagnostic: String)

    /**
     * 一次未採用的中止。
     *
     * @property gameId 要中止的場地。
     * @property basis 中止依據的對局。依據裡沒有對局時為 null。
     * @property ruleModuleId 規則模組。
     * @property reasonId 原本要使用的終止原因識別碼。
     * @property notAdoptedReason 沒有被採用的原因。
     * @property diagnostic 原本要回報的管理診斷。
     * @property failure 造成中止的失敗。
     */
    data class AbortNotAdopted(
        val gameId: Uuid,
        val basis: Game?,
        val ruleModuleId: String?,
        val reasonId: String,
        val notAdoptedReason: AbortNotAdoptedReason,
        val diagnostic: String,
        val failure: Throwable?,
    ) {
        /** 中止依據的場次。依據裡沒有對局時為 null。 */
        val matchId: Uuid? get() = basis?.matchId
    }

    /**
     * 一次未採用的命令結果。
     *
     * @property gameId 記錄牌山摸完的場地。
     * @property matchId 記錄時的場次。
     * @property playerId 命令所屬的玩家。
     * @property command 處理器執行的命令。
     * @property recorded 採用的牌山摸完回報。
     * @property returned 處理器返回、沒有被採用的結果。
     */
    data class CommandResultNotAdopted(
        val gameId: Uuid,
        val matchId: Uuid,
        val playerId: Uuid,
        val command: GameCommand,
        val recorded: GameError.WallExhausted,
        val returned: Outcome<Unit, GameError>?,
    )

    /**
     * 一次收尾步驟失敗。
     *
     * @property venueId 收尾所屬的場地。
     * @property step 步驟名稱。
     * @property recipientId 步驟針對的玩家。
     * @property failure 步驟丟出的失敗。
     */
    data class CleanupFailure(val venueId: Uuid, val step: String, val recipientId: Uuid?, val failure: Throwable)

    /** 依呼叫順序記下的中止診斷。 */
    val abortedMatches = mutableListOf<MatchAborted>()

    /** 依呼叫順序記下的未採用中止。 */
    val notAdoptedAborts = mutableListOf<AbortNotAdopted>()

    /** 依呼叫順序記下的未採用命令結果。 */
    val notAdoptedCommandResults = mutableListOf<CommandResultNotAdopted>()

    /** 依呼叫順序記下的收尾失敗。 */
    val cleanupFailures = mutableListOf<CleanupFailure>()

    override fun onMatchAborted(gameId: Uuid, matchId: Uuid, ruleModuleId: String?, reasonId: String, diagnostic: String) {
        abortedMatches += MatchAborted(gameId, matchId, ruleModuleId, reasonId, diagnostic)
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
        notAdoptedAborts += AbortNotAdopted(gameId, basis, ruleModuleId, reasonId, notAdoptedReason, diagnostic, failure)
    }

    override fun onCommandResultNotAdopted(
        gameId: Uuid,
        matchId: Uuid,
        playerId: Uuid,
        command: GameCommand,
        recorded: GameError.WallExhausted,
        returned: Outcome<Unit, GameError>?,
    ) {
        val notAdopted = CommandResultNotAdopted(gameId, matchId, playerId, command, recorded, returned)
        notAdoptedCommandResults += notAdopted
        onCommandResultNotAdopted(notAdopted)
    }

    override fun onCleanupStepFailed(venueId: Uuid, step: String, recipientId: Uuid?, failure: Throwable) {
        val recorded = CleanupFailure(venueId, step, recipientId, failure)
        cleanupFailures += recorded
        onCleanupFailure(recorded)
    }
}
