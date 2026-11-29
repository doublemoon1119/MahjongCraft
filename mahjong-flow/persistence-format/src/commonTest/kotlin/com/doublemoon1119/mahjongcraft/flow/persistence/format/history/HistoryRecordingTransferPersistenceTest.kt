package com.doublemoon1119.mahjongcraft.flow.persistence.format.history

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.internal.HistoryOutboxEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.history.internal.HistoryRecordingState
import com.doublemoon1119.mahjongcraft.flow.common.game.history.internal.HistoryRecordingTransfer
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.bundledPersistenceRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.failOnSkippedHistoryEvent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證隔離歷史轉移 metadata 可完整持久化並還原。 */
class HistoryRecordingTransferPersistenceTest {
    /** 轉移場地、最近完整批次與完成旗標經 DTO 及 JSON 往返後保持一致。 */
    @Test
    fun `history transfer metadata round trips through mapper and JSON`() {
        val matchId = Uuid.random()
        val venueId = Uuid.random()
        val event = HistoryOutboxEvent(
            matchId = matchId,
            venueId = venueId,
            roundNumber = 1,
            sequence = 1L,
            occurredAtEpochMillis = 123L,
            actorPlayerId = null,
            fact = HistoryFact.ReturnedToRoom,
        )
        val state = HistoryRecordingState(
            nextSequenceByMatchId = mapOf(matchId to 2L),
            transfersByMatchId = mapOf(
                pair = matchId to HistoryRecordingTransfer(
                    venueId = venueId,
                    lastAcceptedBatch = listOf(event),
                    matchCompleted = true,
                ),
            ),
        )
        val mapper = HistoryRecordingPersistenceMapper(bundledPersistenceRegistries())

        val dto = mapper.encode(state, failOnSkippedHistoryEvent)
        val encoded = Json.encodeToString(HistoryRecordingPersistenceDto.serializer(), dto)
        val decodedDto = Json.decodeFromString(HistoryRecordingPersistenceDto.serializer(), encoded)

        assertTrue(encoded.contains("transfersByMatchId"))
        assertEquals(state, mapper.decode(decodedDto, failOnSkippedHistoryEvent))
    }

    /** 轉移批次有無法解碼的事件時仍能載入：場地與完成旗標照常還原，批次改為空清單並回報略過的事件。 */
    @Test
    fun `an unreadable transfer batch does not block loading`() {
        val matchId = Uuid.random()
        val venueId = Uuid.random()
        val event = HistoryOutboxEvent(
            matchId = matchId,
            venueId = venueId,
            roundNumber = 1,
            sequence = 7L,
            occurredAtEpochMillis = 123L,
            actorPlayerId = null,
            fact = HistoryFact.ReturnedToRoom,
        )
        val state = HistoryRecordingState(
            nextSequenceByMatchId = mapOf(matchId to 8L),
            transfersByMatchId = mapOf(matchId to HistoryRecordingTransfer(venueId, listOf(event), matchCompleted = true)),
        )
        val mapper = HistoryRecordingPersistenceMapper(bundledPersistenceRegistries())
        val dto = mapper.encode(state, failOnSkippedHistoryEvent)
        val unreadable = dto.copy(
            transfersByMatchId = dto.transfersByMatchId.mapValues { (_, transfer) ->
                transfer.copy(lastAcceptedBatch = transfer.lastAcceptedBatch.map { it.withField("actorPlayerId", JsonPrimitive("not-a-player-id")) })
            },
        )
        val skipped = mutableListOf<Pair<Uuid, Long?>>()

        val restored = mapper.decode(unreadable) { id, sequence, _ -> skipped += id to sequence }

        assertEquals(HistoryRecordingTransfer(venueId, emptyList(), matchCompleted = true), restored.transfersByMatchId.getValue(matchId))
        assertEquals(listOf<Pair<Uuid, Long?>>(matchId to 7L), skipped)
    }

    /** 批次事件的欄位格式錯誤（序號不是數字）時，整份 JSON 照常讀入，批次改為空清單並回報讀不出序號的事件。 */
    @Test
    fun `a transfer batch event with a malformed field does not block decoding the saved state`() {
        val matchId = Uuid.random()
        val venueId = Uuid.random()
        val state = HistoryRecordingState(
            nextSequenceByMatchId = mapOf(matchId to 8L),
            transfersByMatchId = mapOf(matchId to HistoryRecordingTransfer(venueId, listOf(event(matchId, venueId)), matchCompleted = false)),
        )
        val mapper = HistoryRecordingPersistenceMapper(bundledPersistenceRegistries())
        val dto = mapper.encode(state, failOnSkippedHistoryEvent)
        val malformed = dto.copy(
            transfersByMatchId = dto.transfersByMatchId.mapValues { (_, transfer) ->
                transfer.copy(lastAcceptedBatch = transfer.lastAcceptedBatch.map { it.withField("sequence", JsonPrimitive("seven")) })
            },
        )
        val encoded = Json.encodeToString(HistoryRecordingPersistenceDto.serializer(), malformed)
        val skipped = mutableListOf<Pair<Uuid, Long?>>()

        val restored = mapper.decode(Json.decodeFromString(HistoryRecordingPersistenceDto.serializer(), encoded)) { id, sequence, _ ->
            skipped += id to sequence
        }

        assertEquals(HistoryRecordingTransfer(venueId, emptyList(), matchCompleted = false), restored.transfersByMatchId.getValue(matchId))
        assertEquals(listOf<Pair<Uuid, Long?>>(matchId to null), skipped)
    }

    /** 轉移索引的場次鍵只差大小寫時會解析成同一場，拒絕載入而不是合併成一筆。 */
    @Test
    fun `transfer keys that differ only in letter case are rejected`() {
        val matchId = Uuid.parse("0000000a-0000-4000-8000-00000000000b")
        val venueId = Uuid.random()
        val transfer = HistoryRecordingTransferPersistenceDto(venueId.toString(), lastAcceptedBatch = emptyList(), matchCompleted = false)

        assertFailsWith<IllegalArgumentException> {
            HistoryRecordingPersistenceDto.EMPTY.copy(
                transfersByMatchId = mapOf(matchId.toString() to transfer, matchId.toString().uppercase() to transfer),
            )
        }
    }

    /**
     * 建立一筆屬於指定場次的歷史事件。
     *
     * @param matchId 事件所屬場次。
     * @param venueId 事件所屬場地。
     * @return 序號為 7 的事件。
     */
    private fun event(matchId: Uuid, venueId: Uuid) = HistoryOutboxEvent(
        matchId = matchId,
        venueId = venueId,
        roundNumber = 1,
        sequence = 7L,
        occurredAtEpochMillis = 123L,
        actorPlayerId = null,
        fact = HistoryFact.ReturnedToRoom,
    )

    /**
     * 取代 JSON 物件中的一個欄位。
     *
     * @param name 欄位名稱。
     * @param value 新的值。
     * @return 取代後的物件。
     */
    private fun JsonElement.withField(name: String, value: JsonElement): JsonElement = JsonObject(jsonObject + (name to value))
}
