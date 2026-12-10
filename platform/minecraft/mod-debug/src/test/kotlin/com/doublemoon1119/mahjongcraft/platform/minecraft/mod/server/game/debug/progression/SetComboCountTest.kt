package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.progression

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/** 驗證開發用的本場數指令在同一次寫入中排入呈現。 */
class SetComboCountTest {
    /** 寫入帶著證明，呈現在寫入返回之前以寫入後的對局排入；本場數沒有改變時也排入一次。 */
    @Test
    fun `the combo count is presented from its write, changed or not`() = runTest {
        val store = AuthoritativeStateStore(enforcesVenueWriteProofs = true)
        val repository = componentValidatedGameRepository(store)
        val tableState = FakeTableStateFactory.create()
        repository.setTableState(tableState)
        val published = mutableListOf<Game>()

        assertEquals("Set the combo count to 3", setComboCount(tableState.id, 3, repository) { published += it })
        val afterChange = published.toList()
        assertEquals("Set the combo count to 3", setComboCount(tableState.id, 3, repository) { published += it })

        val stored = store.getGame(tableState.id)
        assertEquals(listOf(stored), afterChange)
        assertEquals(listOf(stored, stored), published)
        assertEquals(3, stored?.tableState?.comboCount)
    }

    /** 沒有對局時不寫入也不排入。 */
    @Test
    fun `a missing game is reported without presenting`() = runTest {
        val repository = componentValidatedGameRepository(AuthoritativeStateStore(enforcesVenueWriteProofs = true))
        val published = mutableListOf<Game>()

        assertEquals("Game not found", setComboCount(Uuid.random(), 3, repository) { published += it })

        assertEquals(emptyList(), published)
    }
}
