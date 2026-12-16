package com.doublemoon1119.mahjongcraft.platform.minecraft.participant

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import kotlin.uuid.Uuid

/** 持有同桌寫入、對局仍符合條件時中止，見 [WorldParticipantPresenceMonitor]。 */
fun interface WorldParticipantAbort {
    /**
     * 持有 [gameId] 的寫入，對局仍符合 [eligible] 時中止。
     *
     * @param gameId 場地。
     * @param reasonId 終止原因識別碼。
     * @param diagnostic 由持有期間讀到的對局產生僅提供給管理診斷的說明。
     * @param eligible 仍要中止的條件。在持有期間與權威交易內呼叫。
     * @return 確實提交中止時為 true。
     */
    suspend fun abort(gameId: Uuid, reasonId: String, diagnostic: (Game) -> String, eligible: (Game) -> Boolean): Boolean
}
