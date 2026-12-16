package com.doublemoon1119.mahjongcraft.flow.server.game.repository

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundPlayerActivity
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionStep
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.service.PresentationReservation
import com.doublemoon1119.mahjongcraft.flow.server.game.step.isSameRoundAs
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.component.table.platform.AuthoritativeComponentValidator
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.testMatchSeed
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [CommandWriteGuard] 在交易內判斷玩家命令的寫入，與共用的接受條件 [acceptsPlayerCommand] 的測試。 */
class CommandWriteGuardTest {
    /** 測試用倉庫。 */
    private val repository = FakeGameRepository()

    /** 規則選擇開著或掛著待完成流程時只接受規則選擇的提交；等待續打的和牌呈現時一律不接受。 */
    @Test
    fun `the acceptance condition depends on the command kind`() {
        val game = inRound()
        val wait = game.copy(pendingTransition = PendingGameTransition.AwaitContinuationPresentation(instance = 1L))

        assertTrue(acceptsPlayerCommand(game, ruleSubmission = false))
        assertFalse(acceptsPlayerCommand(game.copy(pendingRuleDecision = window()), ruleSubmission = false))
        assertTrue(acceptsPlayerCommand(game.copy(pendingRuleDecision = window()), ruleSubmission = true))
        assertFalse(acceptsPlayerCommand(game.copy(pendingTransition = PendingGameTransition.AdvanceRound), ruleSubmission = false))
        assertTrue(acceptsPlayerCommand(game.copy(pendingTransition = PendingGameTransition.AdvanceRound), ruleSubmission = true))
        assertFalse(acceptsPlayerCommand(wait, ruleSubmission = true))
        assertFalse(acceptsPlayerCommand(wait.copy(pendingRuleDecision = window()), ruleSubmission = true))
    }

    /** 第一筆寫入讀到不接受命令的對局時拒絕，對局不變；接受時照常寫入。 */
    @Test
    fun `the first write must find a game that accepts the command`() = runTest {
        val open = inRound().copy(pendingRuleDecision = window())
        repository.setGame(open)

        assertEquals(GuardedCommandResult.Rejected<Nothing>(CommandWriteRejection.NOT_ACCEPTED), runGuardedCommand(open.id, ruleSubmission = false) { touch(open.id) })
        assertEquals(open, repository.getGame(open.id))
        assertEquals(GuardedCommandResult.Completed(Unit), runGuardedCommand(open.id, ruleSubmission = true) { touch(open.id) })
    }

    /** 之後的寫入可以接著命令自己開啟的選擇，但不能落在等待續打的和牌呈現上。 */
    @Test
    fun `later writes may follow the command's own window but never a continuation wait`() = runTest {
        val game = inRound()
        repository.setGame(game)

        val chained = runGuardedCommand(game.id, ruleSubmission = false) {
            repository.updateGame(game.id) { it!!.copy(pendingRuleDecision = window()) to Unit }
            touch(game.id)
        }
        assertEquals(GuardedCommandResult.Completed(Unit), chained)

        repository.setGame(game)
        val waiting = game.copy(pendingTransition = PendingGameTransition.AwaitContinuationPresentation(instance = 1L))
        val interrupted = runGuardedCommand(game.id, ruleSubmission = false) {
            touch(game.id)
            repository.setGame(waiting)
            touch(game.id)
        }
        assertEquals(GuardedCommandResult.Rejected<Nothing>(CommandWriteRejection.NOT_ACCEPTED), interrupted)
        assertEquals(waiting, repository.getGame(game.id))
    }

    /** 命令攔下拒絕的例外照常返回時，結果仍是拒絕並帶著命令的回傳值，之後的寫入也一律拒絕。 */
    @Test
    fun `a rejection stays even when the command swallows it`() = runTest {
        val waiting = inRound().copy(pendingTransition = PendingGameTransition.AwaitContinuationPresentation(instance = 1L))
        repository.setGame(waiting)

        val result = runGuardedCommand(waiting.id, ruleSubmission = true) {
            runCatching { touch(waiting.id) }
            repository.setGame(waiting.copy(pendingTransition = null))
            runCatching { touch(waiting.id) }
            Unit
        }

        assertEquals<GuardedCommandResult<Unit>>(GuardedCommandResult.Rejected(CommandWriteRejection.NOT_ACCEPTED, returnedAfterCatching = GuardedCommandResult.Completed(Unit)), result)
        assertEquals(waiting.copy(pendingTransition = null), repository.getGame(waiting.id))
    }

    /** 守門只限制同一場地的寫入。 */
    @Test
    fun `writes to another venue are not guarded`() = runTest {
        val waiting = inRound().copy(pendingTransition = PendingGameTransition.AwaitContinuationPresentation(instance = 1L))
        repository.setGame(waiting)
        val other = inRound()
        repository.setGame(other)

        assertEquals(GuardedCommandResult.Completed(Unit), runGuardedCommand(other.id, ruleSubmission = false) { touch(waiting.id) })
    }

    /**
     * 命令改變對局之前的寫入依序檢查，回報第一個不通過的原因：已不是送出者看到的決策 → 對局不接受命令 → 送出者在強制自動操作名單內 → 呈現忙碌。被拒絕的寫入沒有發生。
     * 不指定送出者（伺服器替名單內的玩家代打）時不檢查名單。
     */
    @Test
    fun `the first write reports the first failing check in order`() = runTest {
        val round = inRound()
        val playerId = round.tableState.players.first().id
        val everyCheckFails = round.copy(pendingRuleDecision = window(), forcedAutoPlayPlayerIds = setOf(playerId))
        val forced = everyCheckFails.copy(pendingRuleDecision = null)
        val idle = forced.copy(forcedAutoPlayPlayerIds = emptySet())
        val cases = listOf(
            Triple(everyCheckFails, false, CommandWriteRejection.DECISION_CHANGED),
            Triple(everyCheckFails, true, CommandWriteRejection.NOT_ACCEPTED),
            Triple(forced, true, CommandWriteRejection.FORCED_AUTO_PLAY),
            Triple(idle, true, CommandWriteRejection.PRESENTATION_BUSY),
        )

        cases.forEach { (game, sameDecision, reason) ->
            repository.setGame(game)
            val result = runGuardedCommand(
                gameId = game.id,
                ruleSubmission = false,
                forcedAutoPlayPlayerId = playerId,
                isBusy = { _, _ -> true },
                sameDecision = { sameDecision },
            ) { touch(game.id) }
            assertEquals(GuardedCommandResult.Rejected<Nothing>(reason), result, "game: $game")
            assertEquals(game, repository.getGame(game.id))
        }
        repository.setGame(forced)
        assertEquals(GuardedCommandResult.Completed(Unit), runGuardedCommand(forced.id, ruleSubmission = false) { touch(forced.id) })
    }

    /** 呈現忙碌的核對收到交易讀到的對局與這筆寫入自己的預備：只有同一個場地的預備會交給它，沒有時收到 null。 */
    @Test
    fun `the busy check receives only the write's own reservation`() = runTest {
        val game = inRound()
        repository.setGame(game)
        val owned = PresentationReservation {}
        val received = mutableListOf<PresentationReservation?>()
        val games = mutableListOf<Game>()

        listOf(game.id to owned, Uuid.random() to owned, null).forEach { ownership ->
            val write: suspend () -> Unit = { touch(game.id) }
            val result = runGuardedCommand(
                gameId = game.id,
                ruleSubmission = false,
                isBusy = { current, reservation ->
                    games += current
                    received += reservation
                    false
                },
            ) {
                if (ownership == null) write() else withOwnedPresentationReservation(ownership.first, ownership.second, write)
            }
            assertEquals(GuardedCommandResult.Completed(Unit), result)
        }

        assertEquals(listOf(owned, null, null), received)
        assertEquals(game, games.first())
    }

    /** 命令的寫入改變對局之後，決策改變、送出者被列入強制自動操作名單或呈現開始忙碌，都不擋下命令之後的寫入。 */
    @Test
    fun `later writes skip the forced auto play and presentation checks`() = runTest {
        val game = inRound()
        val playerId = game.tableState.players.first().id
        repository.setGame(game)
        var busy = false

        val result = runGuardedCommand(
            gameId = game.id,
            ruleSubmission = false,
            forcedAutoPlayPlayerId = playerId,
            isBusy = { _, _ -> busy },
            sameDecision = { it == game },
        ) {
            touch(game.id)
            busy = true
            repository.updateGame(game.id) { it!!.copy(forcedAutoPlayPlayerIds = setOf(playerId)) to Unit }
            touch(game.id)
        }

        assertEquals(GuardedCommandResult.Completed(Unit), result)
    }

    /** 沒有改變對局的交易不算命令改變了對局：之後對局換成別的決策時，下一筆寫入仍先比對決策而被擋下，對局維持換過的樣子。 */
    @Test
    fun `a write that changes nothing keeps checking the decision`() = runTest {
        val game = inRound()
        repository.setGame(game)
        val changed = game.copy(automaticControlRevision = game.automaticControlRevision + 1)

        val result = runGuardedCommand(game.id, ruleSubmission = false, sameDecision = { it == game }) {
            repository.updateGame(game.id) { it to Unit }
            repository.setGame(changed)
            touch(game.id)
        }

        assertEquals(GuardedCommandResult.Rejected<Nothing>(CommandWriteRejection.DECISION_CHANGED), result)
        assertEquals(changed, repository.getGame(game.id))
    }

    /** 命令先改變其他場地的對局，不算改變了這個場地：之後這裡換成別的決策時，這裡的寫入仍先比對決策而被擋下。 */
    @Test
    fun `a write to another venue keeps checking the decision`() = runTest {
        val game = inRound()
        val elsewhere = inRound()
        repository.setGame(game)
        repository.setGame(elsewhere)
        val changed = game.copy(automaticControlRevision = game.automaticControlRevision + 1)

        val result = runGuardedCommand(game.id, ruleSubmission = false, sameDecision = { it == game }) {
            touch(elsewhere.id)
            repository.setGame(changed)
            touch(game.id)
        }

        assertEquals(GuardedCommandResult.Rejected<Nothing>(CommandWriteRejection.DECISION_CHANGED), result)
        assertEquals(changed, repository.getGame(game.id))
    }

    /** 直接寫入桌況、移除對局與清空全部都和一般寫入一樣受守門（包括決策已改變），被拒絕時都沒有發生；兩種倉庫實作都一樣。 */
    @Test
    fun `direct writes and removals are guarded`() = runTest {
        val repositories = listOf(FakeGameRepository(), componentValidatedGameRepository(AuthoritativeStateStore(), componentRegistry = bundledCoreExtensionRegistries().componentRegistry))
        repositories.forEach { repository ->
            val game = inRound()
            repository.setTableState(game.tableState)
            repository.updateGame(game.id) { it!!.copy(pendingRuleDecision = window()) to Unit }
            val open = assertNotNull(repository.getGame(game.id))
            val writes = listOf<suspend () -> Unit>(
                { repository.setTableState(open.tableState.copy(roundSerial = open.tableState.roundSerial + 1)) },
                { repository.removeTableState(open.id) },
            )

            writes.forEach { write ->
                assertEquals(GuardedCommandResult.Rejected<Nothing>(CommandWriteRejection.NOT_ACCEPTED), runGuardedCommand(open.id, ruleSubmission = false) { write() })
                assertEquals(open, repository.getGame(open.id), "repository: $repository")
                val changed = runGuardedCommand(open.id, ruleSubmission = true, sameDecision = { false }) { write() }
                assertEquals(GuardedCommandResult.Rejected<Nothing>(CommandWriteRejection.DECISION_CHANGED), changed)
                assertEquals(open, repository.getGame(open.id), "repository: $repository")
            }
            assertEquals(GuardedCommandResult.Completed(Unit), runGuardedCommand(open.id, ruleSubmission = true) { repository.removeTableState(open.id) })
            assertNull(repository.getGame(open.id))
        }
    }

    /**
     * 完成標記只套到結束命令所針對決策的那一筆寫入：之前不改變決策的寫入不套用；結束決策的寫入記下逾時、
     * 從名單移除玩家，決策修訂只推進一次。兩種倉庫實作都一樣。
     */
    @Test
    fun `the completion lands on the write that ends the decision`() = runTest {
        repositories().forEach { repository ->
            val (seeded, playerId, otherId) = repository.seedRound(forced = true)

            runGuardedCommand(seeded.id, ruleSubmission = false, completion = mark(seeded, playerId, timedOut = true)) {
                repository.sideWrite(seeded.id)
                val side = assertNotNull(repository.getGame(seeded.id))
                assertEquals(RoundPlayerActivity(), side.roundActivity, "repository: $repository")
                assertEquals(setOf(playerId), side.forcedAutoPlayPlayerIds)
                repository.decide(seeded.id, otherId)
            }

            val after = assertNotNull(repository.getGame(seeded.id))
            assertEquals(RoundPlayerActivity(timedOutPlayerIds = setOf(playerId)), after.roundActivity, "repository: $repository")
            assertEquals(setOf(otherId), after.forcedAutoPlayPlayerIds)
            assertEquals(seeded.decisionRevision + 1, after.decisionRevision)
        }
    }

    /**
     * 不是結束命令所針對決策的寫入不套用標記，活動與名單都不變：
     *
     * - 命令寫入前，決策已被別的寫入換掉。
     * - 寫入讓對局進入下一局。
     * - 寫入後玩家不在牌桌上。
     * - 解除只移除寫入前就在名單內的玩家：寫入自己把玩家加入名單時保留。
     */
    @Test
    fun `writes that do not end the decision keep the activity and the forced list`() = runTest {
        repositories().forEach { repository ->
            val (seeded, playerId, otherId) = repository.seedRound(forced = true)
            repository.decide(seeded.id, otherId)
            val changed = assertNotNull(repository.getGame(seeded.id))
            runGuardedCommand(seeded.id, ruleSubmission = false, completion = mark(seeded, playerId, timedOut = true)) {
                repository.updateGame(seeded.id) { it!!.copy(forcedAutoPlayPlayerIds = setOf(playerId)) to Unit }
            }
            val unrelated = assertNotNull(repository.getGame(seeded.id))
            assertEquals(changed.roundActivity, unrelated.roundActivity, "repository: $repository")
            assertEquals(setOf(playerId), unrelated.forcedAutoPlayPlayerIds)

            val (next, nextPlayer) = repository.seedRound(forced = true)
            runGuardedCommand(next.id, ruleSubmission = false, completion = mark(next, nextPlayer, timedOut = true)) {
                repository.updateGame(next.id) { it!!.copy(tableState = it.tableState.copy(roundSerial = it.tableState.roundSerial + 1)) to Unit }
            }
            val crossed = assertNotNull(repository.getGame(next.id))
            assertEquals(RoundPlayerActivity(), crossed.roundActivity, "repository: $repository")
            assertEquals(setOf(nextPlayer), crossed.forcedAutoPlayPlayerIds)

            val (left) = repository.seedRound(forced = false)
            val leaving = left.tableState.players.last().id
            runGuardedCommand(left.id, ruleSubmission = false, completion = mark(left, leaving)) {
                repository.updateGame(left.id) { game ->
                    game!!.copy(
                        tableState = game.tableState.copy(players = game.tableState.players.filter { it.id != leaving }),
                        remainingReserveByPlayerId = game.remainingReserveByPlayerId - leaving,
                        roomPlayerIds = game.roomPlayerIds - leaving,
                    ) to Unit
                }
            }
            assertEquals(RoundPlayerActivity(), assertNotNull(repository.getGame(left.id)).roundActivity, "repository: $repository")

            val (added, addedPlayer) = repository.seedRound(forced = false)
            runGuardedCommand(added.id, ruleSubmission = false, completion = mark(added, addedPlayer, timedOut = true)) {
                repository.decide(added.id, addedPlayer)
            }
            val readded = assertNotNull(repository.getGame(added.id))
            assertEquals(RoundPlayerActivity(timedOutPlayerIds = setOf(addedPlayer)), readded.roundActivity, "repository: $repository")
            assertEquals(setOf(addedPlayer), readded.forcedAutoPlayPlayerIds)
        }
    }

    /** AI 結束決策時只解除名單，不記活動。 */
    @Test
    fun `an ai completion only leaves the forced list`() = runTest {
        repositories().forEach { repository ->
            val (seeded, aiId, otherId) = repository.seedRound(forced = true, ai = true)

            runGuardedCommand(seeded.id, ruleSubmission = false, completion = mark(seeded, aiId, timedOut = true)) { repository.decide(seeded.id, otherId) }

            val after = assertNotNull(repository.getGame(seeded.id))
            assertEquals(RoundPlayerActivity(), after.roundActivity, "repository: $repository")
            assertEquals(setOf(otherId), after.forcedAutoPlayPlayerIds)
        }
    }

    /**
     * 在明示採用範圍內，同一位玩家的寫入只要改變對局就算採用，即使決策修訂不變；直接寫入桌況也一樣。範圍的玩家不同時，
     * 即使決策改變也不算。
     */
    @Test
    fun `an explicit adoption counts for its own player only`() = runTest {
        repositories().forEach { repository ->
            val (seeded, playerId, otherId) = repository.seedRound(forced = false)
            runGuardedCommand(seeded.id, ruleSubmission = false, completion = mark(seeded, playerId)) {
                withContext(ExplicitDecisionAdoption(otherId)) { repository.decide(seeded.id, otherId) }
            }
            assertEquals(RoundPlayerActivity(), assertNotNull(repository.getGame(seeded.id)).roundActivity, "repository: $repository")

            val sideWrite: suspend (Game) -> Unit = { game -> repository.sideWrite(game.id) }
            val tableWrite: suspend (Game) -> Unit = { game -> repository.setTableState(game.tableState.copy(comboCount = game.tableState.comboCount + 1)) }
            listOf(sideWrite to 0L, tableWrite to 1L).forEach { (write, revisionStep) ->
                val (explicit, explicitPlayer) = repository.seedRound(forced = false)
                runGuardedCommand(explicit.id, ruleSubmission = false, completion = mark(explicit, explicitPlayer)) {
                    withContext(ExplicitDecisionAdoption(explicitPlayer)) { write(explicit) }
                }
                val after = assertNotNull(repository.getGame(explicit.id))
                assertEquals(RoundPlayerActivity(activePlayerIds = setOf(explicitPlayer)), after.roundActivity, "repository: $repository")
                assertEquals(explicit.decisionRevision + revisionStep, after.decisionRevision)
            }
        }
    }

    /** 標記每個命令只套用一次：套用後，命令期間重新加入名單的同一位玩家，之後再有採用的寫入也保留在名單內。 */
    @Test
    fun `the completion is applied once per command`() = runTest {
        repositories().forEach { repository ->
            val (seeded, playerId) = repository.seedRound(forced = true)

            runGuardedCommand(seeded.id, ruleSubmission = false, completion = mark(seeded, playerId, timedOut = true) { true }) {
                withContext(ExplicitDecisionAdoption(playerId)) { repository.sideWrite(seeded.id) }
                assertEquals(emptySet(), assertNotNull(repository.getGame(seeded.id)).forcedAutoPlayPlayerIds, "repository: $repository")
                repository.updateGame(seeded.id) { it!!.copy(forcedAutoPlayPlayerIds = setOf(playerId)) to Unit }
                withContext(ExplicitDecisionAdoption(playerId)) { repository.sideWrite(seeded.id) }
            }

            assertEquals(setOf(playerId), assertNotNull(repository.getGame(seeded.id)).forcedAutoPlayPlayerIds, "repository: $repository")
        }
    }

    /** 套用標記的交易沒有被採用（例如組件驗證失敗）時不算已套用，之後採用的寫入照常套用；中間其他寫入的回執也不算。 */
    @Test
    fun `a rejected transaction leaves the completion for a later write`() = runTest {
        var rejecting = false
        val repository = GameRepositoryImpl(
            store = AuthoritativeStateStore(),
            componentValidator = AuthoritativeComponentValidator { check(!rejecting) { "rejected candidate" } },
        )
        val (seeded, playerId) = repository.seedRound(forced = true)

        runGuardedCommand(seeded.id, ruleSubmission = false, completion = mark(seeded, playerId, timedOut = true) { true }) {
            rejecting = true
            assertTrue(runCatching { withContext(ExplicitDecisionAdoption(playerId)) { repository.sideWrite(seeded.id) } }.isFailure)
            rejecting = false
            repository.sideWrite(seeded.id)
            assertEquals(setOf(playerId), assertNotNull(repository.getGame(seeded.id)).forcedAutoPlayPlayerIds)
            withContext(ExplicitDecisionAdoption(playerId)) { repository.sideWrite(seeded.id) }
        }

        val after = assertNotNull(repository.getGame(seeded.id))
        assertEquals(RoundPlayerActivity(timedOutPlayerIds = setOf(playerId)), after.roundActivity)
        assertEquals(emptySet(), after.forcedAutoPlayPlayerIds)
    }

    /**
     * 對 [gameId] 寫入一筆不影響流程的改變。
     *
     * @param gameId 場地。
     */
    private suspend fun touch(gameId: Uuid) {
        repository.updateGame(gameId) { it!!.copy(automaticControlRevision = it.automaticControlRevision + 1) to Unit }
    }

    /**
     * 兩種倉庫實作。
     *
     * @return 測試倉庫與正式倉庫。
     */
    private fun repositories(): List<GameRepository> = listOf(FakeGameRepository(), componentValidatedGameRepository(AuthoritativeStateStore(), componentRegistry = bundledCoreExtensionRegistries().componentRegistry))

    /**
     * 寫入一場本局進行中的對局。
     *
     * @param forced 第一位玩家是否在強制自動操作名單內。
     * @param ai 第一位玩家是否為 AI。
     * @return 寫入後的對局、第一位與第二位玩家。
     */
    private suspend fun GameRepository.seedRound(forced: Boolean, ai: Boolean = false): Triple<Game, Uuid, Uuid> {
        val round = inRound()
        val (playerId, otherId) = round.tableState.players.map { it.id }
        val game = round.copy(
            forcedAutoPlayPlayerIds = if (forced) setOf(playerId) else emptySet(),
            aiPlayerStrategyKeys = if (ai) mapOf(playerId to AI_STRATEGY_KEY) else emptyMap(),
        )
        updateGame(game.id) { game to Unit }
        return Triple(assertNotNull(getGame(game.id)), playerId, otherId)
    }

    /**
     * 等待 [base] 上這個決策的完成標記：同一局、決策修訂相同時仍在等。
     *
     * @param base 命令讀到的對局。
     * @param playerId 做決策的玩家。
     * @param timedOut 是否因逾時代打；逾時時一併解除。
     * @param awaits 是否仍在等這個決策。
     * @return 完成標記。
     */
    private fun mark(
        base: Game,
        playerId: Uuid,
        timedOut: Boolean = false,
        awaits: (Game) -> Boolean = { it.isSameRoundAs(base) && it.decisionRevision == base.decisionRevision },
    ): CommandCompletionMark = CommandCompletionMark(playerId = playerId, timedOut = timedOut, releasesForcedAutoPlay = timedOut, awaits = awaits)

    /**
     * 改變決策依據的寫入：把 [playerId] 加入強制自動操作名單。
     *
     * @param gameId 場地。
     * @param playerId 加入的玩家。
     */
    private suspend fun GameRepository.decide(gameId: Uuid, playerId: Uuid) {
        updateGame(gameId) { it!!.copy(forcedAutoPlayPlayerIds = it.forcedAutoPlayPlayerIds + playerId) to Unit }
    }

    /**
     * 不改變決策依據的寫入。
     *
     * @param gameId 場地。
     */
    private suspend fun GameRepository.sideWrite(gameId: Uuid) {
        updateGame(gameId) { it!!.copy(automaticControlRevision = it.automaticControlRevision + 1) to Unit }
    }

    /**
     * 本局進行中的對局。
     *
     * @return 對局。
     */
    private fun inRound(): Game = Game(
        tableState = FakeRiichiTableStateFactory.create(players = Wind.entries.map { FakeMahjongPlayerFactory.create(it) }, config = RiichiRuleConfig()),
        flowConfig = GameFlowConfig(),
        matchSeed = testMatchSeed(0),
    )

    /**
     * 不需要任何人輸入的規則選擇。
     *
     * @return 規則選擇。
     */
    private fun window(): PendingRuleDecision = PendingRuleDecision.open(
        step = RuleDecisionStep(stepId = "test:window", stepIndex = 0, inputSpecsByPlayerId = emptyMap()),
        timing = RuleDecisionTiming.WIN_CONTINUES,
    )

    private companion object {
        /** 測試用的 AI 策略。 */
        const val AI_STRATEGY_KEY = "test:ai"
    }
}
