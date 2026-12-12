package com.doublemoon1119.mahjongcraft.flow.server.game.orchestration

import kotlin.time.Duration
import kotlin.uuid.Uuid

/** 接收每次有結果的 AI 決策，供量測使用。 */
fun interface AiDecisionObserver {
    /**
     * 一次決策有了結果。在呼叫端的執行緒上呼叫。
     *
     * - 這一局已有策略呼叫、而且仍在等它的結果時，略過這次請求，不呼叫。
     * - 先前已放棄等待的呼叫還沒結束時，這次請求改用固定結果，以 [AiDecisionOutcome.PREVIOUS_STILL_RUNNING] 呼叫。
     *
     * @param gameId 對局識別碼。
     * @param matchId 建立決策請求時的場次識別碼。同一個對局換場後，前一場晚到的結果仍帶前一場的識別碼。
     * @param outcome 結果是怎麼得到的。
     * @param latency 從開始決策到得到結果的時間，含等待名額、排隊與回到呼叫端。
     */
    fun onDecision(gameId: Uuid, matchId: Uuid, outcome: AiDecisionOutcome, latency: Duration)
}
