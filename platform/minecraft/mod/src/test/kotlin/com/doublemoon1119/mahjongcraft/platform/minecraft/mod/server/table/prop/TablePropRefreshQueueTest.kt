package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.prop

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證桌面物件重擺請求的合併、擁有者保留與 session 隔離。 */
class TablePropRefreshQueueTest {
    /** 同一桌的重複載入事件只保留一筆，其他桌仍依登記順序保留。 */
    @Test
    fun `duplicate table requests are coalesced`() {
        val queue = TablePropRefreshQueue()
        val session = Any()
        val first = Uuid.random()
        val second = Uuid.random()
        queue.startSession(session)
        queue.enqueue(session, first)
        queue.enqueue(session, first)
        queue.enqueue(session, second)

        assertEquals(listOf(first, second), queue.drain(session).map(TablePropRefreshRequest::tableId))
        assertFalse(queue.hasPending(session))
    }

    /** 舊 session 的請求不會被新 session 讀取或重新加入。 */
    @Test
    fun `requests do not cross sessions`() {
        val queue = TablePropRefreshQueue()
        val oldSession = Any()
        val newSession = Any()
        val oldTable = Uuid.random()
        val newTable = Uuid.random()
        queue.startSession(oldSession)
        queue.enqueue(oldSession, oldTable)
        queue.startSession(newSession)

        assertTrue(queue.drain(oldSession).isEmpty())
        queue.enqueue(oldSession, oldTable)
        queue.enqueue(newSession, newTable)
        assertEquals(listOf(newTable), queue.drain(newSession).map(TablePropRefreshRequest::tableId))
    }

    /** 同一桌的環境請求與各場的擁有者請求合併成一筆，彼此不取代；放回的請求與期間新加入的再合併。 */
    @Test
    fun `environment and owner requests are merged without replacing each other`() {
        val queue = TablePropRefreshQueue()
        val session = Any()
        val tableId = Uuid.random()
        val older = Uuid.random()
        val newer = Uuid.random()
        queue.startSession(session)
        queue.enqueueOwned(session, tableId, older)
        queue.enqueue(session, tableId)
        queue.enqueueOwned(session, tableId, newer)

        val drained = queue.drain(session).single()
        assertEquals(TablePropRefreshRequest(tableId, environment = true, owners = setOf(older, newer)), drained)

        queue.enqueueOwned(session, tableId, newer)
        queue.requeue(session, TablePropRefreshRequest(tableId, environment = true, owners = setOf(older)))
        assertEquals(listOf(TablePropRefreshRequest(tableId, environment = true, owners = setOf(newer, older))), queue.drain(session))
    }

    /** 取出時只留下目前場次的擁有者請求；只有過時擁有者的請求整筆丟棄；環境請求一律保留，只在有對局時畫目前場次。 */
    @Test
    fun `stale owners are dropped and the environment flag survives`() {
        val tableId = Uuid.random()
        val stale = Uuid.random()
        val current = Uuid.random()

        assertNull(TablePropRefreshRequest(tableId, environment = false, owners = setOf(stale)).keepingOwner(current))
        val owned = assertNotNull(TablePropRefreshRequest(tableId, environment = false, owners = setOf(stale, current)).keepingOwner(current))
        assertEquals(setOf(current), owned.owners)
        assertTrue(owned.drawsMatch(current))
        val environment = assertNotNull(TablePropRefreshRequest(tableId, environment = true, owners = setOf(stale)).keepingOwner(currentMatchId = null))
        assertEquals(emptySet(), environment.owners)
        assertFalse(environment.drawsMatch(currentMatchId = null))
        assertTrue(environment.drawsMatch(current))
        assertFalse(TablePropRefreshRequest(tableId, environment = false, owners = setOf(stale)).drawsMatch(current))
    }
}
