package com.doublemoon1119.mahjongcraft.flow.server.game.history

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryOutboxEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.Wind
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** [HistoryResultProjector] 的終局結果投影測試。 */
class HistoryResultProjectorTest {
    /** 名次照終局事實記下的結果，不依分數或規則重新排名；同分時也一樣。 */
    @Test
    fun `final ranks come from the completion fact`() {
        val table = tableWithScores(1000, 1000)
        val (first, second) = table.players
        val result = HistoryResultProjector.project(
            events = events(
                table = table,
                scores = table.players.associate { it.id to it.score },
                ranks = mapOf(first.id to 2, second.id to 1),
            ),
        )

        assertEquals(2, result.first { it.playerId == first.id }.finalRank)
        assertEquals(1, result.first { it.playerId == second.id }.finalRank)
    }

    /** 結果依開局玩家列出，分數取自終局事實。 */
    @Test
    fun `final scores come from the completion fact`() {
        val first = tableWithScores(1000, 1000)
        val second = first.copy(players = first.players.mapIndexed { index, player -> player.copy(score = if (index == 0) 3000 else 1000) })
        val matchId = Uuid.random()
        val result = HistoryResultProjector.project(
            events = listOf(
                event(matchId, 1, HistoryFact.MatchStarted(first, GameFlowConfig(), emptyMap())),
                event(matchId, 2, HistoryFact.RoundStarted(second)),
                event(
                    matchId = matchId,
                    sequence = 3,
                    fact = HistoryFact.MatchCompleted(
                        reasonId = "test:completed",
                        finalScoresByPlayerId = second.players.associate { it.id to it.score },
                        finalRanksByPlayerId = second.players.mapIndexed { index, player -> player.id to index + 1 }.toMap(),
                    ),
                ),
            ),
        )

        assertEquals(3000, result.first { it.playerId == second.players[0].id }.finalScore)
    }

    /** 終局事實缺少某位玩家的分數或名次時，該欄為 null，不回退使用桌況。 */
    @Test
    fun `missing final values stay unknown`() {
        val table = tableWithScores(1000, 2000)
        val result = HistoryResultProjector.project(
            events = events(table, mapOf(table.players[0].id to 1000), mapOf(table.players[0].id to 2)),
        )

        assertNull(result.first { it.playerId == table.players[1].id }.finalScore)
        assertNull(result.first { it.playerId == table.players[1].id }.finalRank)
    }

    /** 缺少終局事件時不產生投影。 */
    @Test
    fun `missing match completion returns empty projection`() {
        assertEquals(emptyList(), HistoryResultProjector.project(emptyList()))
    }

    /**
     * 建立包含兩位玩家的測試桌況。
     *
     * @param firstScore 起家東位玩家分數。
     * @param secondScore 起家南位玩家分數。
     * @return 指定分數的兩人測試桌況。
     */
    private fun tableWithScores(firstScore: Int, secondScore: Int): TableState = FakeRiichiTableStateFactory.create(
        config = RiichiRuleConfig(),
        players = listOf(
            FakeMahjongPlayerFactory.create().copy(score = firstScore),
            FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH).copy(score = secondScore),
        ),
    )

    /**
     * 建立開局與終局事件。
     *
     * @param table 開局桌況。
     * @param scores 終局分數對照表。
     * @param ranks 終局名次對照表。
     * @return 同一場次的開局與終局事件。
     */
    private fun events(table: TableState, scores: Map<Uuid, Int>, ranks: Map<Uuid, Int>): List<HistoryOutboxEvent> {
        val matchId = Uuid.random()
        return listOf(
            event(matchId, 1, HistoryFact.MatchStarted(table, GameFlowConfig(), emptyMap())),
            event(matchId, 2, HistoryFact.MatchCompleted("test:completed", scores, ranks)),
        )
    }

    /**
     * 建立測試用歷史事件。
     *
     * @param matchId 場次識別碼。
     * @param sequence 事件序號，同時用作測試時間戳記。
     * @param fact 事件攜帶的事實。
     * @return 第一局的測試事件。
     */
    private fun event(matchId: Uuid, sequence: Long, fact: HistoryFact): HistoryOutboxEvent = HistoryOutboxEvent(
        matchId = matchId,
        venueId = Uuid.random(),
        roundNumber = 1,
        sequence = sequence,
        occurredAtEpochMillis = sequence,
        actorPlayerId = null,
        fact = fact,
    )
}
