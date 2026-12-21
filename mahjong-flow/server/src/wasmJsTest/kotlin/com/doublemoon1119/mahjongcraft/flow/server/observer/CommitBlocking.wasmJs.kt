package com.doublemoon1119.mahjongcraft.flow.server.observer

import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine

/** wasmJs 只有一個執行緒，無法等待：提交在呼叫當下開始，必須不掛起就完成，否則測試失敗。 */
internal actual fun AuthoritativeStateStore.commitBlocking(action: suspend AuthoritativeStateStore.() -> Unit) {
    var outcome: Result<Unit>? = null
    action.startCoroutine(this, Continuation(EmptyCoroutineContext) { outcome = it })
    checkNotNull(outcome) { "The commit suspended; wasmJs cannot block until it finishes" }.getOrThrow()
}
