package com.doublemoon1119.mahjongcraft.flow.server.game.repository

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.uuid.Uuid

/**
 * [game] 目前是否接受玩家命令。
 *
 * - 等待續打的和牌呈現（[PendingGameTransition.AwaitContinuationPresentation]）時一律不接受。
 * - 開著規則選擇，或掛著其他待完成流程時，只接受規則選擇的提交。
 *
 * @param game 讀到的對局。
 * @param ruleSubmission 命令是否是規則選擇的提交。
 * @return 接受時為 true。
 */
internal fun acceptsPlayerCommand(game: Game, ruleSubmission: Boolean): Boolean = when {
    game.pendingTransition is PendingGameTransition.AwaitContinuationPresentation -> false
    game.pendingRuleDecision != null || game.pendingTransition != null -> ruleSubmission
    else -> true
}

/** 寫入前發現對局不接受這個命令。只在 [runGuardedCommand] 內傳遞，不外流。 */
private class RejectedCommandWriteException : RuntimeException("The authoritative game does not accept the command")

/**
 * 一個玩家命令的寫入守門，放在協程情境中，只包住執行命令本身的那一段。
 *
 * 命令在交易內、執行修改區塊之前檢查寫入前的對局：
 *
 * - 每一筆寫入都不能落在等待續打的和牌呈現上。命令自己的寫入不會掛上這種等待。
 * - 第一筆寫入須符合 [acceptsPlayerCommand]。之後的寫入可能看到命令自己開啟的規則選擇或掛上的待完成流程，不再檢查這一項。
 * - 有 [isBusy] 時，第一筆寫入也須在呈現閒置時發生。
 *
 * 只在單一協程內依序使用。
 *
 * @property gameId 受守門的對局。
 * @property ruleSubmission 命令是否是規則選擇的提交。
 * @property isBusy 查詢場地目前是否有需要等待的呈現。在交易內呼叫，必須快、不可阻塞、不得讀寫權威狀態。null 時不檢查。
 */
internal class CommandWriteGuard(
    val gameId: Uuid,
    private val ruleSubmission: Boolean,
    private val isBusy: (() -> Boolean)? = null,
) : AbstractCoroutineContextElement(Key) {
    /** 是否已檢查過第一筆寫入。 */
    private var checkedFirstWrite = false

    /** 是否曾拒絕寫入。一旦拒絕就不會清除，即使命令攔下了例外。 */
    var rejected = false
        private set

    /**
     * 在權威交易內、執行修改區塊之前檢查這次寫入。
     *
     * @param current 交易中目前的權威遊戲。
     */
    fun checkBeforeWrite(current: Game?) {
        if (rejected) throw RejectedCommandWriteException()
        if (current == null) return
        val accepted = when {
            current.pendingTransition is PendingGameTransition.AwaitContinuationPresentation -> false
            checkedFirstWrite -> true
            else -> acceptsPlayerCommand(current, ruleSubmission) && isBusy?.invoke() != true
        }
        checkedFirstWrite = true
        if (!accepted) {
            rejected = true
            throw RejectedCommandWriteException()
        }
    }

    /** 在協程情境中查詢 [CommandWriteGuard] 的 key。 */
    companion object Key : CoroutineContext.Key<CommandWriteGuard>
}

/**
 * 目前協程中守門 [gameId] 的命令寫入範圍。沒有時為 null。
 *
 * @param gameId 即將寫入的遊戲。
 * @return 守門範圍。沒有時為 null。
 */
internal suspend fun commandWriteGuardFor(gameId: Uuid): CommandWriteGuard? = currentCoroutineContext()[CommandWriteGuard]?.takeIf { it.gameId == gameId }

/**
 * 守門的命令執行結果。
 *
 * @param T 命令的回傳型別。
 */
internal sealed interface GuardedCommandResult<out T> {
    /**
     * 命令照常執行完。
     *
     * @property value 命令的結果。
     */
    data class Completed<T>(val value: T) : GuardedCommandResult<T>

    /** 對局不接受這個命令，被拒絕的寫入沒有發生。 */
    data object Rejected : GuardedCommandResult<Nothing>
}

/**
 * 在 [CommandWriteGuard] 守門下執行 [command]。
 *
 * @param T 命令的回傳型別。
 * @param gameId 受守門的對局。
 * @param ruleSubmission 命令是否是規則選擇的提交。
 * @param isBusy 見 [CommandWriteGuard.isBusy]。
 * @param command 命令本身，不含命令之後的系統銜接。
 * @return 命令的結果；曾拒絕寫入時為 [GuardedCommandResult.Rejected]，即使命令攔下了例外。
 */
internal suspend fun <T> runGuardedCommand(
    gameId: Uuid,
    ruleSubmission: Boolean,
    isBusy: (() -> Boolean)? = null,
    command: suspend () -> T,
): GuardedCommandResult<T> {
    val guard = CommandWriteGuard(gameId, ruleSubmission, isBusy)
    val value = try {
        withContext(guard) { command() }
    } catch (_: RejectedCommandWriteException) {
        return GuardedCommandResult.Rejected
    }
    return if (guard.rejected) GuardedCommandResult.Rejected else GuardedCommandResult.Completed(value)
}
