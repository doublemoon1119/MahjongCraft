package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.restore

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.failure.ExtensionCallFailureReporter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context.FakePresentationMatchLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context.TableContextResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.PresentedTables
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.TablePropRestoreDebt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.TablePropRestoreDebts
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.TablePropRestoreOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.TableTileArranger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.prop.TablePropRefreshQueue
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.prop.TablePropRefreshRequest
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.TablePropDescriberRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.TablePropPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.TablePropPresentationResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.TablePropPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.TableTileLayoutProfileRegistryImpl
import net.minecraft.server.MinecraftServer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證桌面物件重擺只作用於提出的那一場：過時的場次只退休自己的債務，不擺放；佇列請求執行時才決定場次。 */
class TablePropRestorationTest {
    /** 提出重擺的場次已不是目前場次時不擺放，只退休不屬於目前場次的債務；目前那一場的債務留著。 */
    @Test
    fun `a stale owner's repaint only retires its debt`() {
        val fixture = Fixture()
        val stale = Uuid.random()
        val current = fixture.matches.host(fixture.tableId).matchId
        fixture.debts.owe(fixture.tableId, stale)
        fixture.debts.owe(fixture.tableId, current)

        fixture.restoration.repaintOwned(fixture.server, fixture.tableId, stale, "test", scheduleRetry = true)

        assertTrue(fixture.presenter.presented.isEmpty())
        assertEquals(listOf(TablePropRestoreDebt(fixture.tableId, current)), fixture.debts.owedDebts())
        assertTrue(fixture.queue.drain(fixture.server).isEmpty())
    }

    /** 修復欠下的重擺時，過時場次的債務退休、不嘗試擺放。 */
    @Test
    fun `repairing retires the debts of a match that is no longer current`() {
        val fixture = Fixture()
        fixture.matches.host(fixture.tableId)
        fixture.debts.owe(fixture.tableId, Uuid.random())

        fixture.restoration.repairOwed(fixture.server)

        assertTrue(fixture.presenter.presented.isEmpty())
        assertTrue(fixture.debts.owedDebts().isEmpty())
    }

    /** 佇列請求只有過時場次的擁有者請求時不擺放目前那一場，只退休過時的債務。 */
    @Test
    fun `a request of another match does not draw the current match`() {
        val fixture = Fixture()
        fixture.matches.host(fixture.tableId)
        val stale = Uuid.random()
        fixture.debts.owe(fixture.tableId, stale)

        fixture.restoration.repaintRequested(fixture.server, TablePropRefreshRequest(fixture.tableId, environment = false, owners = setOf(stale)))

        assertTrue(fixture.presenter.presented.isEmpty())
        assertTrue(fixture.debts.owedDebts().isEmpty())
    }

    /**
     * 場地沒有對局時不清桌面物件：
     *
     * - 搜尋範圍還沒就緒時只把環境請求放回佇列，擁有者請求結束。
     * - 桌子位置已刪除時請求完成，不放回。
     */
    @Test
    fun `a room keeps its props and only the environment request waits for the area`() {
        val fixture = Fixture()
        fixture.locations.put(fixture.tableId, TableLocation("minecraft:overworld", 0, 64, 0))
        val request = TablePropRefreshRequest(fixture.tableId, environment = true, owners = setOf(Uuid.random()))

        fixture.restoration.repaintRequested(fixture.server, request)

        assertEquals(listOf(TablePropRefreshRequest(fixture.tableId, environment = true, owners = emptySet())), fixture.queue.drain(fixture.server))
        assertEquals(0, fixture.presenter.clears)

        fixture.locations.remove(fixture.tableId)
        fixture.restoration.repaintRequested(fixture.server, request)

        assertTrue(fixture.queue.drain(fixture.server).isEmpty())
        assertEquals(0, fixture.presenter.clears)
    }

    /** 場地有對局、搜尋範圍未就緒時，佇列請求中仍有效的部分原樣放回：環境請求保留，只留下目前場次的擁有者請求。 */
    @Test
    fun `a waiting request keeps its environment flag`() {
        val fixture = Fixture()
        val current = fixture.matches.host(fixture.tableId).matchId
        fixture.locations.put(fixture.tableId, TableLocation("minecraft:overworld", 0, 64, 0))

        fixture.restoration.repaintRequested(fixture.server, TablePropRefreshRequest(fixture.tableId, environment = true, owners = setOf(current, Uuid.random())))

        assertEquals(listOf(TablePropRefreshRequest(fixture.tableId, environment = true, owners = setOf(current))), fixture.queue.drain(fixture.server))
        assertTrue(fixture.presenter.presented.isEmpty())
    }

    /** 取出請求時以同一次取樣退休過時場次的債務，即使整筆請求因此被丟棄；目前場次的債務與請求留著。 */
    @Test
    fun `claiming a request retires the debts of dropped owners`() {
        val fixture = Fixture()
        val stale = Uuid.random()
        fixture.debts.owe(fixture.tableId, stale)

        assertNull(fixture.restoration.claimRequest(TablePropRefreshRequest(fixture.tableId, environment = false, owners = setOf(stale))))
        assertTrue(fixture.debts.owedDebts().isEmpty())

        val current = fixture.matches.host(fixture.tableId).matchId
        fixture.debts.owe(fixture.tableId, stale)
        fixture.debts.owe(fixture.tableId, current)
        val claimed = fixture.restoration.claimRequest(TablePropRefreshRequest(fixture.tableId, environment = false, owners = setOf(stale, current)))

        assertEquals(TablePropRefreshRequest(fixture.tableId, environment = false, owners = setOf(current)), claimed)
        assertEquals(listOf(TablePropRestoreDebt(fixture.tableId, current)), fixture.debts.owedDebts())
    }

    /**
     * 待重擺的債務每次都交出一個那一場的請求，所以世界不可用而被丟棄的請求之後仍會再交出；還清之後不再交出。
     */
    @Test
    fun `a due repaint is requested again after its request was dropped`() {
        val fixture = Fixture()
        val current = fixture.matches.host(fixture.tableId).matchId
        fixture.debts.owe(fixture.tableId, current)
        fixture.debts.markRepaintDue(fixture.tableId, current)
        val owned = listOf(TablePropRefreshRequest(fixture.tableId, environment = false, owners = setOf(current)))

        fixture.restoration.requestDueRepaints(fixture.server)
        assertEquals(owned, fixture.queue.drain(fixture.server), "The first request is dropped")
        fixture.restoration.requestDueRepaints(fixture.server)
        assertEquals(owned, fixture.queue.drain(fixture.server))

        fixture.debts.record(fixture.tableId, current, TablePropRestoreOutcome.Settled)
        fixture.restoration.requestDueRepaints(fixture.server)
        assertEquals(emptyList(), fixture.queue.drain(fixture.server))
    }

    /** 一張桌子的重擺與它用到的元件；伺服器沒有任何已載入的世界。 */
    private class Fixture {
        /** 桌子。 */
        val tableId: Uuid = Uuid.random()

        /** 沒有已載入世界的伺服器。 */
        val server: MinecraftServer = WorldRuntimeTestSupport.server().also { WorldRuntimeTestSupport.put(it, MinecraftServer::class.java, "levels", emptyMap<Any, Any>()) }

        /** 場地目前的對局。 */
        val matches = FakePresentationMatchLookup()

        /** 桌子位置。 */
        val locations = TableLocationRegistry()

        /** 重擺債務。 */
        val debts = TablePropRestoreDebts()

        /** 重擺請求。 */
        val queue = TablePropRefreshQueue().apply { startSession(server) }

        /** 記錄擺放與清除的桌面物件呈現。 */
        val presenter = RecordingTablePropPresenter()

        /** 受測的重擺。 */
        val restoration = TablePropRestoration(
            tablePropPresenter = presenter,
            tableContexts = TableContextResolver(locations),
            arranger = TableTileArranger(
                moduleRegistry = MahjongModuleRegistryImpl(),
                componentRegistry = ComponentRegistryImpl(),
                tableTileLayoutProfileRegistry = TableTileLayoutProfileRegistryImpl(),
                tablePropDescriberRegistry = TablePropDescriberRegistryImpl(ExtensionFailurePolicy.Default, ExtensionCallFailureReporter.NONE),
            ),
            moduleRegistry = MahjongModuleRegistryImpl(),
            matchLookup = matches,
            presentedTables = PresentedTables(),
            restoreDebts = debts,
            tablePropRefreshQueue = queue,
            tableLocationRegistry = locations,
        )
    }

    /** 記錄擺放與清除的桌面物件呈現。 */
    private class RecordingTablePropPresenter : TablePropPresenter {
        /** 依序擺放的呈現。 */
        val presented = mutableListOf<TablePropPresentation>()

        /** 清除的次數。 */
        var clears = 0

        override fun present(presentation: TablePropPresentation): TablePropPresentationResult {
            presented += presentation
            return TablePropPresentationResult.PRESENTED
        }

        override fun clear(tableId: Uuid, matchId: Uuid, tableLocation: TableLocation): Int {
            clears++
            return 0
        }

        override fun clearTable(tableId: Uuid, tableLocation: TableLocation): Int {
            clears++
            return 0
        }
    }
}
