package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.support

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.commands.CommandSourceStack
import net.minecraft.network.chat.Component

/**
 * 執行開發指令在背景的工作。工作以一般例外失敗時，先在主執行緒回覆失敗給發起者，再照原樣丟出，交給作用域的例外處理器記錄。
 *
 * - 等指令回覆的呼叫端（例如自動測試）在工作失敗時也一定收到回覆。
 * - 取消不回覆：背景工作只在世界關閉時取消，那時發起者也已離開。
 *
 * @param source 指令發起來源。
 * @param dispatchers 切回主執行緒用的調度器。
 * @param work 背景工作。
 * @return 工作的結果。
 */
internal suspend fun <T> replyingOnFailure(source: CommandSourceStack, dispatchers: CoroutineDispatchers, work: suspend () -> T): T = replyingOnFailure(dispatchers = dispatchers, replyFailure = { message -> source.sendFailure(Component.literal(message)) }, work = work)

/**
 * [replyingOnFailure] 的本體，回覆方式由呼叫端提供。
 *
 * @param dispatchers 切回主執行緒用的調度器。
 * @param replyFailure 在主執行緒回覆失敗訊息。
 * @param work 背景工作。
 * @return 工作的結果。
 */
@Suppress("TooGenericExceptionCaught")
internal suspend fun <T> replyingOnFailure(dispatchers: CoroutineDispatchers, replyFailure: (String) -> Unit, work: suspend () -> T): T = try {
    work()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (failure: Exception) {
    withContext(NonCancellable + dispatchers.main) { replyFailure("The debug command failed: ${failure.message}") }
    throw failure
}
