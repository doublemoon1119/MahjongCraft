package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event

import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.EntitySpawnRefusals
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.RemovedMatchClearListeners
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ActiveTablePresentations
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.ActiveDiceRolls
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity.EntitySpawnGateway
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.busy.TablePresentationBusyTracker
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context.StorePresentationMatchLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening.OpeningControls
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening.RetirementObligation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.PresentedTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.PresentedTables
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.TableActivations
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation.TablePresentationCleaner
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation.WinCelebrationEffectScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.adoption.LoadedManagedEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.adoption.TableAdoptionCandidates
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.TablePropPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.TablePropPresentationResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.TablePropPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證清除被移除的場次只清那一場：之後開的新場的表演識別碼、忙碌標記、開局與呈現結果都留著。 */
class RemovedMatchCleanupTest {
    /** 被移除的那一場執行清除前，場地已開了下一場並裝上自己的資源：只清被移除那一場的，下一場的全部留著。 */
    @Test
    fun `a newer match installed before the cleanup runs keeps its resources`() {
        val fixture = Fixture()
        val removedKey = checkNotNull(fixture.presentations.admit(fixture.venueId, fixture.removed))
        fixture.busyTracker.beginPending(fixture.venueId, fixture.removed, "removed")
        val removedOpening = checkNotNull(fixture.openingControls.joinOrInstall(fixture.venueId, fixture.removed, 0L, 0) { true })
        val log = mutableListOf<String>()
        assertTrue(fixture.openingControls.publishResource(removedOpening, fixture.resource("removed", fixture.removed, log)))

        fixture.currentMatch = fixture.next
        val nextKey = checkNotNull(fixture.presentations.admit(fixture.venueId, fixture.next))
        fixture.busyTracker.beginPending(fixture.venueId, fixture.next, "next")
        val nextOpening = checkNotNull(fixture.openingControls.joinOrInstall(fixture.venueId, fixture.next, 0L, 0) { true })
        val nextResource = fixture.resource("next", fixture.next, log)
        assertTrue(fixture.openingControls.publishResource(nextOpening, nextResource))
        val nextPresented = fixture.presented(fixture.next)
        fixture.presentedTables[fixture.venueId] = nextPresented

        fixture.cleanup.clear(fixture.venueId, fixture.removed)

        assertFalse(fixture.presentations.isActive(fixture.venueId, removedKey))
        assertTrue(fixture.presentations.isActive(fixture.venueId, nextKey))
        assertEquals(listOf("next"), fixture.busyTracker.pendingOperations(fixture.venueId))
        assertEquals(listOf("removed"), log)
        assertTrue(fixture.openingControls.isCurrent(nextOpening))
        assertFalse(nextResource.isFulfilled)
        assertSame(nextPresented, fixture.presentedTables[fixture.venueId])
        assertEquals(listOf(fixture.removed), fixture.tableProps.forgotten)
    }

    /** 場地上仍是被移除那一場的開局與呈現結果時：開局退休、它的資源履行，呈現結果移除。 */
    @Test
    fun `the removed match's own opening and presentation are retired`() {
        val fixture = Fixture()
        val opening = checkNotNull(fixture.openingControls.joinOrInstall(fixture.venueId, fixture.removed, 0L, 0) { true })
        val log = mutableListOf<String>()
        assertTrue(fixture.openingControls.publishResource(opening, fixture.resource("removed", fixture.removed, log)))
        fixture.presentedTables[fixture.venueId] = fixture.presented(fixture.removed)
        fixture.currentMatch = null

        fixture.cleanup.clear(fixture.venueId, fixture.removed)

        assertTrue(opening.invalidated)
        assertEquals(listOf("removed"), log)
        assertNull(fixture.presentedTables[fixture.venueId])
        assertEquals(listOf(fixture.venueId to fixture.removed), fixture.cleared)
    }

    /** 一項清除失敗只記錄，不往外丟，其他項目與之後的通知照常完成。 */
    @Test
    fun `a failing step does not escape the cleanup`() {
        val fixture = Fixture(tablePropsFail = true)
        fixture.presentedTables[fixture.venueId] = fixture.presented(fixture.removed)

        fixture.cleanup.clear(fixture.venueId, fixture.removed)

        assertNull(fixture.presentedTables[fixture.venueId])
        assertEquals(listOf(fixture.removed), fixture.tableProps.forgotten)
        assertEquals(listOf(fixture.venueId to fixture.removed), fixture.cleared)
    }

    /**
     * 一個場地的清除與它用到的元件。
     *
     * @param tablePropsFail 桌面物件的清除是否丟出例外。
     */
    private class Fixture(tablePropsFail: Boolean = false) {
        /** 場地。 */
        val venueId: Uuid = Uuid.random()

        /** 被移除的場次。 */
        val removed: Uuid = Uuid.random()

        /** 之後開的場次。 */
        val next: Uuid = Uuid.random()

        /** 場地目前的場次。 */
        var currentMatch: Uuid? = removed

        /** 各張桌子的表演識別碼。 */
        val presentations = ActiveTablePresentations { currentMatch }

        /** 權威狀態。 */
        private val store = AuthoritativeStateStore()

        /** 忙碌標記。 */
        val busyTracker = TablePresentationBusyTracker(StorePresentationMatchLookup(store), TableLocationRegistry()).apply { markSeeded() }

        /** 開局控制。 */
        val openingControls = OpeningControls()

        /** 呈現結果。 */
        val presentedTables = PresentedTables()

        /** 記錄忘記場景的桌面物件呈現。 */
        val tableProps = RecordingTablePropPresenter(fails = tablePropsFail)

        /** 清除之後通知的場地與場次。 */
        val cleared = mutableListOf<Pair<Uuid, Uuid>>()

        /** 受測的清除。 */
        val cleanup = RemovedMatchCleanup(
            presentationCleaner = TablePresentationCleaner(
                winCelebrationEffectScheduler = WinCelebrationEffectScheduler(EntitySpawnGateway(EntitySpawnRefusals(), TableActivations.UNTRACKED), presentations),
                activeTablePresentations = presentations,
            ),
            effectScheduler = WinCelebrationEffectScheduler(EntitySpawnGateway(EntitySpawnRefusals(), TableActivations.UNTRACKED), presentations),
            busyTracker = busyTracker,
            openingControls = openingControls,
            presentedTables = presentedTables,
            tablePropPresenter = tableProps,
            loadedManagedEntities = LoadedManagedEntities(store, presentations, ActiveDiceRolls { currentMatch }, TableActivations.UNTRACKED, TableAdoptionCandidates()),
            clearListeners = RemovedMatchClearListeners().apply { register { venueId, matchId -> cleared += venueId to matchId } },
        )

        /**
         * 一份屬於 [matchId] 的開局清理，履行時把 [name] 記到 [log]。
         *
         * @param name 名稱。
         * @param matchId 所屬場次。
         * @param log 履行紀錄。
         * @return 清理。
         */
        fun resource(name: String, matchId: Uuid, log: MutableList<String>) = RetirementObligation(name, matchId, listOf(name to { log += name }))

        /**
         * 一份已呈現的桌況。
         *
         * @param matchId 呈現所屬的場次。
         * @return 沒有擺放的呈現結果。
         */
        fun presented(matchId: Uuid) = PresentedTable(matchId = matchId, openingGeneration = 0L, tableState = FakeTableStateFactory.create(), arrangement = null)
    }

    /**
     * 記錄忘記哪些場次的桌面物件呈現。
     *
     * @property fails 忘記場景時是否丟出例外（仍先記錄）。
     */
    private class RecordingTablePropPresenter(private val fails: Boolean) : TablePropPresenter {
        /** 依序忘記的場次。 */
        val forgotten = mutableListOf<Uuid>()

        override fun present(presentation: TablePropPresentation): TablePropPresentationResult = TablePropPresentationResult.PRESENTED

        override fun clear(tableId: Uuid, matchId: Uuid, tableLocation: TableLocation): Int = 0

        override fun clearTable(tableId: Uuid, tableLocation: TableLocation): Int = 0

        override fun forgetMatch(tableId: Uuid, matchId: Uuid) {
            forgotten += matchId
            check(!fails) { "forget failed" }
        }
    }
}
