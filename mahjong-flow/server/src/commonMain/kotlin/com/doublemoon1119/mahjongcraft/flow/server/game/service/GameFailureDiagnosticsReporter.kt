package com.doublemoon1119.mahjongcraft.flow.server.game.service

import kotlin.uuid.Uuid

/**
 * 接收對局中止與回房收尾的管理診斷。
 *
 * 方法在呼叫端的協程中同步執行，不得掛起，也不得修改權威狀態。丟出的失敗不會再回報給這個回報器：
 *
 * - 取消當成呼叫端被取消，其餘收尾照常完成後往外丟。
 * - 其他可隔離的失敗略過。
 * - 不可隔離的錯誤在收尾完成後往外丟。
 */
interface GameFailureDiagnosticsReporter {
    /**
     * 對局已提交中止。在規則模組解析與診斷產生之後、其他收尾之前呼叫。
     *
     * @param gameId 中止的場地。
     * @param matchId 中止的場次。
     * @param ruleModuleId 對局使用的規則模組。無法解析時為 null。
     * @param reasonId 可公開的終止原因識別碼。
     * @param diagnostic 僅供管理診斷的說明。
     */
    fun onMatchAborted(gameId: Uuid, matchId: Uuid, ruleModuleId: String?, reasonId: String, diagnostic: String)

    /**
     * 交易提交後的一個收尾步驟失敗，其餘步驟照常執行，交易結果不變。
     *
     * @param venueId 收尾所屬的場地。
     * @param step 步驟名稱。
     * @param recipientId 步驟針對的玩家。不針對個別玩家時為 null。
     * @param failure 步驟丟出的失敗。
     */
    fun onCleanupStepFailed(venueId: Uuid, step: String, recipientId: Uuid?, failure: Throwable)

    /** [NONE] 所在的伴生物件。 */
    companion object {
        /** 不記錄任何診斷的回報器。 */
        val NONE: GameFailureDiagnosticsReporter = object : GameFailureDiagnosticsReporter {
            override fun onMatchAborted(gameId: Uuid, matchId: Uuid, ruleModuleId: String?, reasonId: String, diagnostic: String) = Unit

            override fun onCleanupStepFailed(venueId: Uuid, step: String, recipientId: Uuid?, failure: Throwable) = Unit
        }
    }
}
