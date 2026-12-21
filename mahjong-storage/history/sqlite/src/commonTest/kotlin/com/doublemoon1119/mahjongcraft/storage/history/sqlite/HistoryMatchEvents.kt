package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryOutboxEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDiscardPile
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlin.uuid.Uuid

/**
 * 一場對局從開局、一局、終局到返回房間的完整事件序列。
 *
 * @param matchId 對局 ID。
 * @param tableId 牌桌 ID。
 * @return 依序排列的場次與牌局事件。
 */
internal fun completeMatchEvents(matchId: Uuid, tableId: Uuid): List<HistoryOutboxEvent> {
    val table = FakeRiichiTableStateFactory.create(
        id = tableId,
        players = listOf(
            FakeMahjongPlayerFactory.create(Wind.EAST, discardPile = RiichiDiscardPile()),
            FakeMahjongPlayerFactory.create(Wind.SOUTH, discardPile = RiichiDiscardPile()),
            FakeMahjongPlayerFactory.create(Wind.WEST, discardPile = RiichiDiscardPile()),
            FakeMahjongPlayerFactory.create(Wind.NORTH, discardPile = RiichiDiscardPile()),
        ),
        config = RiichiRuleConfig(),
        roundNumber = 1,
    )
    val facts = listOf(
        HistoryFact.MatchStarted(table, GameFlowConfig(), emptyMap()),
        HistoryFact.RoundStarted(table),
        HistoryFact.MatchCompleted("test:complete", emptyMap(), emptyMap()),
        HistoryFact.ReturnedToRoom,
    )
    return facts.mapIndexed { index, fact ->
        HistoryOutboxEvent(
            matchId = matchId,
            venueId = tableId,
            roundNumber = 1,
            sequence = index + 1L,
            transactionFirstSequence = index + 1L,
            occurredAtEpochMillis = (index + 1L) * 100,
            actorPlayerId = null,
            fact = fact,
        )
    }
}
