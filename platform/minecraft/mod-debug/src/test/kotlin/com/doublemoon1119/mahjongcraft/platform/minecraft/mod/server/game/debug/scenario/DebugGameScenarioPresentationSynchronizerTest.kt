package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.EntitySpawnRefusals
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.TablePresentationHolds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.TablePresentationSettlementListeners
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ActiveTablePresentations
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity.EntitySpawnGateway
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.busy.TablePresentationBusyTracker
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context.PresentationMatchLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.ownership.TablePresentationOwnership
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.MinecraftPresentationServerThread
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.TablePresentationQueue
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.TablePresentationSessionState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.PresentationBatchResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.TableActivations
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation.TablePresentationCleaner
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation.WinCelebrationEffectScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioPresentationPublisher
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationPublisher
import kotlinx.coroutines.DisposableHandle
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [DebugGameScenarioPresentationSynchronizer] 在場地已換成別的場次或開局時不碰桌面。 */
class DebugGameScenarioPresentationSynchronizerTest {
    /** 載入的情境之後，同一場已換成下一個開局：不清桌、不發布。 */
    @Test
    fun `a scenario replaced by a later opening of the same match is not presented`() {
        val loaded = game(matchId = Uuid.random(), openingGeneration = 3L)
        val fixture = Fixture(current = loaded.copy(openingGeneration = 4L))

        val admission = fixture.synchronizer.admit(DebugGameScenarioResult(loaded, emptyMap(), null))

        assertSame(DebugGameScenarioAdmission.Superseded, admission)
        assertTrue(fixture.publisher.getPresentedOpenings(loaded.id).isEmpty())
    }

    /** 場地已換成別的場次，或已沒有對局：不清桌、不發布。 */
    @Test
    fun `a scenario whose match is gone is not presented`() {
        val loaded = game(matchId = Uuid.random(), openingGeneration = 0L)

        listOf(loaded.copy(matchId = Uuid.random()), null).forEach { current ->
            val fixture = Fixture(current = current)

            val admission = fixture.synchronizer.admit(DebugGameScenarioResult(loaded, emptyMap(), null))

            assertSame(DebugGameScenarioAdmission.Superseded, admission)
            assertTrue(fixture.publisher.getPresentedOpenings(loaded.id).isEmpty())
        }
    }

    /** 場地目前就是載入的開局：提交整批；可操作情境由平台直接擺桌，不經正式呈現介面；佇列沒有在執行時這一批被拒。 */
    @Test
    fun `a scenario of the current opening is admitted as one batch`() = runBlocking {
        val loaded = game(matchId = Uuid.random(), openingGeneration = 3L)
        val fixture = Fixture(current = loaded)

        val admission = fixture.synchronizer.admit(DebugGameScenarioResult(loaded, emptyMap(), null))

        val admitted = assertIs<DebugGameScenarioAdmission.Admitted>(admission)
        assertEquals(PresentationBatchResult.REJECTED, admitted.result())
        assertTrue(fixture.publisher.getPresentedOpenings(loaded.id).isEmpty())
    }

    /**
     * 建立一場對局。
     *
     * @param matchId 場次。
     * @param openingGeneration 開局世代。
     * @return 固定場地上的對局。
     */
    private fun game(matchId: Uuid, openingGeneration: Long) = Game(
        tableState = FakeRiichiTableStateFactory.create(id = VENUE_ID, config = RiichiRuleConfig()),
        flowConfig = GameFlowConfig(),
        matchId = matchId,
        openingGeneration = openingGeneration,
    )

    /**
     * 受測物件與它的協作者。沒有牌桌位置與伺服器，發布路徑一旦執行就會失敗。
     *
     * @param current 場地目前的對局。
     */
    private class Fixture(current: Game?) {
        /** 回傳 [current] 的場地查詢。 */
        private val matchLookup = object : PresentationMatchLookup {
            override fun currentGame(venueId: Uuid): Game? = current
        }

        /** 記錄情境發布的呈現。 */
        val publisher = FakeGamePresentationPublisher()

        /** 受測物件。 */
        val synchronizer = DebugGameScenarioPresentationSynchronizer(
            tableLocationRegistry = TableLocationRegistry(),
            presentationCleaner = TablePresentationCleaner(
                winCelebrationEffectScheduler = WinCelebrationEffectScheduler(EntitySpawnGateway(EntitySpawnRefusals(), TableActivations.UNTRACKED), ActiveTablePresentations { null }),
                activeTablePresentations = ActiveTablePresentations { null },
            ),
            presentationPublisher = DebugGameScenarioPresentationPublisher(
                publisher = publisher,
                moduleRegistry = MahjongModuleRegistryImpl(),
                componentRegistry = ComponentRegistryImpl(),
            ),
            snapshotPresenter = { _, _, _ -> true },
            matchLookup = matchLookup,
            ownership = TablePresentationOwnership(
                queue = TablePresentationQueue(tickScheduler = { _, _ -> DisposableHandle {} }, sessionState = NoSessionState),
                matchLookup = matchLookup,
                busyTracker = TablePresentationBusyTracker(matchLookup, TableLocationRegistry()).apply { markSeeded() },
                holds = TablePresentationHolds(),
                settlementListeners = TablePresentationSettlementListeners(),
                activations = TableActivations.UNTRACKED,
            ),
        )
    }

    /** 不需要清理的 session 呈現狀態。 */
    private object NoSessionState : TablePresentationSessionState<MinecraftPresentationServerThread> {
        override fun clearSession(): List<Pair<String, () -> Unit>> = emptyList()

        override fun fatalTeardown(): List<Pair<String, () -> Unit>> = emptyList()

        override fun hasRepairDebt(): Boolean = false

        override fun repair(world: MinecraftPresentationServerThread) = Unit
    }

    private companion object {
        /** 測試使用的場地。 */
        val VENUE_ID: Uuid = Uuid.random()
    }
}
