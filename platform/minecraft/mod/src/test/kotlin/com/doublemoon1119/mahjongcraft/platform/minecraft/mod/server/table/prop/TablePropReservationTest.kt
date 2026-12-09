package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.prop

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.EntitySpawnRefusals
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity.EntitySpawnGateway
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TablePropRefreshQueue
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.CenterReservation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableLocation
import net.minecraft.server.MinecraftServer
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證桌中央預約以確切的預約登記、生效與釋放，且不跨伺服器 session 沿用。 */
class TablePropReservationTest {
    /** 預約要先登記才能生效；釋放已生效的預約、桌子已沒有其他生效中的預約時需要重擺；同一份預約只釋放一次。 */
    @Test
    fun `a reservation is activated only after it is registered and released once`() {
        val presenter = presenter()
        val reservation = CenterReservation(Uuid.random(), 1)

        assertFalse(presenter.activateCenter(reservation))
        presenter.reserveCenterPending(reservation)
        assertTrue(presenter.activateCenter(reservation))
        assertTrue(presenter.releaseCenter(reservation))
        assertFalse(presenter.releaseCenter(reservation))
        assertFalse(presenter.activateCenter(reservation))
    }

    /** 釋放還沒生效的預約不需要重擺。 */
    @Test
    fun `releasing a pending reservation needs no repaint`() {
        val presenter = presenter()
        val reservation = CenterReservation(Uuid.random(), 1)
        presenter.reserveCenterPending(reservation)

        assertFalse(presenter.releaseCenter(reservation))
        assertFalse(presenter.activateCenter(reservation))
    }

    /** 同一桌的另一份預約仍生效時，釋放其中一份不需要重擺；最後一份釋放時才需要。 */
    @Test
    fun `the center stays reserved while another reservation is active`() {
        val presenter = presenter()
        val tableId = Uuid.random()
        val older = CenterReservation(tableId, 1)
        val newer = CenterReservation(tableId, 2)
        listOf(older, newer).forEach { reservation ->
            presenter.reserveCenterPending(reservation)
            presenter.activateCenter(reservation)
        }

        assertFalse(presenter.releaseCenter(older))
        assertTrue(presenter.releaseCenter(newer))
    }

    /** 清除桌上物件不影響預約；預約由持有者釋放。 */
    @Test
    fun `clearing the table keeps its reservations`() {
        val presenter = presenter()
        val reservation = CenterReservation(Uuid.random(), 5)
        presenter.reserveCenterPending(reservation)
        presenter.activateCenter(reservation)

        presenter.clearTable(reservation.tableId, TableLocation("minecraft:overworld", 0, 64, 0))

        assertTrue(presenter.releaseCenter(reservation))
    }

    /** 不同桌子的預約獨立，換 session 後全部清除。 */
    @Test
    fun `reservations are isolated by table and reset on a new session`() {
        val presenter = presenter()
        val first = CenterReservation(Uuid.random(), 3)
        val second = CenterReservation(Uuid.random(), 4)
        listOf(first, second).forEach { reservation ->
            presenter.reserveCenterPending(reservation)
            presenter.activateCenter(reservation)
        }

        assertTrue(presenter.releaseCenter(first))
        assertFalse(presenter.releaseCenter(CenterReservation(second.tableId, first.reservationId)))
        presenter.resetSession()
        assertFalse(presenter.releaseCenter(second))
    }

    /**
     * 建立伺服器沒有任何已載入世界的呈現器，測試預約狀態不觸碰原生世界。
     *
     * @return 測試用的原生桌面呈現器。
     */
    private fun presenter(): EntityTablePropPresenter = EntityTablePropPresenter(
        server = WorldRuntimeTestSupport.server().also { WorldRuntimeTestSupport.put(it, MinecraftServer::class.java, "levels", emptyMap<Any, Any>()) },
        spawnGateway = EntitySpawnGateway(EntitySpawnRefusals()),
        kindRegistry = TablePropKindRegistryImpl(),
        refreshQueue = TablePropRefreshQueue(),
    )
}
