package com.doublemoon1119.mahjongcraft.flow.server.state

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.CommittedGameFacts
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.InterruptedDecisionBase
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionIdentity
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionPhase
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundPlayerActivity
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionStep
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionWinOutcome
import com.doublemoon1119.mahjongcraft.flow.common.room.model.RoomAdmissionState
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.state.result.CommittedFactsListener
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionSummary
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionDirective
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.logic.table.Wind
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.testMatchSeed
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** 驗證對局身分（開局世代與決策修訂）的指定規則，以及權威狀態提交如何套用。 */
class GameIdentityAssignmentTest {

    /** 新的一場從 `0` 起算，寫入端帶來的決策修訂被忽略。 */
    @Test
    fun `a new match starts at revision zero`() {
        val candidate = baseGame().copy(decisionRevision = 7L)

        assertEquals(0L, assignGameIdentity(previous = null, candidate = candidate).decisionRevision)
        val otherMatch = baseGame().copy(decisionRevision = 4L)
        assertEquals(0L, assignGameIdentity(previous = otherMatch, candidate = candidate).decisionRevision)
    }

    /** 新的一場的開局世代必須為 `0`。 */
    @Test
    fun `a new match must start at opening generation zero`() {
        assertFailsWith<IllegalStateException> { assignGameIdentity(previous = null, candidate = baseGame().copy(openingGeneration = 1L)) }
    }

    /** 每一項決策依據單獨改變時，決策修訂都加一。 */
    @Test
    fun `each decision basis change advances the revision by one`() {
        val previous = baseGame().copy(decisionRevision = 3L)
        decisionBasisChanges(previous).forEach { (name, change) ->
            val candidate = change(previous)

            assertEquals(4L, assignGameIdentity(previous, candidate).decisionRevision, name)
        }
    }

    /** 只改不屬於決策依據的欄位時，決策修訂不變。 */
    @Test
    fun `other changes keep the revision`() {
        val previous = baseGame().copy(decisionRevision = 3L)
        val playerId = previous.tableState.players.first().id
        val changes = listOf<Pair<String, (Game) -> Game>>(
            "reserve" to { it.copy(remainingReserveByPlayerId = it.remainingReserveByPlayerId.mapValues { 1.seconds }) },
            "interrupted base" to {
                val decision = PlayerDecisionIdentity(
                    matchId = it.matchId,
                    roundSerial = 0,
                    openingGeneration = 0L,
                    phase = PlayerDecisionPhase.OWN_TURN,
                    occasionId = null,
                    ownTurnRevision = 3L,
                )
                it.copy(interruptedBaseByPlayerId = mapOf(playerId to InterruptedDecisionBase(decision, 2.seconds)))
            },
            "offline pause" to { it.copy(offlinePauseElapsed = 5.seconds) },
            "round activity" to { it.copy(roundActivity = RoundPlayerActivity(activePlayerIds = setOf(playerId))) },
            "inactive streak" to { it.copy(inactiveRoundStreak = 2) },
            "automatic controls" to {
                it.copy(enabledAutomaticControlIdsByPlayerId = mapOf(playerId to setOf("test:auto")), automaticControlRevision = 1L)
            },
            "room admission" to { it.copy(roomAdmission = RoomAdmissionState()) },
            "flow config" to { it.copy(flowConfig = it.flowConfig.copy(ruleDecision = RuleDecisionConfig(30.seconds))) },
            "match end reason" to { it.copy(matchEndReasonId = "test:end") },
            "hand order" to { game -> game.withHand(playerId) { hand -> hand.copy(tiles = hand.tiles.reversed()) } },
            "written revision" to { it.copy(decisionRevision = 99L) },
        )
        changes.forEach { (name, change) ->
            assertEquals(3L, assignGameIdentity(previous, change(previous)).decisionRevision, name)
        }
        val reordered = previous.withHand(playerId) { hand -> hand.copy(tiles = hand.tiles.reversed()) }
        assertSame(reordered, assignGameIdentity(previous, reordered), "The committed hand keeps the new order")
    }

    /** 手牌只有排列不同時沿用修訂；同一張牌換了內容、換成另一張牌或剛摸的牌改變時加一。 */
    @Test
    fun `hand changes beyond tile order advance the revision`() {
        val previous = baseGame().copy(decisionRevision = 3L)
        val playerId = previous.tableState.players.last().id
        val changes = listOf<Pair<String, (Hand) -> Hand>>(
            "same id new tile" to { hand -> hand.copy(tiles = listOf(hand.tiles.first().copy(tile = Tile.Honor.West)) + hand.tiles.drop(1)) },
            "different tile id" to { hand -> hand.copy(tiles = listOf(hand.tiles.first().copy(id = Uuid.random())) + hand.tiles.drop(1)) },
            "drawn tile" to { hand -> hand.copy(tiles = hand.tiles.drop(1), lastDrawn = hand.tiles.first()) },
        )
        changes.forEach { (name, change) ->
            assertEquals(4L, assignGameIdentity(previous, previous.withHand(playerId, change)).decisionRevision, name)
        }
    }

    /** 同一次提交改了好幾項決策依據時只加一。 */
    @Test
    fun `several changes in one commit advance the revision once`() {
        val previous = baseGame().copy(decisionRevision = 3L)
        val candidate = previous.copy(isMatchOver = true, pendingTransition = PendingGameTransition.ReturnToRoom, forcedAutoPlayPlayerIds = setOf(previous.tableState.players.first().id))

        assertEquals(4L, assignGameIdentity(previous, candidate).decisionRevision)
    }

    /** 規則選擇視窗以相同步驟重新開啟時也是新的決策。 */
    @Test
    fun `a rule decision reopened with the same step advances the revision`() {
        val game = baseGame()
        val step = confirmationStep(game.tableState.players.first().id)
        val previous = game.copy(pendingRuleDecision = PendingRuleDecision.open(step, RuleDecisionTiming.ROUND_START), decisionRevision = 3L)
        val reopened = previous.copy(pendingRuleDecision = PendingRuleDecision.open(step, RuleDecisionTiming.ROUND_START))

        assertEquals(4L, assignGameIdentity(previous, reopened).decisionRevision)
    }

    /** 同一場內開局世代只能沿用或加一，加一時決策修訂也加一。 */
    @Test
    fun `opening generation stays or advances by one`() {
        val previous = baseGame().copy(openingGeneration = 2L, decisionRevision = 3L)

        assertEquals(4L, assignGameIdentity(previous, previous.copy(openingGeneration = 3L)).decisionRevision)
        assertFailsWith<IllegalStateException> { assignGameIdentity(previous, previous.copy(openingGeneration = 4L)) }
        assertFailsWith<IllegalStateException> { assignGameIdentity(previous, previous.copy(openingGeneration = 1L)) }
        val lastGeneration = previous.copy(openingGeneration = Long.MAX_VALUE)
        assertEquals(4L, assignGameIdentity(lastGeneration, lastGeneration.copy(isMatchOver = true)).decisionRevision)
    }

    /** 決策修訂已達上限時，不需要加一的提交照常成功，需要加一的提交被拒絕。 */
    @Test
    fun `an exhausted revision rejects only commits that need a new revision`() {
        val previous = baseGame().copy(decisionRevision = Long.MAX_VALUE)

        assertEquals(Long.MAX_VALUE, assignGameIdentity(previous, previous.copy(inactiveRoundStreak = 1)).decisionRevision)
        assertFailsWith<IllegalStateException> { assignGameIdentity(previous, previous.copy(isMatchOver = true)) }
    }

    /** 提交時由 store 指定修訂，提交通知看到的也是已指定的對局；只改修訂的候選不造成寫入。 */
    @Test
    fun `the store assigns the revision before notifying`() = runTest {
        val store = AuthoritativeStateStore()
        val game = baseGame()
        store.load(AuthoritativeStateSnapshot(games = mapOf(game.id to game.copy(decisionRevision = 5L))))
        val notified = mutableListOf<CommittedGameFacts>()
        store.setCommittedFactsListener(
            listener = object : CommittedFactsListener {
                override fun onCommitted(sequence: Long, facts: CommittedGameFacts) {
                    notified += facts
                }

                override fun onReleased(sequence: Long) = Unit
            },
        )

        store.update { state ->
            AuthoritativeStateUpdate(state = state.copy(games = state.games.mapValues { it.value.copy(decisionRevision = 40L) }), result = Unit)
        }
        assertFalse(store.isDirty())
        assertEquals(5L, store.getGame(game.id)?.decisionRevision)

        store.update { state ->
            AuthoritativeStateUpdate(
                state = state.copy(games = state.games.mapValues { it.value.copy(isMatchOver = true) }),
                result = Unit,
                historyDraftsByVenueId = mapOf(game.id to listOf(HistoryEventDraft(actorPlayerId = null, fact = HistoryFact.ReturnedToRoom))),
            )
        }
        assertEquals(6L, store.getGame(game.id)?.decisionRevision)
        assertEquals(6L, notified.single().game?.decisionRevision)
    }

    /** 經由倉庫寫入只差決策修訂的對局時沒有提交：不建立牌譜事實、不通知，也不標記待保存。 */
    @Test
    fun `a repository candidate that differs only in its revision commits nothing`() = runTest {
        val store = AuthoritativeStateStore()
        val game = baseGame().copy(decisionRevision = 5L)
        store.load(AuthoritativeStateSnapshot(games = mapOf(game.id to game)))
        var notified = 0
        store.setCommittedFactsListener(
            listener = object : CommittedFactsListener {
                override fun onCommitted(sequence: Long, facts: CommittedGameFacts) {
                    notified++
                }

                override fun onReleased(sequence: Long) = Unit
            },
        )
        var historyCalls = 0

        GameRepositoryImpl(store) {}.updateGame(
            gameId = game.id,
            history = { _, _, _ ->
                historyCalls++
                listOf(HistoryEventDraft(actorPlayerId = null, fact = HistoryFact.ReturnedToRoom))
            },
        ) { current -> requireNotNull(current).copy(decisionRevision = 40L) to Unit }

        assertEquals(0, historyCalls)
        assertEquals(0, notified)
        assertFalse(store.isDirty())
        assertSame(game, store.getGame(game.id))
    }

    /** 任一對局身分不符規則時整筆提交被拒絕，其他對局與待保存標記都維持原狀。 */
    @Test
    fun `an invalid identity rejects the whole commit`() = runTest {
        val store = AuthoritativeStateStore(historyRecordingEnabled = true)
        val first = baseGame()
        val second = baseGame()
        store.update { state ->
            AuthoritativeStateUpdate(
                state = state.copy(games = mapOf(first.id to first, second.id to second)),
                result = Unit,
                historyDraftsByVenueId = mapOf(
                    pair = first.id to listOf(HistoryEventDraft(actorPlayerId = null, fact = HistoryFact.MatchStarted(first.tableState, first.flowConfig, emptyMap()))),
                ),
            )
        }
        store.markClean()
        val loaded = store.snapshot()
        var committed = 0
        store.setCommittedFactsListener(
            listener = object : CommittedFactsListener {
                override fun onCommitted(sequence: Long, facts: CommittedGameFacts) {
                    committed++
                }

                override fun onReleased(sequence: Long) = Unit
            },
        )

        assertFailsWith<IllegalStateException> {
            store.update { state ->
                AuthoritativeStateUpdate(
                    state = state.copy(
                        games = mapOf(
                            first.id to first.copy(isMatchOver = true),
                            second.id to second.copy(openingGeneration = 2L),
                        ),
                    ),
                    result = Unit,
                    historyDraftsByVenueId = mapOf(first.id to listOf(HistoryEventDraft(actorPlayerId = null, fact = HistoryFact.ReturnedToRoom))),
                )
            }
        }

        assertEquals(loaded, store.snapshot())
        assertFalse(store.isDirty())
        assertEquals(0, committed)
    }

    /** 載入存檔時保留存檔中的身分，不重新指定。 */
    @Test
    fun `loading keeps the saved identity`() = runTest {
        val store = AuthoritativeStateStore()
        val game = baseGame().copy(openingGeneration = 2L, decisionRevision = 9L)

        store.load(AuthoritativeStateSnapshot(games = mapOf(game.id to game)))

        assertSame(game, store.getGame(game.id))
    }

    /** 同一次載入期間，離開權威狀態的場次不能再出現：移除後插回、換成另一場再換回都被拒絕，狀態不變。 */
    @Test
    fun `a departed match cannot return in the same load generation`() = runTest {
        val store = AuthoritativeStateStore()
        val game = baseGame()
        store.put(game)
        store.update { state -> AuthoritativeStateUpdate(state.copy(games = state.games - game.id), Unit) }

        assertFailsWith<IllegalStateException> { store.put(game) }
        assertEquals(null, store.getGame(game.id))

        val next = baseGame().let { it.copy(tableState = it.tableState.copy(id = game.id)) }
        store.put(next)
        assertFailsWith<IllegalStateException> { store.put(game) }
        assertSame(next, store.getGame(game.id))
    }

    /** 場次不能移到另一個場地，即使同一筆交易移除了原本的場地；被拒後原本的場次照常提交。 */
    @Test
    fun `a match cannot move to another venue`() = runTest {
        val store = AuthoritativeStateStore()
        val game = baseGame()
        store.put(game)
        val moved = baseGame().copy(matchId = game.matchId)

        assertFailsWith<IllegalStateException> {
            store.update { state -> AuthoritativeStateUpdate(state.copy(games = state.games - game.id + (moved.id to moved)), Unit) }
        }
        assertSame(game, store.getGame(game.id))
        assertEquals(null, store.getGame(moved.id))

        val over = game.copy(isMatchOver = true)
        store.put(over)
        assertEquals(over.copy(decisionRevision = 1L), store.getGame(game.id))
    }

    /** 同一份狀態內兩個場地不能是同一場，包括同一筆交易同時開出同一個新場次，以及要載入的存檔。 */
    @Test
    fun `two venues cannot host the same match`() = runTest {
        val store = AuthoritativeStateStore()
        val first = baseGame()
        val second = baseGame().copy(matchId = first.matchId)

        assertFailsWith<IllegalArgumentException> {
            store.update { state -> AuthoritativeStateUpdate(state.copy(games = mapOf(first.id to first, second.id to second)), Unit) }
        }
        assertEquals(AuthoritativeStateSnapshot(), store.snapshot())
        assertFailsWith<IllegalArgumentException> { AuthoritativeStateSnapshot(games = mapOf(first.id to first, second.id to second)) }
    }

    /** 載入開始新的一代：之前離開的場次可以再出現。 */
    @Test
    fun `loading starts a generation where a departed match may return`() = runTest {
        val store = AuthoritativeStateStore()
        val game = baseGame()
        store.put(game)
        store.update { state -> AuthoritativeStateUpdate(state.copy(games = state.games - game.id), Unit) }

        store.load(AuthoritativeStateSnapshot())
        store.put(game)

        assertSame(game, store.getGame(game.id))
    }

    /** 載入內容準備失敗時什麼都不改：仍在的場次版本不變，已離開的場次仍不能回來。 */
    @Test
    fun `a failed load keeps the generation and its departed matches`() = runTest {
        var clockFails = false
        val clock = object : Clock {
            override fun now(): Instant = if (clockFails) error("Clock failed") else Clock.System.now()
        }
        val store = AuthoritativeStateStore(historyRecordingEnabled = true, historyClock = clock)
        val departed = baseGame()
        val live = baseGame()
        store.put(departed)
        store.put(live)
        store.update { state -> AuthoritativeStateUpdate(state.copy(games = state.games - departed.id), Unit) }
        val before = store.getGameVersioned(live.id)
        val source = AuthoritativeStateStore(historyRecordingEnabled = true)
        assertTrue(source.beginHistoryTransfer(baseGame()))
        val interrupted = source.snapshot()
        clockFails = true

        assertFailsWith<IllegalStateException> { store.load(interrupted) }

        assertEquals(before, store.getGameVersioned(live.id))
        val reuse = assertFailsWith<IllegalStateException> { store.put(departed) }
        assertTrue(reuse.message.orEmpty().contains("already used"), reuse.message)
    }

    /**
     * 列出每一項決策依據的單獨改變。
     *
     * @param game 改變前的對局。
     * @return 改變名稱與改變方式。
     */
    private fun decisionBasisChanges(game: Game): List<Pair<String, (Game) -> Game>> {
        val playerId = game.tableState.players.first().id
        val otherId = game.tableState.players.last().id
        return listOf<Pair<String, (Game) -> Game>>(
            "turn" to { it.copy(tableState = it.tableState.copy(currentPlayerIndex = 1)) },
            "phase" to { it.copy(tableState = it.tableState.copy(turnPhase = TurnPhase.AwaitingDiscard)) },
            "score" to { it.copy(tableState = it.tableState.copy(players = it.tableState.players.map { player -> player.copy(score = player.score + 1) })) },
            "rule decision" to { it.copy(pendingRuleDecision = PendingRuleDecision.open(confirmationStep(playerId), RuleDecisionTiming.ROUND_START)) },
            "pending transition" to { it.copy(pendingTransition = PendingGameTransition.AdvanceRound) },
            "match over" to { it.copy(isMatchOver = true) },
            "forced auto play" to { it.copy(forcedAutoPlayPlayerIds = setOf(playerId)) },
            "ai strategy" to { it.copy(aiPlayerStrategyKeys = mapOf(otherId to "test:ai")) },
            "round completion" to {
                it.copy(
                    roundCompletion = RoundCompletionSummary(
                        outcomeId = "test:exhaustive",
                        classification = RoundCompletionClassification.EXHAUSTIVE_DRAW,
                        beneficiaryPlayerIds = emptySet(),
                        transitionDirective = RoundTransitionDirective.PassToNextSeat,
                        settledScoresByPlayerId = it.tableState.players.associate { player -> player.id to player.score },
                        nextComboCountOverride = null,
                    ),
                )
            },
            "rule decision win" to {
                it.copy(
                    ruleDecisionWin = RuleDecisionWinOutcome(
                        outcomeId = "test:win",
                        winnerPlayerIds = setOf(playerId),
                        responsiblePlayerIds = emptySet(),
                        winningTileId = Uuid.random(),
                        revealsWinnerHands = true,
                    ),
                )
            },
            "opening generation" to { it.copy(openingGeneration = it.openingGeneration + 1L) },
        ).also { changes ->
            changes.forEach { (name, change) -> check(change(game) != game) { "Change $name must differ" } }
        }
    }

    /** 用於比較的兩人對局，每位玩家有三張立牌。 */
    private fun baseGame(): Game {
        val players = listOf(Wind.EAST, Wind.SOUTH).map { wind ->
            FakeMahjongPlayerFactory.create(
                initialSeat = wind,
                hand = Hand(tiles = listOf(Tile.Honor.Red, Tile.Honor.East, Tile.Honor.North).map { IdentifiedTile(Uuid.random(), it) }),
            )
        }
        return Game(tableState = FakeTableStateFactory.create(players = players), flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0))
    }

    /**
     * 改寫 [playerId] 的手牌。
     *
     * @param playerId 玩家識別碼。
     * @param change 手牌的改寫方式。
     * @return 改寫後的對局。
     */
    private fun Game.withHand(playerId: Uuid, change: (Hand) -> Hand): Game = copy(
        tableState = tableState.copy(
            players = tableState.players.map { player: MahjongPlayer -> if (player.id == playerId) player.copy(hand = change(player.hand)) else player },
        ),
    )

    /**
     * 只需要 [playerId] 確認的規則選擇步驟。
     *
     * @param playerId 參與的玩家。
     * @return 選擇步驟。
     */
    private fun confirmationStep(playerId: Uuid): RuleDecisionStep = RuleDecisionStep(
        stepId = "test:confirm",
        stepIndex = 0,
        inputSpecsByPlayerId = mapOf(playerId to RuleDecisionInputSpec.Confirmation),
    )

    /**
     * 以一般提交把 [game] 放進它的場地。
     *
     * @param game 要放入的對局。
     */
    private suspend fun AuthoritativeStateStore.put(game: Game) {
        update { state -> AuthoritativeStateUpdate(state.copy(games = state.games + (game.id to game)), Unit) }
    }
}
