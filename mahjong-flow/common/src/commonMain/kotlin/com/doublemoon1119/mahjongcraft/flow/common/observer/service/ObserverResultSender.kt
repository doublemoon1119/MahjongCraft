package com.doublemoon1119.mahjongcraft.flow.common.observer.service

import com.doublemoon1119.mahjongcraft.flow.common.game.model.MatchResult
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundResult
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverResultSendOutcome
import kotlin.uuid.Uuid

/**
 * 把局結算與終局結果送到客戶端連線。
 *
 * 由平台層實作。所有方法都在平台主執行緒呼叫，不得掛起。平台以 [ObserverVenueSource] 確認場地來源，並記下收件連線供場地移除通知使用。
 * 這筆結果需要的其他封包（例如名稱描述）由平台一起排出，計入封包數。
 */
interface ObserverResultSender {
    /**
     * 送出一筆局結算。
     *
     * @param connection 收件連線。
     * @param venueId 場地。
     * @param loadGeneration 結果所屬的權威狀態載入代數。
     * @param matchId 結果所屬場次。
     * @param sequence 同一場內的揭曉順序。
     * @param result 局結算內容。
     * @param source 揭曉時捕捉的場地來源。
     * @param packetBudget 這次最多可以排出的封包數。不夠排出整筆時不送，回傳 [ObserverResultSendOutcome.Deferred]。
     * @return 送出的結果。
     */
    fun sendRoundResult(
        connection: ObserverConnection,
        venueId: Uuid,
        loadGeneration: Long,
        matchId: Uuid,
        sequence: Int,
        result: RoundResult,
        source: ObserverVenueSource,
        packetBudget: Int,
    ): ObserverResultSendOutcome

    /**
     * 送出一場對局的終局結果。
     *
     * @param connection 收件連線。
     * @param venueId 場地。
     * @param loadGeneration 結果所屬的權威狀態載入代數。
     * @param result 終局結果。
     * @param source 公告時捕捉的場地來源。
     * @param packetBudget 這次最多可以排出的封包數，規則同 [sendRoundResult]。
     * @return 送出的結果。
     */
    fun sendMatchResult(
        connection: ObserverConnection,
        venueId: Uuid,
        loadGeneration: Long,
        result: MatchResult,
        source: ObserverVenueSource,
        packetBudget: Int,
    ): ObserverResultSendOutcome
}
