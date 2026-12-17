package com.doublemoon1119.mahjongcraft.flow.server.game.repository

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.CommittedGameFacts
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleContractViolationException
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionClaims
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionWriteSource
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.installRecordingSaveTarget
import com.doublemoon1119.mahjongcraft.flow.server.state.result.CommittedFactsListener
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionSummary
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionDirective
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** [GameRepositoryImpl] 結束本局的寫入掛上待完成流程、回傳憑據並在交易內登記的測試。 */
class GameRepositoryImplConcludingTest {
    /** 權威儲存區。 */
    private val store = AuthoritativeStateStore()

    /** 使用真實權威儲存區的儲存庫。 */
    private val repository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)

    /** 登記表。 */
    private val claims = RoundConclusionClaims()

    /** 範圍內結束本局的寫入：回傳憑據，採用後、通知已提交事實的接收者之前就已登記，範圍結束時移除。 */
    @Test
    fun `a concluding write is claimed before observers see it`() = runTest {
        val game = load(inRound())
        var claimedWhenNotified: Boolean? = null
        store.setCommittedFactsListener(
            listener = object : CommittedFactsListener {
                override fun onCommitted(sequence: Long, facts: CommittedGameFacts) {
                    claimedWhenNotified = store.published.value.snapshot.games[game.id]?.let { claims.isClaimed(it, store.published.value.loadGeneration) }
                }

                override fun onReleased(sequence: Long) = Unit
            },
        )

        val credential = claims.withScope(game.id) {
            val write = repository.updateGameConcluding(game.id, history = { _, _, _ -> listOf(HistoryEventDraft(null, HistoryFact.ReturnedToRoom)) }) { it?.endRound() to Unit }
            write.credential
        }

        val stored = repository.getGame(game.id)!!
        assertEquals(PendingGameTransition.ConcludeRound(game.decisionRevision + 1, game.tableState, null), stored.pendingTransition)
        assertEquals(stored.decisionRevision, credential?.instance)
        assertTrue(credential!!.matches(store.getGameVersioned(game.id)))
        assertEquals(true, claimedWhenNotified)
        assertFalse(claims.isClaimed(store.getGameVersioned(game.id)))
    }

    /** 憑據帶採用時的載入代數：以相同內容重新載入之後，同一場、同一局、同一實例的待完成流程不再符合讀檔之前的憑據。 */
    @Test
    fun `a credential no longer matches after a reload`() = runTest {
        val game = load(inRound())
        val write = repository.updateGameConcluding(game.id, history = { _, _, _ -> emptyList() }) { it?.endRound() to Unit }
        val credential = checkNotNull(write.credential)
        assertTrue(credential.matches(store.getGameVersioned(game.id)))

        store.load(store.snapshot())

        val reloaded = store.getGameVersioned(game.id)
        assertEquals(credential.transition, reloaded.game?.pendingTransition)
        assertFalse(credential.matches(reloaded))
    }

    /** 正式與測試倉庫都把結束本局那筆寫入的交易讀到的桌況，連同憑據交給登記範圍。 */
    @Test
    fun `both repositories claim a conclusion with the state its write read`() = runTest {
        val game = inRound()
        val fake = FakeGameRepository().apply { setGame(game) }
        load(game)

        listOf<GameRepository>(fake, repository).forEach { target ->
            val (credential, conclusions) = claims.withScope(game.id) { scope ->
                val write = target.updateGameConcluding(game.id, history = { _, _, _ -> emptyList() }) { it?.endRound() to Unit }
                write.credential to scope.credentials
            }
            assertEquals(listOf(checkNotNull(credential)), conclusions, "repository: $target")
        }
    }

    /** 沒有登記範圍時照樣掛上待完成流程並回傳憑據，但不登記，交給恢復流程接手。 */
    @Test
    fun `a concluding write outside a scope is not claimed`() = runTest {
        val game = load(inRound())

        val write = repository.updateGameConcluding(game.id, history = { _, _, _ -> emptyList() }) { it?.endRound() to Unit }

        assertIs<PendingGameTransition.ConcludeRound>(repository.getGame(game.id)?.pendingTransition)
        assertTrue(write.credential != null)
        assertFalse(claims.isClaimed(store.getGameVersioned(game.id)))
    }

    /** 不合法的結束寫入或決策修訂用完時，整筆寫入不採用、不登記，也不通知。 */
    @Test
    fun `a rejected concluding write leaves no trace`() = runTest {
        val cases = listOf(
            inRound().copy(pendingTransition = PendingGameTransition.AdvanceRound) to RuleContractViolationException::class,
            inRound().copy(decisionRevision = Long.MAX_VALUE) to IllegalStateException::class,
        )
        var notifications = 0
        store.installRecordingSaveTarget { notifications++ }
        cases.forEach { (seeded, expected) ->
            val game = load(seeded)
            notifications = 0

            val failure = runCatching {
                claims.withScope(game.id) {
                    repository.updateGameConcluding(game.id, history = { _, _, _ -> emptyList() }) { it?.endRound() to Unit }
                }
            }.exceptionOrNull()

            assertTrue(expected.isInstance(failure), "Unexpected failure: $failure")
            assertSame(game, repository.getGame(game.id))
            assertEquals(0, notifications)
            assertFalse(store.isDirty())
        }
    }

    /** 流局結束時，摘要分類記為和牌或擴充只在反應後特殊結果的來源接受；途中流局宣告要求同一種流局。 */
    @Test
    fun `only a special outcome may classify a drawn round otherwise`() = runTest {
        listOf(RoundCompletionClassification.WIN, RoundCompletionClassification.EXTENSION).forEach { classification ->
            listOf(RoundConclusionWriteSource.ABORTIVE_DRAW_DECLARATION, RoundConclusionWriteSource.SPECIAL_OUTCOME).forEach { source ->
                val game = load(inRound())
                val outcome = runCatching {
                    repository.updateGameConcluding(game.id, history = { _, _, _ -> emptyList() }, source = source) { current ->
                        val ended = checkNotNull(current).exhaustiveDraw()
                        // 特殊結果的寫入自己掛上本局結算後的待完成流程。
                        val roundEnd = PendingGameTransition.BeginRoundEndDecision(instance = ended.decisionRevision + 1)
                        val transition = if (source == RoundConclusionWriteSource.SPECIAL_OUTCOME) roundEnd else null
                        ended.copy(roundCompletion = ended.summary(classification), pendingTransition = transition) to Unit
                    }
                }

                if (source == RoundConclusionWriteSource.SPECIAL_OUTCOME) {
                    outcome.getOrThrow()
                    assertIs<PendingGameTransition.BeginRoundEndDecision>(repository.getGame(game.id)?.pendingTransition, "$classification")
                } else {
                    assertIs<RuleContractViolationException>(outcome.exceptionOrNull(), "$classification")
                    assertSame(game, repository.getGame(game.id))
                }
            }
        }
    }

    /** 沒有改變待完成流程的寫入不回傳憑據。 */
    @Test
    fun `an ordinary write returns no credential`() = runTest {
        val game = load(inRound())

        val write = repository.updateGameConcluding(game.id, history = { _, _, _ -> emptyList() }) { it?.copy(automaticControlRevision = 1) to Unit }

        assertNull(write.credential)
    }

    /** 寫入採用時，以實際採用的對局（決策修訂已指定）與交易結果取得鎖釋放後的動作；沒有改變的寫入不取得動作。 */
    @Test
    fun `after released receives the adopted game`() = runTest {
        val game = load(inRound())
        val received = mutableListOf<Pair<Game?, Int>>()
        var ran = 0

        repository.updateGame(
            gameId = game.id,
            afterReleased = { adopted, result ->
                received += adopted to result
                { ran++ }
            },
        ) { it?.copy(isMatchOver = true) to 7 }
        repository.updateGame(
            gameId = game.id,
            afterReleased = { adopted, result ->
                received += adopted to result
                null
            },
        ) { it to 8 }

        val stored = repository.getGame(game.id)!!
        assertEquals(game.decisionRevision + 1, stored.decisionRevision)
        assertEquals(listOf<Pair<Game?, Int>>(stored to 7), received)
        assertEquals(1, ran)
    }

    /** 沒有改變的寫入以目前的對局取得鎖釋放後的動作，採用的寫入不取得；動作的失敗不往外丟，結果照常回傳。 */
    @Test
    fun `after unchanged receives the current game only when nothing changed`() = runTest {
        val game = load(inRound())
        val received = mutableListOf<Pair<Game?, Int>>()
        var ran = 0

        repository.updateGameConcluding(
            gameId = game.id,
            afterUnchanged = { current, result ->
                received += current to result
                { ran++ }
            },
        ) { it?.copy(isMatchOver = true) to 7 }
        val stored = repository.getGame(game.id)!!
        val unchanged = repository.updateGameConcluding(
            gameId = game.id,
            afterUnchanged = { current, result ->
                received += current to result
                { throw IllegalStateException("presentation failed") }
            },
        ) { it to 8 }

        assertEquals(8, unchanged.result)
        assertEquals(listOf<Pair<Game?, Int>>(stored to 8), received)
        assertEquals(0, ran)
    }

    /**
     * 以途中流局結束本局。
     *
     * @receiver 本局進行中的對局。
     * @return 候選對局。
     */
    private fun Game.endRound(): Game = copy(
        tableState = tableState.copy(turnPhase = TurnPhase.RoundOver(RoundConclusion.AbortiveDraw(RiichiExhaustiveDrawReason.SuuchaRiichi))),
    )

    /**
     * 以一般荒牌流局結束本局。
     *
     * @receiver 本局進行中的對局。
     * @return 候選對局。
     */
    private fun Game.exhaustiveDraw(): Game = copy(
        tableState = tableState.copy(turnPhase = TurnPhase.RoundOver(RoundConclusion.ExhaustiveDraw(RiichiExhaustiveDrawReason.Normal, emptySet()))),
    )

    /**
     * 與 [this] 分數一致、分類為 [classification] 的結算摘要。
     *
     * @receiver 已結束本局的候選。
     * @param classification 摘要分類。
     * @return 結算摘要。
     */
    private fun Game.summary(classification: RoundCompletionClassification): RoundCompletionSummary = RoundCompletionSummary(
        outcomeId = "test:outcome",
        classification = classification,
        beneficiaryPlayerIds = emptySet(),
        responsiblePlayerIds = emptySet(),
        transitionDirective = RoundTransitionDirective.PassToNextSeat,
        settledScoresByPlayerId = tableState.players.associate { it.id to it.score },
        nextComboCountOverride = null,
    )

    /**
     * 本局進行中的對局。
     *
     * @return 對局。
     */
    private fun inRound(): Game = Game(
        tableState = FakeRiichiTableStateFactory.create(players = Wind.entries.map { FakeMahjongPlayerFactory.create(it) }, config = RiichiRuleConfig()),
        flowConfig = GameFlowConfig(),
        decisionRevision = 4L,
    )

    /**
     * 以載入存檔的方式放入 [game]，不經過寫入。
     *
     * @param game 對局。
     * @return 儲存後的對局。
     */
    private suspend fun load(game: Game): Game {
        store.load(AuthoritativeStateSnapshot(games = mapOf(game.id to game)))
        return repository.getGame(game.id)!!
    }
}
