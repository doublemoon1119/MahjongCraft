package com.doublemoon1119.mahjongcraft.testing.flow.server.game.service

import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameFailureDiagnosticsReporter
import kotlin.uuid.Uuid

/**
 * 依呼叫順序記下中止診斷與收尾失敗的測試用回報器。
 *
 * @property onCleanupFailure 記下收尾失敗後執行的動作，可模擬回報器本身失敗。
 */
class RecordingGameFailureDiagnosticsReporter(
    private val onCleanupFailure: (CleanupFailure) -> Unit = {},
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

    /** 依呼叫順序記下的收尾失敗。 */
    val cleanupFailures = mutableListOf<CleanupFailure>()

    override fun onMatchAborted(gameId: Uuid, matchId: Uuid, ruleModuleId: String?, reasonId: String, diagnostic: String) {
        abortedMatches += MatchAborted(gameId, matchId, ruleModuleId, reasonId, diagnostic)
    }

    override fun onCleanupStepFailed(venueId: Uuid, step: String, recipientId: Uuid?, failure: Throwable) {
        val recorded = CleanupFailure(venueId, step, recipientId, failure)
        cleanupFailures += recorded
        onCleanupFailure(recorded)
    }
}
