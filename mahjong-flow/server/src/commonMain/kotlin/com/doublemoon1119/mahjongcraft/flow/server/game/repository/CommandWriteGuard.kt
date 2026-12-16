package com.doublemoon1119.mahjongcraft.flow.server.game.repository

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.service.PresentationReservation
import com.doublemoon1119.mahjongcraft.flow.server.game.round.isSameRoundAs
import com.doublemoon1119.mahjongcraft.flow.server.state.assignGameIdentity
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueCommitReceipt
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueWriteKind
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.collectingCommitReceipts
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

/** [CommandWriteGuard] 拒絕寫入的原因，依檢查順序排列。 */
internal enum class CommandWriteRejection {
    /** 對局已不是送出者看到的那一個決策，見 [CommandWriteGuard.sameDecision]。 */
    DECISION_CHANGED,

    /** 對局不接受這個命令，見 [acceptsPlayerCommand]；或後續寫入落在等待續打的和牌呈現上。 */
    NOT_ACCEPTED,

    /** 送出者已在強制自動操作名單內（[Game.forcedAutoPlayPlayerIds]），命令不能由他自己或平台代他送出。 */
    FORCED_AUTO_PLAY,

    /** 場地正在呈現需要等待的內容。 */
    PRESENTATION_BUSY,

    /** 命令已記錄牌山已摸完，之後的任何寫入都拒絕，見 [CommandWriteGuard.checkLatch]。 */
    EXHAUSTED_WALL_RECORDED,
}

/**
 * 命令完成玩家的一次決策時，在採用這個決策的那一筆交易內一併寫入的紀錄。
 *
 * @property playerId 做決策的玩家。
 * @property timedOut 這次決策是否因逾時由伺服器代打。否則記成玩家主動完成，見 [Game.roundActivity]。AI 不記。
 * @property releasesForcedAutoPlay 採用時是否把玩家移出強制自動操作名單（[Game.forcedAutoPlayPlayerIds]）。
 * @property awaits 對局是否仍在等命令送出時的那一個決策。在交易內呼叫，必須快、不可阻塞、不得讀寫權威狀態。
 */
internal class CommandCompletionMark(
    val playerId: Uuid,
    val timedOut: Boolean,
    val releasesForcedAutoPlay: Boolean,
    val awaits: (Game) -> Boolean,
)

/**
 * 在這個協程情境內的權威寫入，由寫入本身表明它採用了 [playerId] 的決策，見 [CommandWriteGuard.complete]。
 *
 * @property playerId 寫入採用的決策所屬的玩家。
 */
internal class ExplicitDecisionAdoption(val playerId: Uuid) : AbstractCoroutineContextElement(Key) {
    /** 在協程情境中查詢 [ExplicitDecisionAdoption] 的 key。 */
    companion object Key : CoroutineContext.Key<ExplicitDecisionAdoption>
}

/**
 * 套用 [CommandCompletionMark] 之後的候選。
 *
 * @property game 要寫入的候選。
 * @property onAdopted 交易採用這個候選之後要執行的動作。沒有套用標記時為 null。
 */
internal class CompletedCandidate(val game: Game?, val onAdopted: (() -> Unit)?)

/**
 * 一個玩家命令的寫入守門，放在協程情境中，只包住執行命令本身的那一段。
 *
 * 命令在交易內、執行修改區塊之前檢查寫入前的對局：
 *
 * - 每一筆寫入都不能落在等待續打的和牌呈現上。命令自己的寫入不會掛上這種等待。
 * - 命令的寫入第一次改變這個場地的對局之前，每一筆寫入都依序檢查：有 [sameDecision] 時，須仍是送出者看到的決策；須符合
 *   [acceptsPlayerCommand]；有 [forcedAutoPlayPlayerId] 時，他不能在強制自動操作名單內；有 [isBusy] 時，須在呈現閒置時發生。
 *   呈現忙碌的核對排除這筆寫入自己的預備（[OwnedPresentationReservation]），其他預備照算。
 *   沒有改變對局的交易不算。對局改變之後的寫入可能看到命令自己開啟的規則選擇或掛上的待完成流程，不再檢查這些項目。
 *
 * 命令的一筆寫入記錄了牌山已摸完（回執為 [VenueWriteKind.EXHAUSTED_WALL]）之後，這個命令之後的任何寫入一律拒絕，見 [checkLatch]。
 *
 * 帶 [completion] 時，命令採用玩家決策的那一筆交易一併記下活動與解除強制自動操作，見 [complete]。
 *
 * 只在單一協程內依序使用。
 *
 * @property gameId 受守門的對局。
 * @property ruleSubmission 命令是否是規則選擇的提交。
 * @property forcedAutoPlayPlayerId 由自己或平台代他送出命令的真人玩家。null 時不檢查強制自動操作名單，例如伺服器替名單內的玩家代打。
 * @property isBusy 查詢場地目前是否有需要等待的呈現，收到交易讀到的對局與這筆寫入自己的預備（沒有時為 null）並排除它。在交易內
 *   呼叫，必須快、不可阻塞、不得讀寫權威狀態。null 時不檢查。
 * @property sameDecision 寫入前的對局是否仍是送出者看到的那一個決策。在交易內呼叫，必須快、不可阻塞、不得讀寫權威狀態。null 時不檢查。
 * @property completion 命令完成決策時要一併寫入的紀錄。null 時不寫入。
 */
internal class CommandWriteGuard(
    val gameId: Uuid,
    private val ruleSubmission: Boolean,
    private val forcedAutoPlayPlayerId: Uuid? = null,
    private val isBusy: ((game: Game, owned: PresentationReservation?) -> Boolean)? = null,
    private val sameDecision: ((Game) -> Boolean)? = null,
    private val completion: CommandCompletionMark? = null,
) : AbstractCoroutineContextElement(Key) {
    /** 命令的寫入是否已改變這個場地的對局。 */
    private var changedGame = false

    /** [completion] 是否已隨一筆採用的交易寫入。 */
    private var completionAdopted = false

    /** 命令的寫入是否已記錄牌山已摸完。 */
    private var exhaustedWallRecorded = false

    /** 第一次拒絕寫入的原因。一旦拒絕就不會清除，即使命令攔下了例外。沒有拒絕時為 null。 */
    var rejection: CommandWriteRejection? = null
        private set

    /**
     * 在權威交易內、任何其他檢查（推進鏈、預期場次與預期對局）之前，拒絕命令記錄牌山已摸完之後的寫入。不論寫入哪個場地都拒絕。
     *
     * 拒絕以 [CommandWriteRejection.EXHAUSTED_WALL_RECORDED] 記下，不經其他範圍的違規處理，命令攔下例外也不影響結果。
     */
    fun checkLatch() {
        if (!exhaustedWallRecorded) return
        if (rejection == null) rejection = CommandWriteRejection.EXHAUSTED_WALL_RECORDED
        throw RejectedCommandWriteException()
    }

    /**
     * 在權威交易內、執行修改區塊之前檢查這次寫入。
     *
     * @param current 交易中目前的權威遊戲。
     */
    suspend fun checkBeforeWrite(current: Game?) {
        if (rejection != null) throw RejectedCommandWriteException()
        if (current == null) return
        val rejected = when {
            !changedGame && sameDecision?.invoke(current) == false -> CommandWriteRejection.DECISION_CHANGED
            current.pendingTransition is PendingGameTransition.AwaitContinuationPresentation -> CommandWriteRejection.NOT_ACCEPTED
            changedGame -> null
            !acceptsPlayerCommand(current, ruleSubmission) -> CommandWriteRejection.NOT_ACCEPTED
            forcedAutoPlayPlayerId != null && forcedAutoPlayPlayerId in current.forcedAutoPlayPlayerIds -> CommandWriteRejection.FORCED_AUTO_PLAY
            isBusy?.invoke(current, ownedPresentationReservationFor(gameId)) == true -> CommandWriteRejection.PRESENTATION_BUSY
            else -> null
        }
        if (rejected != null) {
            rejection = rejected
            throw RejectedCommandWriteException()
        }
    }

    /**
     * 在權威交易內、候選確定之後與本局收尾登記和組件驗證之前，把 [completion] 套到採用玩家決策的候選上。
     *
     * - 採用決策：[previous] 仍在等命令送出時的決策，而且 [candidate] 依提交時會指定的決策修訂（見 [assignGameIdentity]）已不在等。
     *   在 [ExplicitDecisionAdoption] 範圍內的寫入改由寫入本身表明：範圍的玩家相同、[previous] 仍在等這個決策、候選有改變即算採用；
     *   玩家不同時不算。
     * - 只在候選與 [previous] 同一局、玩家仍在候選的牌桌上時套用：
     *   - 玩家不是 AI 時，依 [CommandCompletionMark.timedOut] 記入 [Game.roundActivity]。
     *   - 要解除而且 [previous] 的強制自動操作名單有這位玩家時，從候選的名單移除。
     * - 每個命令只套用一次。交易實際採用後才算已套用，沒有採用的交易之後仍可再判定。
     *
     * @param previous 交易讀到的對局。
     * @param candidate 交易要寫入的候選，決策修訂與 [previous] 相同。
     * @return 套用後的候選與採用後要執行的動作；沒有套用時為原候選。
     */
    suspend fun complete(previous: Game?, candidate: Game?): CompletedCandidate {
        val mark = completion
        val unchanged = CompletedCandidate(candidate, onAdopted = null)
        if (mark == null || completionAdopted || previous == null || candidate == null || candidate == previous || !mark.awaits(previous)) return unchanged
        val explicit = currentCoroutineContext()[ExplicitDecisionAdoption]?.playerId
        if (explicit != null && explicit != mark.playerId) return unchanged
        val seated = candidate.tableState.players.any { it.id == mark.playerId }
        if (!candidate.isSameRoundAs(previous) || !seated) return unchanged
        if (explicit == null && mark.awaits(assignGameIdentity(previous, candidate))) return unchanged
        val activity = when {
            candidate.isAi(mark.playerId) -> candidate.roundActivity
            mark.timedOut -> candidate.roundActivity.withTimedOut(mark.playerId)
            else -> candidate.roundActivity.withActive(mark.playerId)
        }
        val released = mark.releasesForcedAutoPlay && mark.playerId in previous.forcedAutoPlayPlayerIds
        val forced = if (released) candidate.forcedAutoPlayPlayerIds - mark.playerId else candidate.forcedAutoPlayPlayerIds
        return CompletedCandidate(
            game = candidate.copy(roundActivity = activity, forcedAutoPlayPlayerIds = forced),
            onAdopted = { completionAdopted = true },
        )
    }

    /**
     * 記下命令的一筆交易已改變這個場地的對局：記錄牌山已摸完時閂上之後的寫入，其他寫入算改變了對局。
     *
     * @param receipt 交易的回執。其他場地的回執不算。
     */
    fun onCommitted(receipt: VenueCommitReceipt) {
        if (receipt.venueId != gameId) return
        when (receipt.kind) {
            VenueWriteKind.EXHAUSTED_WALL -> exhaustedWallRecorded = true
            VenueWriteKind.REGULAR -> changedGame = true
        }
    }

    /** 在協程情境中查詢 [CommandWriteGuard] 的 key。 */
    companion object Key : CoroutineContext.Key<CommandWriteGuard>
}

/**
 * 在權威交易的最前面，拒絕目前協程中的命令記錄牌山已摸完之後的寫入，見 [CommandWriteGuard.checkLatch]。不在命令內時不做事。
 */
internal suspend fun checkCommandLatch() {
    currentCoroutineContext()[CommandWriteGuard]?.checkLatch()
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
    data class Completed<out T>(val value: T) : GuardedCommandResult<T>

    /**
     * 有一筆寫入被拒絕，被拒絕的寫入沒有發生。之前已生效的寫入保留。
     *
     * @property reason 拒絕的原因。
     * @property returnedAfterCatching 命令攔下拒絕之後照常返回的結果，不採用，只供診斷。拒絕直接結束命令時為 null。
     */
    data class Rejected<out T>(val reason: CommandWriteRejection, val returnedAfterCatching: Completed<T>? = null) : GuardedCommandResult<T>
}

/**
 * 在 [CommandWriteGuard] 守門下執行 [command]。
 *
 * @param T 命令的回傳型別。
 * @param gameId 受守門的對局。
 * @param ruleSubmission 命令是否是規則選擇的提交。
 * @param forcedAutoPlayPlayerId 見 [CommandWriteGuard.forcedAutoPlayPlayerId]。
 * @param isBusy 見 [CommandWriteGuard.isBusy]。
 * @param sameDecision 見 [CommandWriteGuard.sameDecision]。
 * @param completion 見 [CommandWriteGuard.completion]。
 * @param command 命令本身，不含命令之後的系統銜接。
 * @return 命令的結果；曾拒絕寫入時為 [GuardedCommandResult.Rejected]，即使命令攔下了例外，此時帶著命令照常返回的結果。
 */
internal suspend fun <T> runGuardedCommand(
    gameId: Uuid,
    ruleSubmission: Boolean,
    forcedAutoPlayPlayerId: Uuid? = null,
    isBusy: ((game: Game, owned: PresentationReservation?) -> Boolean)? = null,
    sameDecision: ((Game) -> Boolean)? = null,
    completion: CommandCompletionMark? = null,
    command: suspend () -> T,
): GuardedCommandResult<T> {
    val guard = CommandWriteGuard(
        gameId = gameId,
        ruleSubmission = ruleSubmission,
        forcedAutoPlayPlayerId = forcedAutoPlayPlayerId,
        isBusy = isBusy,
        sameDecision = sameDecision,
        completion = completion,
    )
    val value = try {
        collectingCommitReceipts(onReceipt = guard::onCommitted) { withContext(guard) { command() } }
    } catch (_: RejectedCommandWriteException) {
        return GuardedCommandResult.Rejected(requireNotNull(guard.rejection))
    }
    val completed = GuardedCommandResult.Completed(value)
    return guard.rejection?.let { GuardedCommandResult.Rejected(it, returnedAfterCatching = completed) } ?: completed
}
