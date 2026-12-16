package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.decision

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionStep
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.uuid.Uuid

/** 驗證開發用規則選擇預覽只在沒有正式選擇與收尾流程時開啟，取消時只關閉預覽自己。 */
class RuleDecisionPreviewWriteTest {
    /** 沒有選擇與待完成流程時開啟預覽，再以取消關閉。 */
    @Test
    fun `a preview opens on an idle game and its cancel closes it`() = runTest {
        val (store, repository, game) = setUp { it }

        val opened = assertIs<RuleDecisionPreviewWrite.Opened>(open(repository, game))
        val preview = assertNotNull(store.getGame(game.id)?.pendingRuleDecision)
        assertEquals(PREVIEW_STEP_ID, preview.stepId)
        assertEquals(RuleDecisionPreviewWrite.Opened(windowId = preview.id, order = OPENING_ORDER), opened)

        assertEquals(RuleDecisionPreviewWrite.Closed, closeRuleDecisionPreview(game.id, repository, opened.windowId))
        assertNull(assertNotNull(store.getGame(game.id)).pendingRuleDecision)
    }

    /** 逾時標記把玩家加入強制自動操作並寫入權威狀態，回傳標記的場次；沒有對局時不寫入，回傳 null。 */
    @Test
    fun `a timeout mark adds the player to forced auto play`() = runTest {
        val (store, repository, game) = setUp { it }
        val playerId = game.tableState.players.first().id

        assertEquals(game.matchId, markDecisionTimedOut(tableId = game.id, playerId = playerId, gameRepository = repository))
        assertNull(markDecisionTimedOut(tableId = Uuid.random(), playerId = playerId, gameRepository = repository))

        assertEquals(setOf(playerId), assertNotNull(store.getGame(game.id)).forcedAutoPlayPlayerIds)
        assertEquals(setOf(game.id), store.snapshot().games.keys)
    }

    /** 已有正式選擇開著，或已掛著待完成流程時不開啟預覽，對局維持原物件。 */
    @Test
    fun `a preview neither replaces a formal decision nor joins a pending transition`() = runTest {
        val blocked = listOf(
            RuleDecisionPreviewWrite.DecisionOpen to { game: Game -> game.copy(pendingRuleDecision = formalDecision()) },
            RuleDecisionPreviewWrite.TransitionPending to { game: Game -> game.copy(pendingTransition = PendingGameTransition.SettleExhaustiveDraw) },
        )
        blocked.forEach { (expected, block) ->
            val (store, repository, game) = setUp(block)

            assertEquals(expected, open(repository, game))
            assertSame(game, store.getGame(game.id))
        }
    }

    /**
     * 取消只關閉這次開啟的預覽視窗。步驟 ID 與預覽相同的正式結算前選擇，連同排定的一般流局結算維持原物件；沒有選擇時也不動。
     */
    @Test
    fun `cancelling leaves a formal decision open even with the preview step id`() = runTest {
        val formalWithPreviewStep = { game: Game ->
            game.copy(pendingRuleDecision = formalDecision(PREVIEW_STEP_ID), pendingTransition = PendingGameTransition.SettleExhaustiveDraw)
        }
        val cases = listOf<Pair<(Game) -> Game, Uuid?>>(
            formalWithPreviewStep to Uuid.random(),
            formalWithPreviewStep to null,
            { game: Game -> game } to Uuid.random(),
        )
        cases.forEach { (block, previewWindowId) ->
            val (store, repository, game) = setUp(block)

            assertEquals(RuleDecisionPreviewWrite.NotAPreview, closeRuleDecisionPreview(game.id, repository, previewWindowId))
            assertSame(game, store.getGame(game.id))
        }
    }

    /**
     * 建立一場對局並以 [block] 調整後寫入權威狀態。
     *
     * @param block 寫入前調整對局。
     * @return 權威狀態、repository 與寫入後的對局。
     */
    private suspend fun setUp(block: (Game) -> Game): Triple<AuthoritativeStateStore, GameRepository, Game> {
        val store = AuthoritativeStateStore(enforcesVenueWriteProofs = true)
        val repository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
        val tableState = FakeTableStateFactory.create()
        repository.setTableState(tableState)
        repository.updateGame(tableState.id) { current -> block(requireNotNull(current)) to Unit }
        return Triple(store, repository, assertNotNull(store.getGame(tableState.id)))
    }

    /**
     * 請第一位玩家確認的預覽。
     *
     * @param repository 寫入預覽的 repository。
     * @param game 目標對局。
     * @return 寫入結果。
     */
    private suspend fun open(
        repository: GameRepository,
        game: Game,
    ): RuleDecisionPreviewWrite = openRuleDecisionPreview(
        tableId = game.id,
        gameRepository = repository,
        playerId = game.tableState.players.first().id,
        stepId = PREVIEW_STEP_ID,
        inputFor = { RuleDecisionInputSpec.Confirmation },
        nextOpeningOrder = { OPENING_ORDER },
    )

    /**
     * 規則開啟的正式選擇。
     *
     * @param stepId 正式步驟的 ID。
     * @return 開著的正式選擇。
     */
    private fun formalDecision(stepId: String = "test:formal"): PendingRuleDecision = PendingRuleDecision.open(
        step = RuleDecisionStep(stepId = stepId, stepIndex = 0, inputSpecsByPlayerId = emptyMap()),
        timing = RuleDecisionTiming.BEFORE_EXHAUSTIVE_DRAW,
    )

    private companion object {
        /** 測試預覽的步驟 ID。 */
        const val PREVIEW_STEP_ID: String = "test:preview"

        /** 測試預覽取得的開啟順序。 */
        const val OPENING_ORDER: Long = 7L
    }
}
