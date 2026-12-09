package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.logic.component.ComponentRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.module.internal.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.EntitySpawnRefusals
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity.EntitySpawnGateway
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.PresentationMatchLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.WinCelebrationEffectScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.ActiveTablePresentations
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TablePresentationCleaner
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioPresentationPublisher
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableLocationRegistry
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationPublisher
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [DebugGameScenarioPresentationSynchronizer] 在場地已換成別的場次或開局時不碰桌面。 */
class DebugGameScenarioPresentationSynchronizerTest {
    /** 載入的情境之後，同一場已換成下一個開局：不清桌、不發布。 */
    @Test
    fun `a scenario replaced by a later opening of the same match is not presented`() {
        val loaded = game(matchId = Uuid.random(), openingGeneration = 3L)
        val fixture = Fixture(current = loaded.copy(openingGeneration = 4L))

        val synchronization = fixture.synchronizer.synchronize(DebugGameScenarioResult(loaded, emptyMap(), null))

        assertEquals(DebugGameScenarioSynchronization.SUPERSEDED, synchronization)
        assertTrue(fixture.publisher.getPresentedOpenings(loaded.id).isEmpty())
    }

    /** 場地已換成別的場次，或已沒有對局：不清桌、不發布。 */
    @Test
    fun `a scenario whose match is gone is not presented`() {
        val loaded = game(matchId = Uuid.random(), openingGeneration = 0L)

        listOf(loaded.copy(matchId = Uuid.random()), null).forEach { current ->
            val fixture = Fixture(current = current)

            val synchronization = fixture.synchronizer.synchronize(DebugGameScenarioResult(loaded, emptyMap(), null))

            assertEquals(DebugGameScenarioSynchronization.SUPERSEDED, synchronization)
            assertTrue(fixture.publisher.getPresentedOpenings(loaded.id).isEmpty())
        }
    }

    /**
     * 建立一場對局。
     *
     * @param matchId 場次。
     * @param openingGeneration 開局世代。
     * @return 固定場地上的對局。
     */
    private fun game(matchId: Uuid, openingGeneration: Long) = Game(
        tableState = FakeTableStateFactory.create(id = VENUE_ID, config = RiichiRuleConfig()),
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
        /** 記錄情境發布的呈現。 */
        val publisher = FakeGamePresentationPublisher()

        /** 受測物件。 */
        val synchronizer = DebugGameScenarioPresentationSynchronizer(
            serverHolder = ServerHolder(),
            tableLocationRegistry = TableLocationRegistry(),
            presentationCleaner = TablePresentationCleaner(
                winCelebrationEffectScheduler = WinCelebrationEffectScheduler(EntitySpawnGateway(EntitySpawnRefusals()), ActiveTablePresentations { null }),
                activeTablePresentations = ActiveTablePresentations { null },
            ),
            presentationPublisher = DebugGameScenarioPresentationPublisher(
                publisher = publisher,
                moduleRegistry = MahjongModuleRegistryImpl(),
                componentRegistry = ComponentRegistryImpl(),
            ),
            matchLookup = object : PresentationMatchLookup {
                override fun currentGame(venueId: Uuid): Game? = current
            },
        )
    }

    private companion object {
        /** 測試使用的場地。 */
        val VENUE_ID: Uuid = Uuid.random()
    }
}
