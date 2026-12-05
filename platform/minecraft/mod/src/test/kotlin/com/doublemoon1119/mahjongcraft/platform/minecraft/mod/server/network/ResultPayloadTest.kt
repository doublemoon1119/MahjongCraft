package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network

import com.doublemoon1119.mahjongcraft.flow.common.game.model.MatchResult
import com.doublemoon1119.mahjongcraft.flow.common.game.model.MatchResultPlayer
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundResult
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundResultKind
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPlayer
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.MatchResultPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.MatchResultPlayerDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.RoundResultKindDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.RoundResultPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.RoundResultPlayerDto
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.bundledNetworkJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/** 驗證局結算與終局結果送給客戶端的正文內容、玩家順序，以及正文經過線路序列化後不變。 */
class ResultPayloadTest {
    /** 結算後第一名的真人玩家，坐在第二個座位。 */
    private val human = ScoreRankingPlayer(Uuid.random(), seatIndex = 1, isAi = false, previousScore = 25_000, currentScore = 43_000, previousRank = 2, currentRank = 1)

    /** 結算後第二名的 AI，坐在第一個座位。 */
    private val ai = ScoreRankingPlayer(Uuid.random(), seatIndex = 0, isAi = true, previousScore = 25_000, currentScore = 7_000, previousRank = 1, currentRank = 2)

    /** 對局所在的場地。 */
    private val venueId = Uuid.random()

    /** 局結算原樣帶出每位玩家結算前後的分數與名次，依固定座位排列，經過序列化後不變。 */
    @Test
    fun `a round payload carries the ranking values in seat order`() {
        val result = RoundResult(
            ruleModuleId = "mahjongcraft:riichi",
            outcomeId = "mahjongcraft:tsumo",
            kind = RoundResultKind.WIN,
            roundContinues = true,
            ranking = ScoreRankingPresentation(listOf(human, ai)),
        )

        val payload = roundResultPayload(venueId, result)

        assertEquals(
            expected = RoundResultPayloadDto(
                gameId = venueId.toString(),
                ruleModuleId = "mahjongcraft:riichi",
                outcomeId = "mahjongcraft:tsumo",
                kind = RoundResultKindDto.WIN,
                roundContinues = true,
                players = listOf(
                    RoundResultPlayerDto(ai.playerId.toString(), 0, true, 25_000, 7_000, 1, 2),
                    RoundResultPlayerDto(human.playerId.toString(), 1, false, 25_000, 43_000, 2, 1),
                ),
            ),
            actual = payload,
        )
        val json = bundledNetworkJson()
        assertEquals(payload, json.decodeFromString(RoundResultPayloadDto.serializer(), json.encodeToString(RoundResultPayloadDto.serializer(), payload)))
    }

    /** 終局結果依最終名次排列，經過序列化後不變。 */
    @Test
    fun `a match payload lists players by final rank`() {
        val result = MatchResult(
            matchId = Uuid.random(),
            players = listOf(
                MatchResultPlayer(playerId = ai.playerId, isAi = true, finalScore = 7_000, rank = 2),
                MatchResultPlayer(playerId = human.playerId, isAi = false, finalScore = 43_000, rank = 1),
            ),
        )

        val payload = matchResultPayload(venueId, result)

        assertEquals(
            expected = MatchResultPayloadDto(
                gameId = venueId.toString(),
                players = listOf(
                    MatchResultPlayerDto(playerId = human.playerId.toString(), isAi = false, finalScore = 43_000, rank = 1),
                    MatchResultPlayerDto(playerId = ai.playerId.toString(), isAi = true, finalScore = 7_000, rank = 2),
                ),
            ),
            actual = payload,
        )
        val json = bundledNetworkJson()
        assertEquals(payload, json.decodeFromString(MatchResultPayloadDto.serializer(), json.encodeToString(MatchResultPayloadDto.serializer(), payload)))
    }
}
