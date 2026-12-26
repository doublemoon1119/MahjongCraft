package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.admin

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import com.doublemoon1119.mahjongcraft.rules.testing.testServerSessionAuthority
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/** 管理指令列出的牌桌與代表牌桌的文字。 */
class RunningTablesTest {
    /** 主世界只用座標，其他維度加上維度，查不到位置時用識別碼，負座標照樣分得開。 */
    @Test
    fun `tables are named by their location`() {
        val tableId = Uuid.fromLongs(0, 1)

        assertEquals("12_64_-7", runningTableToken(tableId, TableLocation("minecraft:overworld", 12, 64, -7)))
        assertEquals("minecraft:the_nether/12_64_-7", runningTableToken(tableId, TableLocation("minecraft:the_nether", 12, 64, -7)))
        assertEquals(tableId.toString(), runningTableToken(tableId, location = null))
    }

    /** 列出所有進行中的對局，包含沒有位置資料的牌桌，依指令文字排序；沒有對局時為空。 */
    @Test
    fun `every running match is listed`() = runTest {
        val located = Uuid.fromLongs(0, 1)
        val unknown = Uuid.fromLongs(0, 2)
        val store = AuthoritativeStateStore()
        val locations = TableLocationRegistry().apply { put(located, TableLocation("minecraft:the_end", 1, 2, 3)) }
        val tables = RunningTables(authority = testServerSessionAuthority(store), locations = locations)
        assertEquals(emptyList(), tables.list())

        store.load(state = AuthoritativeStateSnapshot(games = listOf(located, unknown).associateWith(::game)))

        assertEquals(listOf(unknown.toString() to unknown, "minecraft:the_end/1_2_3" to located), tables.list().map { it.token to it.game.id })
    }

    /**
     * 建立一場進行中的對局。
     *
     * @param tableId 牌桌識別碼。
     * @return 對局。
     */
    private fun game(tableId: Uuid): Game = Game(
        tableState = FakeTableStateFactory.create(id = tableId, players = List(4) { FakeMahjongPlayerFactory.create() }),
        flowConfig = GameFlowConfig(),
    )
}
