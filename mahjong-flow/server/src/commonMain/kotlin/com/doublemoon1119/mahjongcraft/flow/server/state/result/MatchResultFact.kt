package com.doublemoon1119.mahjongcraft.flow.server.state.result

import com.doublemoon1119.mahjongcraft.flow.common.game.model.MatchResult
import com.doublemoon1119.mahjongcraft.flow.server.state.PublishedAuthoritativeState
import kotlin.uuid.Uuid

/**
 * 一場對局的終局結果在終局寫入採用時登記的事實。登記後各欄位的參照不變。
 *
 * @property sequence 登記序號。store 生命週期內遞增，載入不重設；同一場地較晚登記的事實序號較大。
 * @property loadGeneration 登記時的載入代數，見 [PublishedAuthoritativeState.loadGeneration]。
 * @property venueId 對局所在的場地。
 * @property arrivalSequence 這一場在場地上的到場序號，見 [PublishedAuthoritativeState.arrivalSequences]。
 * @property result 終局結果。
 * @property attachment [MatchResultFactSink.capture] 在採用之前回傳的資料，由接收者決定內容與是否可變。擷取丟錯時為 null。
 */
data class MatchResultFact(
    val sequence: Long,
    val loadGeneration: Long,
    val venueId: Uuid,
    val arrivalSequence: Long,
    val result: MatchResult,
    val attachment: Any?,
)
