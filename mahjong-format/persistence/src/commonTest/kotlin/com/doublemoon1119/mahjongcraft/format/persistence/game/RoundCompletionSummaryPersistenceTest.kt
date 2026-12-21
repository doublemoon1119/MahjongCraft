package com.doublemoon1119.mahjongcraft.format.persistence.game

import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toDomain
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.core.persistenceJson
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionSummary
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.logic.table.RoundTotal
import com.doublemoon1119.mahjongcraft.logic.table.RoundTotalPlayer
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionDirective
import com.doublemoon1119.mahjongcraft.logic.table.SettlementPaymentReason
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.uuid.Uuid

/** 驗證一局完成摘要保存的下一任莊家、分類與指定的連莊次數在存讀後不變。 */
class RoundCompletionSummaryPersistenceTest {
    /** 連莊、交給下一位與交給指定玩家三種結果都原樣存讀。 */
    @Test
    fun `every next dealer kind round-trips`() {
        val playerIds = List(3) { Uuid.random() }
        val directives = listOf(
            RoundTransitionDirective.RepeatDealer,
            RoundTransitionDirective.PassToNextSeat,
            RoundTransitionDirective.PassTo(playerIds[2]),
        )

        directives.forEach { directive ->
            val summary = RoundCompletionSummary(
                outcomeId = "test:win",
                classification = RoundCompletionClassification.WIN,
                beneficiaryPlayerIds = setOf(playerIds[2]),
                transitionDirective = directive,
                settledScoresByPlayerId = playerIds.associateWith { 25000 },
                nextComboCountOverride = null,
            )
            val encoded = persistenceJson.encodeToString(RoundCompletionSummaryPersistenceDto.serializer(), summary.toPersistenceDto())

            val decoded = persistenceJson.decodeFromString(RoundCompletionSummaryPersistenceDto.serializer(), encoded).toDomain()

            assertEquals(summary, decoded)
        }
    }

    /** 規則自訂的結算狀態與收付原因原樣存讀，原因保留規則給的順序。 */
    @Test
    fun `settlement statuses and payment reasons round-trip`() {
        val playerIds = List(3) { Uuid.random() }
        val summary = RoundCompletionSummary(
            outcomeId = "test:draw",
            classification = RoundCompletionClassification.EXHAUSTIVE_DRAW,
            beneficiaryPlayerIds = setOf(playerIds[0]),
            transitionDirective = RoundTransitionDirective.RepeatDealer,
            settledScoresByPlayerId = playerIds.associateWith { 25000 },
            nextComboCountOverride = null,
            settlementStatusIdsByPlayerId = mapOf(playerIds[2] to "test:pig"),
            paymentReasonsByPlayerId = mapOf(
                playerIds[0] to listOf(SettlementPaymentReason("test:check", 16), SettlementPaymentReason("test:refund", -4)),
                playerIds[2] to listOf(SettlementPaymentReason("test:refund", 4), SettlementPaymentReason("test:check", -16)),
            ),
        )
        val encoded = persistenceJson.encodeToString(RoundCompletionSummaryPersistenceDto.serializer(), summary.toPersistenceDto())

        val decoded = persistenceJson.decodeFromString(RoundCompletionSummaryPersistenceDto.serializer(), encoded).toDomain()

        assertEquals(summary, decoded)
    }

    /** 整局合計連同每位玩家的起點分數、最後分數與依先後列出的收付原樣存讀。 */
    @Test
    fun `the round total round-trips`() {
        val playerIds = List(3) { Uuid.random() }
        val summary = RoundCompletionSummary(
            outcomeId = "test:draw",
            classification = RoundCompletionClassification.EXHAUSTIVE_DRAW,
            beneficiaryPlayerIds = emptySet(),
            transitionDirective = RoundTransitionDirective.RepeatDealer,
            settledScoresByPlayerId = mapOf(playerIds[0] to 25008, playerIds[1] to 24990, playerIds[2] to 25002),
            nextComboCountOverride = null,
            roundTotal = RoundTotal(
                players = listOf(
                    RoundTotalPlayer(playerIds[0], 25000, 25008, listOf(SettlementPaymentReason("test:win", 8))),
                    RoundTotalPlayer(playerIds[1], 25000, 24990, listOf(SettlementPaymentReason("test:win", -8), SettlementPaymentReason("test:kan", -2))),
                    RoundTotalPlayer(playerIds[2], 25000, 25002, emptyList()),
                ),
            ),
        )
        val encoded = persistenceJson.encodeToString(RoundCompletionSummaryPersistenceDto.serializer(), summary.toPersistenceDto())

        val decoded = persistenceJson.decodeFromString(RoundCompletionSummaryPersistenceDto.serializer(), encoded).toDomain()

        assertEquals(summary, decoded)
    }

    /** 強制結束的摘要連同指定與沒有指定的連莊次數原樣存讀。 */
    @Test
    fun `forced round end summaries round-trip with and without a combo override`() {
        val playerIds = List(3) { Uuid.random() }

        listOf(null, 0, 12).forEach { override ->
            val summary = RoundCompletionSummary(
                outcomeId = RoundConclusion.ForcedEnd.OUTCOME_ID,
                classification = RoundCompletionClassification.FORCED_END,
                beneficiaryPlayerIds = emptySet(),
                transitionDirective = RoundTransitionDirective.RepeatDealer,
                settledScoresByPlayerId = playerIds.associateWith { 25000 },
                nextComboCountOverride = override,
            )
            val encoded = persistenceJson.encodeToString(RoundCompletionSummaryPersistenceDto.serializer(), summary.toPersistenceDto())

            val decoded = persistenceJson.decodeFromString(RoundCompletionSummaryPersistenceDto.serializer(), encoded).toDomain()

            assertEquals(summary, decoded)
        }
    }

    /** 保存的摘要缺少指定連莊次數的欄位時不讀。 */
    @Test
    fun `summaries without the combo override field are rejected`() {
        val playerId = Uuid.random()
        val encoded = persistenceJson.encodeToString(
            serializer = RoundCompletionSummaryPersistenceDto.serializer(),
            value = RoundCompletionSummary(
                outcomeId = "test:win",
                classification = RoundCompletionClassification.WIN,
                beneficiaryPlayerIds = setOf(playerId),
                transitionDirective = RoundTransitionDirective.RepeatDealer,
                settledScoresByPlayerId = mapOf(playerId to 25000),
                nextComboCountOverride = null,
            ).toPersistenceDto(),
        )
        val withoutField = persistenceJson.parseToJsonElement(encoded).jsonObject.let { JsonObject(it - "nextComboCountOverride") }

        assertFailsWith<SerializationException> {
            persistenceJson.decodeFromJsonElement(RoundCompletionSummaryPersistenceDto.serializer(), withoutField)
        }
    }

    /** 不是強制結束的摘要帶著指定的連莊次數時不讀。 */
    @Test
    fun `non-forced summaries with a combo override are rejected`() {
        val playerId = Uuid.random()
        val dto = RoundCompletionSummaryPersistenceDto(
            outcomeId = "test:draw",
            classification = RoundCompletionClassificationPersistenceDto.ABORTIVE_DRAW,
            beneficiaryPlayerIds = emptySet(),
            responsiblePlayerIds = emptySet(),
            transitionDirective = RoundTransitionDirective.RepeatDealer.toPersistenceDto(),
            settledScoresByPlayerId = mapOf(playerId.toString() to 25000),
            nextComboCountOverride = 3,
            settlementStatusIdsByPlayerId = emptyMap(),
            paymentReasonsByPlayerId = emptyMap(),
            roundTotal = null,
        )

        assertFailsWith<IllegalArgumentException> { dto.toDomain() }
    }
}
