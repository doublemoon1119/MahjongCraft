package com.doublemoon1119.mahjongcraft.storage.common.sqlite

import app.cash.sqldelight.db.SqlDriver
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.ContinuationInterceptor

/**
 * 切換到 [SqliteConnections.dispatcher] 執行 [action]。已經在那裡時直接執行，不建立新的工作。
 *
 * @param T 結果型別。
 * @param action 會占用執行緒的操作。
 * @return [action] 的結果。
 */
internal suspend fun <T> SqliteConnections.onDispatcher(action: suspend () -> T): T = if (currentCoroutineContext()[ContinuationInterceptor] === dispatcher) action() else withContext(dispatcher) { action() }

/**
 * 在沒有進行中交易的連線上執行一次交易：正常結束時提交，失敗或被取消時回滾再原樣拋出。
 *
 * 開始、提交與回滾一旦送出就執行到結束，取消不會留下不知道是否已經開始的交易。回滾本身失敗時，那個失敗附在原本的例外上。
 *
 * @param T 結果型別。
 * @param begin 開始交易的語句。
 * @param statement 交易內容。
 * @return 交易結果。
 */
@Suppress("SuspendFunSwallowedCancellation") // 取消也要先回滾；兩個 catch 之後都原樣拋出最初的例外。
suspend fun <T> SqlDriver.inTransaction(begin: String, statement: suspend () -> T): T {
    currentCoroutineContext().ensureActive()
    withContext(NonCancellable) { run(begin) }
    try {
        currentCoroutineContext().ensureActive()
        val result = statement()
        currentCoroutineContext().ensureActive()
        withContext(NonCancellable) { run("COMMIT") }
        return result
    } catch (failure: Throwable) {
        try {
            withContext(NonCancellable) { run("ROLLBACK") }
        } catch (rollbackFailure: Throwable) {
            failure.addSuppressed(rollbackFailure)
        }
        throw failure
    }
}

/**
 * 使用連線後關閉。關閉失敗時，操作本身已經失敗就附在原本的例外上，否則直接拋出。
 *
 * @param T 結果型別。
 * @param action 使用連線的操作。
 * @return [action] 的結果。
 */
inline fun <T> SqlDriver.closing(action: (SqlDriver) -> T): T = AutoCloseable { close() }.use { action(this) }
