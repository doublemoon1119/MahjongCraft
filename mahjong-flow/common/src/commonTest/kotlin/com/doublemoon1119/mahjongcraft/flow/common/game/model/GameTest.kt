package com.doublemoon1119.mahjongcraft.flow.common.game.model

import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** [Game] 的流程 runtime 狀態測試。 */
class GameTest {
    /** 建立遊戲時應依設定為所有玩家初始化剩餘保留思考時間。 */
    @Test
    fun `game initializes reserve time for every player`() {
        val playerIds = listOf(Uuid.random(), Uuid.random())
        val game = Game(
            tableState = FakeTableStateFactory.create(
                players = playerIds.map { FakeMahjongPlayerFactory.create(id = it) },
            ),
            flowConfig = GameFlowConfig(timeControl = ActionTimeControl.Custom(base = 5.seconds, reserve = 37.seconds)),
        )

        assertEquals(playerIds.associateWith { 37_000.milliseconds }, game.remainingReserveByPlayerId)
    }

    /** 剩餘保留思考時間必須完整對應目前遊戲的玩家集合。 */
    @Test
    fun `game rejects incomplete reserve time state`() {
        val playerId = Uuid.random()
        val tableState = FakeTableStateFactory.create(
            players = listOf(FakeMahjongPlayerFactory.create(id = playerId)),
        )

        assertFailsWith<IllegalArgumentException> {
            Game(tableState, GameFlowConfig(), remainingReserveByPlayerId = emptyMap())
        }
    }

    /** 剩餘保留思考時間與中斷的基本思考時間不得是無限長。 */
    @Test
    fun `game rejects infinite decision time`() {
        val playerId = Uuid.random()
        val tableState = FakeTableStateFactory.create(
            players = listOf(FakeMahjongPlayerFactory.create(id = playerId)),
        )

        assertFailsWith<IllegalArgumentException> {
            Game(tableState, GameFlowConfig(), remainingReserveByPlayerId = mapOf(playerId to Duration.INFINITE))
        }
        assertFailsWith<IllegalArgumentException> {
            InterruptedDecisionBase(decision(Uuid.random()), Duration.INFINITE)
        }
    }

    /** 保存的基本思考時間須屬於這一場的決策與這場遊戲的玩家。 */
    @Test
    fun `game rejects interrupted base time of another match or player`() {
        val playerId = Uuid.random()
        val tableState = FakeTableStateFactory.create(
            players = listOf(FakeMahjongPlayerFactory.create(id = playerId)),
        )
        val matchId = Uuid.random()
        val saved = InterruptedDecisionBase(decision(matchId), 1.seconds)

        Game(tableState, GameFlowConfig(), matchId = matchId, interruptedBaseByPlayerId = mapOf(playerId to saved))
        assertFailsWith<IllegalArgumentException> {
            Game(tableState, GameFlowConfig(), matchId = Uuid.random(), interruptedBaseByPlayerId = mapOf(playerId to saved))
        }
        assertFailsWith<IllegalArgumentException> {
            Game(tableState, GameFlowConfig(), matchId = matchId, interruptedBaseByPlayerId = mapOf(Uuid.random() to saved))
        }
    }

    /** 剩餘保留思考時間不得為負數。 */
    @Test
    fun `game rejects negative reserve time`() {
        val playerId = Uuid.random()
        val tableState = FakeTableStateFactory.create(
            players = listOf(FakeMahjongPlayerFactory.create(id = playerId)),
        )

        assertFailsWith<IllegalArgumentException> {
            Game(tableState, GameFlowConfig(), remainingReserveByPlayerId = mapOf(playerId to (-1).milliseconds))
        }
        assertFailsWith<IllegalArgumentException> {
            InterruptedDecisionBase(decision(Uuid.random()), (-1).milliseconds)
        }
    }

    /** 本局自動操作狀態接受遊戲玩家與合法 namespaced control ID。 */
    @Test
    fun `game accepts round automatic controls for game players`() {
        val playerId = Uuid.random()
        val game = Game(
            tableState = FakeTableStateFactory.create(
                players = listOf(FakeMahjongPlayerFactory.create(id = playerId)),
            ),
            flowConfig = GameFlowConfig(),
            enabledAutomaticControlIdsByPlayerId = mapOf(playerId to setOf("example:auto_action")),
        )

        assertEquals(setOf("example:auto_action"), game.enabledAutomaticControlIdsByPlayerId.getValue(playerId))
    }

    /** 本局自動操作狀態不得索引遊戲以外的玩家。 */
    @Test
    fun `game rejects automatic controls for unknown players`() {
        val tableState = FakeTableStateFactory.create()

        assertFailsWith<IllegalArgumentException> {
            Game(
                tableState = tableState,
                flowConfig = GameFlowConfig(),
                enabledAutomaticControlIdsByPlayerId = mapOf(Uuid.random() to setOf("example:auto_action")),
            )
        }
    }

    /** 本局自動操作狀態拒絕無 namespace 的不穩定 ID。 */
    @Test
    fun `game rejects automatic controls without namespace`() {
        val playerId = Uuid.random()
        val tableState = FakeTableStateFactory.create(
            players = listOf(FakeMahjongPlayerFactory.create(id = playerId)),
        )

        val error = assertFailsWith<IllegalArgumentException> {
            Game(
                tableState = tableState,
                flowConfig = GameFlowConfig(),
                enabledAutomaticControlIdsByPlayerId = mapOf(playerId to setOf("auto_action")),
            )
        }

        assertTrue(error.message.orEmpty().contains("namespaced"))
    }

    /** 本局自動操作 revision 不得為負數。 */
    @Test
    fun `game rejects negative automatic control revision`() {
        assertFailsWith<IllegalArgumentException> {
            Game(
                tableState = FakeTableStateFactory.create(),
                flowConfig = GameFlowConfig(),
                automaticControlRevision = -1L,
            )
        }
    }

    /** AI 操控資訊由 Game 保存，只有登記的玩家會被視為 AI。 */
    @Test
    fun `game reports only registered players as ai`() {
        val humanId = Uuid.random()
        val aiId = Uuid.random()
        val game = Game(
            tableState = FakeTableStateFactory.create(
                players = listOf(FakeMahjongPlayerFactory.create(id = humanId), FakeMahjongPlayerFactory.create(id = aiId)),
            ),
            flowConfig = GameFlowConfig(),
            aiPlayerStrategyKeys = mapOf(aiId to "example:strategy"),
        )

        assertEquals(setOf(aiId), game.aiPlayerIds)
        assertTrue(game.isAi(aiId))
        assertTrue(!game.isAi(humanId))
    }

    /** AI 策略 key 不得索引遊戲以外的玩家。 */
    @Test
    fun `game rejects ai strategy keys for unknown players`() {
        assertFailsWith<IllegalArgumentException> {
            Game(
                tableState = FakeTableStateFactory.create(),
                flowConfig = GameFlowConfig(),
                aiPlayerStrategyKeys = mapOf(Uuid.random() to "example:strategy"),
            )
        }
    }

    /** AI 策略 key 不得為空白。 */
    @Test
    fun `game rejects blank ai strategy keys`() {
        val playerId = Uuid.random()

        assertFailsWith<IllegalArgumentException> {
            Game(
                tableState = FakeTableStateFactory.create(players = listOf(FakeMahjongPlayerFactory.create(id = playerId))),
                flowConfig = GameFlowConfig(),
                aiPlayerStrategyKeys = mapOf(playerId to " "),
            )
        }
    }

    /**
     * 建立一個自己回合的決策。
     *
     * @param matchId 場次。
     * @return 決策。
     */
    private fun decision(matchId: Uuid) = PlayerDecisionIdentity(
        matchId = matchId,
        roundSerial = 0,
        openingGeneration = 0L,
        phase = PlayerDecisionPhase.OWN_TURN,
        occasionId = null,
        ownTurnRevision = 0L,
    )
}
