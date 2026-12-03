package com.doublemoon1119.mahjongcraft.flow.server.state

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals

/**
 * 驗證歷史記錄要求以鎖內的條件為準：
 *
 * - 先佔住 [store] 的鎖再送出 [request]，要求跑到等鎖為止，條件在送出時有效、等鎖期間改為失效。放行後權威狀態完全不變，
 *   也沒有標記成需要保存。
 * - 同一個要求以有效條件再送一次，權威狀態確實改變，證明上一步沒有改變不是因為要求本身無效。
 *
 * @param store 已載入測試狀態的權威狀態。
 * @param request 帶入條件送出要求。
 */
internal suspend fun assertStaleHistoryRequestIgnored(
    store: AuthoritativeStateStore,
    request: suspend (shouldApply: () -> Boolean) -> Unit,
) = coroutineScope {
    store.markClean()
    val before = store.snapshot()
    val holding = CompletableDeferred<Unit>()
    val release = CompletableDeferred<Unit>()
    val holder = launch {
        store.update { state ->
            holding.complete(Unit)
            release.await()
            AuthoritativeStateUpdate(state, Unit)
        }
    }
    holding.await()
    var stillValid = true
    val stale = async(start = CoroutineStart.UNDISPATCHED) { request { stillValid } }

    stillValid = false
    release.complete(Unit)
    holder.join()
    stale.await()

    assertEquals(before, store.snapshot())
    assertFalse(store.isDirty())
    request { true }
    assertNotEquals(before, store.snapshot())
}
