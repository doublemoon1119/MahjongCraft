package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import net.minecraft.world.entity.Marker
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證空席查詢只由安裝它的服務解除，不會清掉之後安裝的查詢。 */
class MahjongRoomsRegistrationTest {
    /** 測試結束後解除留下的登記。 */
    private val installed = mutableListOf<MahjongRooms.Registration>()

    /** 解除這個測試安裝的登記，不影響其他測試。 */
    @AfterTest
    fun uninstallInstalled() {
        installed.forEach(MahjongRooms::uninstall)
    }

    /** 舊登記晚到的解除不影響新登記；新登記解除後查詢回傳空清單，也不再呼叫任何實作。 */
    @Test
    fun `a late uninstall of an old query keeps the newer one`() {
        val entity = WorldRuntimeTestSupport.allocate(Marker::class.java)
        val calls = mutableListOf<String>()
        val old = MahjongRooms.install { _, _ -> emptyList<RoomVacancy>().also { calls += "old" } }.also(installed::add)
        val current = MahjongRooms.install { _, _ -> emptyList<RoomVacancy>().also { calls += "current" } }.also(installed::add)

        MahjongRooms.uninstall(old)
        MahjongRooms.findVacancies(entity)
        MahjongRooms.uninstall(current)
        val afterUninstall = MahjongRooms.findVacancies(entity)

        assertEquals(listOf("current"), calls)
        assertEquals(emptyList(), afterUninstall)
    }
}
