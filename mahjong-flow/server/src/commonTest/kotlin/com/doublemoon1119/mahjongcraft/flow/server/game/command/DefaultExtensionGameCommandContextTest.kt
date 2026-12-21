package com.doublemoon1119.mahjongcraft.flow.server.game.command

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.TableStepEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.ExtensionActionState
import com.doublemoon1119.mahjongcraft.flow.server.game.preference.HandSortPreferenceStore
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.FakeGameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.step.PostActionExhaustiveDrawResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.logic.base.ExtensionGameAction
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationPublisher
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.testMatchSeed
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證擴充自訂動作由 MahjongCraft 統一寫入、記錄與呈現，並在不能行動時直接拒絕。 */
class DefaultExtensionGameCommandContextTest {
    /** 動作成功時寫入新的牌桌狀態、記錄牌譜，並呈現這次宣告。 */
    @Test
    fun `applied action is written recorded and announced`() = runTest {
        val fixture = Fixture()
        val actor = fixture.table.players.first().id

        val outcome = fixture.context.applyAction(fixture.table.id, actor, ACTION) { Outcome.Success(it.tableState.nextSerial()) }

        assertIs<Outcome.Success<Unit>>(outcome)
        assertEquals(fixture.table.roundSerial + 1, fixture.repository.getGame(fixture.table.id)?.tableState?.roundSerial)
        val accepted = fixture.repository.historyDrafts.map { it.fact }.filterIsInstance<HistoryFact.ActionAccepted>()
        assertEquals(listOf<GameAction>(ACTION), accepted.map { it.action })
        val step = fixture.presentation.getPublishedTableSteps(fixture.table.id).single()
        assertEquals(listOf<TableStepEvent>(TableStepEvent.ActionDeclared(actor, ACTION)), step.events)
    }

    /** 權威儲存要求寫入證明時，成功的動作經場地寫入提交。 */
    @Test
    fun `an applied action commits under enforced venue write proofs`() = runTest {
        val store = AuthoritativeStateStore(enforcesVenueWriteProofs = true)
        val repository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
        val table = FakeTableStateFactory.create()
        repository.updateGame(table.id) { Game(table, GameFlowConfig(), matchSeed = testMatchSeed(0)) to Unit }
        val context = DefaultExtensionGameCommandContext(
            gameRepository = repository,
            moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules),
            handSortPreferenceStore = HandSortPreferenceStore(),
            postActionExhaustiveDrawResolverRegistry = PostActionExhaustiveDrawResolverRegistry(),
            presentationPublisher = FakeGamePresentationPublisher(),
            componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
        )

        val outcome = context.applyAction(table.id, table.players.first().id, ACTION) { Outcome.Success(it.tableState.nextSerial()) }

        assertIs<Outcome.Success<Unit>>(outcome)
        assertEquals(table.roundSerial + 1, store.getGame(table.id)?.tableState?.roundSerial)
    }

    /** 擴充回傳相同的牌桌時照常成功：沒有採用的寫入、不記錄牌譜，仍呈現這次宣告。 */
    @Test
    fun `unchanged table is announced without being recorded`() = runTest {
        val fixture = Fixture()
        val actor = fixture.table.players.first().id

        val outcome = fixture.context.applyAction(fixture.table.id, actor, ACTION) { Outcome.Success(it.tableState) }

        assertIs<Outcome.Success<Unit>>(outcome)
        assertEquals(fixture.table, fixture.repository.getGame(fixture.table.id)?.tableState)
        assertTrue(fixture.repository.historyDrafts.isEmpty())
        val step = fixture.presentation.getPublishedTableSteps(fixture.table.id).single()
        assertEquals(fixture.table, step.tableState)
        assertEquals(listOf<TableStepEvent>(TableStepEvent.ActionDeclared(actor, ACTION)), step.events)
    }

    /** 宣告的呈現在寫入採用後排入；排入失敗只回報給寫入，動作照常成功。 */
    @Test
    fun `announcement failure does not undo the applied action`() = runTest {
        val fixture = Fixture()
        val actor = fixture.table.players.first().id
        val failure = IllegalStateException("presentation failed")
        fixture.presentation.onPresented = { _, _ -> throw failure }

        val outcome = fixture.context.applyAction(fixture.table.id, actor, ACTION) { Outcome.Success(it.tableState.nextSerial()) }

        assertIs<Outcome.Success<Unit>>(outcome)
        assertEquals(fixture.table.roundSerial + 1, fixture.repository.getGame(fixture.table.id)?.tableState?.roundSerial)
        assertEquals(listOf<Exception>(failure), fixture.repository.afterReleasedFailures)
    }

    /** 擴充拒絕時不寫入也不通知。 */
    @Test
    fun `rejected action changes nothing`() = runTest {
        val fixture = Fixture()
        val actor = fixture.table.players.first().id
        val rejection = GameError.UnsupportedAction(fixture.table.id, actor)

        val outcome = fixture.context.applyAction(fixture.table.id, actor, ACTION) { Outcome.Error(rejection) }

        assertEquals(Outcome.Error(rejection), outcome)
        assertEquals(fixture.table, fixture.repository.getGame(fixture.table.id)?.tableState)
        assertTrue(fixture.repository.historyDrafts.isEmpty())
        assertTrue(fixture.presentation.getPublishedTableSteps(fixture.table.id).isEmpty())
    }

    /** 玩家不在對局、對局已結束、等待流程轉換時，不交給擴充判斷。 */
    @Test
    fun `action is refused without asking the extension when no one can act`() = runTest {
        val fixture = Fixture()
        val actor = fixture.table.players.first().id
        var asked = false
        val transform: (ExtensionActionState) -> Outcome<TableState, GameError> = {
            asked = true
            Outcome.Success(it.tableState.nextSerial())
        }

        val stranger = Uuid.random()
        assertEquals(
            expected = Outcome.Error(GameError.PlayerNotInGame(stranger, fixture.table.id)),
            actual = fixture.context.applyAction(fixture.table.id, stranger, ACTION, transform),
        )
        fixture.update { it.copy(isMatchOver = true) }
        assertIs<Outcome.Error<GameError.UnsupportedAction>>(fixture.context.applyAction(fixture.table.id, actor, ACTION, transform))
        fixture.update { it.copy(isMatchOver = false, pendingTransition = PendingGameTransition.AdvanceRound) }
        assertIs<Outcome.Error<GameError.UnsupportedAction>>(fixture.context.applyAction(fixture.table.id, actor, ACTION, transform))

        assertFalse(asked)
        assertEquals(fixture.table, fixture.repository.getGame(fixture.table.id)?.tableState)
    }

    /** 對局不存在時回報找不到對局。 */
    @Test
    fun `missing game is reported`() = runTest {
        val fixture = Fixture()
        val missing = Uuid.random()

        val outcome = fixture.context.applyAction(missing, Uuid.random(), ACTION) { Outcome.Success(it.tableState) }

        assertEquals(Outcome.Error(GameError.GameNotFound(missing)), outcome)
    }

    /** 一個獨立執行環境的對局操作與它的假服務。 */
    private class Fixture {
        /** 權威對局倉庫。 */
        val repository = FakeGameRepository()

        /** 對局呈現發布器。 */
        val presentation = FakeGamePresentationPublisher()

        /** 測試用的兩人牌桌，已放進倉庫。 */
        val table: TableState = FakeTableStateFactory.create().also { repository.setGame(Game(it, GameFlowConfig(), matchSeed = testMatchSeed(0))) }

        /** 受測的對局操作。 */
        val context: DefaultExtensionGameCommandContext = run {
            val moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)
            val componentRegistry = bundledCoreExtensionRegistries().componentRegistry
            DefaultExtensionGameCommandContext(
                gameRepository = repository,
                moduleRegistry = moduleRegistry,
                handSortPreferenceStore = HandSortPreferenceStore(),
                postActionExhaustiveDrawResolverRegistry = PostActionExhaustiveDrawResolverRegistry(),
                presentationPublisher = presentation,
                componentRegistry = componentRegistry,
            )
        }

        /**
         * 直接改變倉庫中的對局，模擬其他流程造成的狀態。
         *
         * @param change 對局的改變。
         */
        suspend fun update(change: (Game) -> Game) {
            repository.setGame(change(checkNotNull(repository.getGame(table.id))))
        }
    }

    /** 測試用的擴充動作。 */
    private data object TestAction : ExtensionGameAction {
        override val id: String = "test:apply_action"
    }

    private companion object {
        /** 測試宣告的動作。 */
        val ACTION = GameAction.Extension(TestAction)
    }
}

/** 讓局序加一，作為可觀察的牌桌改變。 */
private fun TableState.nextSerial(): TableState = copy(roundSerial = roundSerial + 1)
