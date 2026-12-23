package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.seating.v0.SeatRequest
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.Marker
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** 驗證空席查詢只由安裝它的服務解除，不會清掉之後安裝的查詢；實體所在的存檔不接受查詢時不呼叫實作。 */
class MahjongRoomsRegistrationTest {
    /** 測試結束後解除留下的登記。 */
    private val installed = mutableListOf<MahjongRooms.Registration>()

    /** 每個測試先讓存檔接受查詢。 */
    @BeforeTest
    fun admitQueries() {
        MahjongRooms.installAdmission { true }
    }

    /** 解除這個測試安裝的登記並恢復初始的不接受，不影響其他測試。 */
    @AfterTest
    fun uninstallInstalled() {
        installed.forEach(MahjongRooms::uninstall)
        MahjongRooms.installAdmission { false }
    }

    /** 實體所在的存檔不接受查詢（開服中或關服中）時回傳空清單，不呼叫實作。 */
    @Test
    fun `a world that does not admit queries returns no vacancies`() {
        val entity = WorldRuntimeTestSupport.allocate(Marker::class.java)
        val calls = mutableListOf<String>()
        MahjongRooms.install(recording(calls, "query")).also(installed::add)
        MahjongRooms.installAdmission { false }

        assertEquals(emptyList(), MahjongRooms.findVacancies(entity))
        assertNull(MahjongRooms.findMembership(entity))
        assertEquals(emptyList(), calls)
    }

    /** 舊登記晚到的解除不影響新登記；新登記解除後查詢回傳空清單，也不再呼叫任何實作。 */
    @Test
    fun `a late uninstall of an old query keeps the newer one`() {
        val entity = WorldRuntimeTestSupport.allocate(Marker::class.java)
        val calls = mutableListOf<String>()
        val old = MahjongRooms.install(recording(calls, "old")).also(installed::add)
        val current = MahjongRooms.install(recording(calls, "current")).also(installed::add)

        MahjongRooms.uninstall(old)
        MahjongRooms.findVacancies(entity)
        MahjongRooms.uninstall(current)
        val afterUninstall = MahjongRooms.findVacancies(entity)

        assertEquals(listOf("current"), calls)
        assertEquals(emptyList(), afterUninstall)
    }

    /**
     * 只記錄被呼叫的房間服務。
     *
     * @param calls 記錄的去處。
     * @param name 記錄的內容。
     * @return 沒有任何席位的房間服務。
     */
    private fun recording(calls: MutableList<String>, name: String): MahjongRoomAccess = object : MahjongRoomAccess {
        override fun findVacancies(entity: Entity, maximumDistance: Double): List<RoomVacancy> = emptyList<RoomVacancy>().also { calls += name }

        override fun findMembership(entity: Entity): RoomMembership? = null.also { calls += name }

        override fun trySit(entity: Entity, seat: SeatRequest): Boolean = false.also { calls += name }
    }
}
