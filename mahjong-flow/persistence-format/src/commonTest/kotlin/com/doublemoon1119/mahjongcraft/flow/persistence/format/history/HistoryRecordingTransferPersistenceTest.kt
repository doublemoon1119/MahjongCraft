package com.doublemoon1119.mahjongcraft.flow.persistence.format.history

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.internal.HistoryOutboxEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.history.internal.HistoryRecordingState
import com.doublemoon1119.mahjongcraft.flow.common.game.history.internal.HistoryRecordingTransfer
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.bundledPersistenceRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.failOnSkippedHistoryEvent
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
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
                transfer.copy(lastAcceptedBatch = transfer.lastAcceptedBatch.map { it.copy(actorPlayerId = "not-a-player-id") })
            },
        )
        val skipped = mutableListOf<Pair<Uuid, Long>>()

        val restored = mapper.decode(unreadable) { id, sequence, _ -> skipped += id to sequence }

        assertEquals(HistoryRecordingTransfer(venueId, emptyList(), matchCompleted = true), restored.transfersByMatchId.getValue(matchId))
        assertEquals(listOf(matchId to 7L), skipped)
    }
}
