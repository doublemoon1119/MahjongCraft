package com.doublemoon1119.mahjongcraft.flow.server.room

import com.doublemoon1119.mahjongcraft.ai.BuiltInAiStrategyKeys
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.testing.logic.config.FakeMahjongRuleConfig
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.uuid.Uuid

/** 驗證讀檔時，房間與對局裡不適用規則的 AI 策略換成預設策略。 */
class RoomAiStrategiesTest {
    /** 只有規則 1 能使用 `test:one`。 */
    private val strategies = testRoomAiStrategies("test:any", ruleBoundKeys = mapOf("test:one" to setOf("test:rule_1")))

    /** 不適用的策略換成預設策略，沒有登記的策略保留。 */
    @Test
    fun `loaded rooms and games keep only strategies their rule can use`() {
        val (bound, any, missing) = List(3) { Uuid.random() }
        val keys = mapOf(bound to "test:one", any to "test:any", missing to "test:missing")
        val expected = mapOf(bound to BuiltInAiStrategyKeys.BEGINNER, any to "test:any", missing to "test:missing")
        val host = Uuid.random()
        val room = Room(
            id = Uuid.random(),
            hostId = host,
            gameConfig = GameConfig(FakeMahjongRuleConfig(minimumWinConstraint = 2)),
            playerIds = listOf(host, bound, any, missing),
            aiPlayerStrategyKeys = keys,
        )
        val seats = listOf(host, bound, any, missing).zip(Wind.entries) { id, wind -> FakeMahjongPlayerFactory.create(wind).copy(id = id) }
        val table = FakeTableStateFactory.create(players = seats, config = FakeMahjongRuleConfig(minimumWinConstraint = 2))
        val game = Game(tableState = table, flowConfig = GameFlowConfig(), aiPlayerStrategyKeys = keys)

        val loaded = strategies.withUsableStrategies(AuthoritativeStateSnapshot(rooms = mapOf(room.id to room), games = mapOf(game.id to game)))

        assertEquals(expected, loaded.rooms.getValue(room.id).aiPlayerStrategyKeys)
        assertEquals(expected, loaded.games.getValue(game.id).aiPlayerStrategyKeys)
    }

    /** 沒有需要更換的策略時，權威狀態原樣使用。 */
    @Test
    fun `a state whose strategies are all usable is not copied`() {
        val (host, ai) = List(2) { Uuid.random() }
        val room = Room(
            id = Uuid.random(),
            hostId = host,
            gameConfig = GameConfig(FakeMahjongRuleConfig(minimumWinConstraint = 1)),
            playerIds = listOf(host, ai),
            aiPlayerStrategyKeys = mapOf(ai to "test:one"),
        )
        val state = AuthoritativeStateSnapshot(rooms = mapOf(room.id to room), games = emptyMap())

        assertSame(state, strategies.withUsableStrategies(state))
    }
}
