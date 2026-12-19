package com.doublemoon1119.mahjongcraft.flow.client.automatic

import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.AutomaticControlUpdateRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.AutomaticControlUpdateResult
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.AutomaticControlUpdateResultKind
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.PlayerAutomaticControlSnapshot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [ClientAutomaticControlStateStore] 的用戶端暫存生命週期與版本規則。 */
class ClientAutomaticControlStateStoreTest {
    /** 依名稱建立的要求識別碼。 */
    private val requestIds = mutableMapOf<String, Uuid>()

    /** 相同對局不接受較舊或同修訂快照。 */
    @Test
    fun `same game rejects an older or equal snapshot`() {
        val store = ClientAutomaticControlStateStore()
        val gameId = Uuid.random()
        val newer = snapshot(gameId, 4L, setOf("auto:new"))

        assertTrue(store.applySnapshot(newer))
        assertFalse(store.applySnapshot(snapshot(gameId, 3L, setOf("auto:old"))))
        assertFalse(store.applySnapshot(newer))
        assertEquals(newer, store.snapshot())
    }

    /** 同修訂的快照只在規則強制打開的控制改變時採用，觀察者視圖與請求回覆都一樣。 */
    @Test
    fun `an equal revision with different forced controls replaces the snapshot`() {
        val store = ClientAutomaticControlStateStore()
        val gameId = Uuid.random()
        val unlocked = snapshot(gameId, 4L, setOf("auto:one"))
        val locked = unlocked.copy(forcedControlIds = setOf("auto:one"))

        assertTrue(store.applySnapshot(unlocked))
        assertTrue(store.applySnapshot(locked))
        assertFalse(store.applySnapshot(locked))
        assertTrue(store.applyReplySnapshot(unlocked))
        assertEquals(unlocked, store.snapshot())
    }

    /** 新對局可用較低修訂取代舊快照並清除待處理要求。 */
    @Test
    fun `different game replaces the snapshot even with a lower revision`() {
        val store = ClientAutomaticControlStateStore()
        val firstGame = Uuid.random()
        val secondGame = Uuid.random()
        store.applySnapshot(snapshot(firstGame, 9L, setOf("auto:first")))
        assertTrue(store.trySetPendingRequest(request("old-game").copy(gameId = firstGame)))

        val replacement = snapshot(secondGame, 1L, setOf("auto:second"))
        assertTrue(store.applySnapshot(replacement))
        assertEquals(replacement, store.snapshot())
        assertNull(store.pendingRequest())
    }

    /** 待處理要求不可被替換，匹配回覆會清除要求並更新快照。 */
    @Test
    fun `pending request cannot be replaced and matching result clears it`() {
        val store = ClientAutomaticControlStateStore()
        val first = request("first")
        val second = request("second")
        assertTrue(store.applySnapshot(snapshot(first.gameId, 1L, emptySet())))
        assertTrue(store.trySetPendingRequest(first))
        assertFalse(store.trySetPendingRequest(second))

        assertEquals(first, store.pendingRequest())
        assertFalse(store.applyResult(result(second.requestId, second.gameId, null)))
        assertEquals(first, store.pendingRequest())
        assertTrue(store.applyResult(result(first.requestId, first.gameId, snapshot(first.gameId, 2L, setOf("auto:accepted")))))
        assertNull(store.pendingRequest())
        assertEquals(setOf("auto:accepted"), store.snapshot()?.enabledControlIds)
    }

    /** 回覆帶來的快照只更新同一場已知的快照，不開始新的生命週期。 */
    @Test
    fun `a reply snapshot only advances the known snapshot of the same match`() {
        val store = ClientAutomaticControlStateStore()
        val gameId = Uuid.random()

        assertFalse(store.applyReplySnapshot(snapshot(gameId, 2L, setOf("auto:a"))))
        assertNull(store.snapshot())
        val known = snapshot(gameId, 2L, emptySet())
        assertTrue(store.applySnapshot(known))
        assertFalse(store.applyReplySnapshot(snapshot(gameId, 3L, setOf("auto:a"), matchId = Uuid.random())))
        assertFalse(store.applyReplySnapshot(snapshot(Uuid.random(), 3L, setOf("auto:a"))))
        assertFalse(store.applyReplySnapshot(snapshot(gameId, 2L, setOf("auto:a"))))
        assertEquals(known, store.snapshot())

        assertTrue(store.applyReplySnapshot(snapshot(gameId, 3L, setOf("auto:a"))))
        assertEquals(setOf("auto:a"), store.snapshot()?.enabledControlIds)
    }

    /** 不同對局即使要求識別碼相同，也不能清除待處理要求。 */
    @Test
    fun `matching request id from another game does not clear pending request`() {
        val store = ClientAutomaticControlStateStore()
        val pending = request("same-id")
        assertTrue(store.trySetPendingRequest(pending))
        val otherGameResult = AutomaticControlUpdateResult(
            requestId = pending.requestId,
            gameId = Uuid.random(),
            result = AutomaticControlUpdateResultKind.UNAVAILABLE,
            snapshot = null,
        )

        assertFalse(store.applyResult(otherGameResult))
        assertEquals(pending, store.pendingRequest())
    }

    /** 匹配回覆不以較舊快照覆蓋較新的本機快照。 */
    @Test
    fun `matching result cannot overwrite a newer local snapshot with stale snapshot`() {
        val store = ClientAutomaticControlStateStore()
        val request = request("request")
        assertTrue(store.trySetPendingRequest(request))
        val current = snapshot(request.gameId, 5L, setOf("auto:current"))
        store.applySnapshot(current)

        assertTrue(store.applyResult(result(request.requestId, request.gameId, snapshot(request.gameId, 4L, setOf("auto:stale")))))
        assertEquals(current, store.snapshot())
        assertNull(store.pendingRequest())
    }

    /** 清除狀態時移除快照與要求，但通知修訂保持單調遞增。 */
    @Test
    fun `clear removes snapshot and pending request but keeps notification monotonicity`() {
        val store = ClientAutomaticControlStateStore()
        store.applySnapshot(snapshot(Uuid.random(), 1L, emptySet()))
        assertTrue(store.trySetPendingRequest(request("request")))
        val revisionBeforeClear = store.notificationRevision()

        store.clear()

        assertNull(store.snapshot())
        assertNull(store.pendingRequest())
        assertTrue(store.notificationRevision() > revisionBeforeClear)
        val revisionAfterClear = store.notificationRevision()
        store.clear()
        assertEquals(revisionAfterClear, store.notificationRevision())
    }

    /** 桌子移除只清除相符對局，不會誤刪另一局的控制狀態。 */
    @Test
    fun `clear table only removes matching game state`() {
        val store = ClientAutomaticControlStateStore()
        val gameId = Uuid.random()
        store.applySnapshot(snapshot(gameId, 1L, emptySet()))

        store.clearTable(Uuid.random())
        assertEquals(gameId, store.snapshot()?.gameId)

        store.clearTable(gameId)
        assertNull(store.snapshot())
    }

    /**
     * 建立測試用自動控制更新要求。
     *
     * @param id 要求的名稱。同一名稱得到同一個要求識別碼。
     * @return 使用新對局識別碼及空控制集合的要求。
     */
    private fun request(id: String): AutomaticControlUpdateRequest = AutomaticControlUpdateRequest(
        requestId = requestIds.getOrPut(id) { Uuid.random() },
        gameId = Uuid.random(),
        matchId = MATCH_ID,
        expectedRevision = 0L,
        enabledControlIds = emptySet(),
    )

    /**
     * 建立測試用自動控制快照。
     *
     * @param gameId 對局識別碼。
     * @param revision 快照修訂。
     * @param enabled 已啟用控制識別碼。
     * @param matchId 快照所屬的場次。
     * @return 支援及啟用集合相同的快照。
     */
    private fun snapshot(gameId: Uuid, revision: Long, enabled: Set<String>, matchId: Uuid = MATCH_ID): PlayerAutomaticControlSnapshot = PlayerAutomaticControlSnapshot(
        gameId = gameId,
        matchId = matchId,
        ruleModuleId = "mahjongcraft:riichi",
        revision = revision,
        supportedControlIds = enabled,
        enabledControlIds = enabled,
    )

    /**
     * 建立測試用已接受結果。
     *
     * @param requestId 要求識別碼。
     * @param gameId 對局識別碼。
     * @param snapshot 可選的回覆快照。
     * @return 已接受的更新結果。
     */
    private fun result(
        requestId: Uuid,
        gameId: Uuid,
        snapshot: PlayerAutomaticControlSnapshot?,
    ): AutomaticControlUpdateResult = AutomaticControlUpdateResult(
        requestId = requestId,
        gameId = gameId,
        result = AutomaticControlUpdateResultKind.ACCEPTED,
        snapshot = snapshot,
    )

    private companion object {
        /** 測試預設使用的場次識別碼。 */
        val MATCH_ID = Uuid.random()
    }
}
