package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.ownership

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.TablePresentationHold
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.TablePresentationHolds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.TablePresentationSettlementListeners
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.TableActivations
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.busy.TablePresentationBusyTracker
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context.FakePresentationMatchLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening.OpeningAdmission
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.FakeServerThread
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.FakeTickScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.PresentationSettlementAction
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.TablePresentationQueue
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.TablePresentationSessionState
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import kotlin.uuid.Uuid

/**
 * 測試用的歸屬物件與它的協作者。
 *
 * @param hold 工作確認歸屬前的等待點。null 時不等待。
 * @param start 是否開始佇列的 session。
 * @param activations 場地目前的重建識別碼。
 */
internal class PresentationOwnershipFixture(
    hold: TablePresentationHold? = null,
    start: Boolean = true,
    activations: TableActivations = TableActivations.UNTRACKED,
) {
    /** 代替伺服器主執行緒。 */
    val server = FakeServerThread()

    /** 呈現佇列。 */
    val queue = TablePresentationQueue<FakeServerThread>(
        tickScheduler = FakeTickScheduler(),
        sessionState = NoSessionState,
    ).also { if (start) it.startSession(server) }

    /** 測試決定的場地對局。 */
    val lookup = FakePresentationMatchLookup()

    /** 只依待完成工作判斷忙碌的追蹤器。 */
    val busyTracker = TablePresentationBusyTracker(lookup, TableLocationRegistry()).apply { markSeeded() }

    /** 工作結算的通知。 */
    val settlementListeners = TablePresentationSettlementListeners()

    /** 受測物件。 */
    val ownership = TablePresentationOwnership(
        queue = queue,
        matchLookup = lookup,
        busyTracker = busyTracker,
        holds = TablePresentationHolds().apply { hold?.let(::register) },
        settlementListeners = settlementListeners,
        activations = activations,
    )

    /** 測試使用的場地。 */
    val venueId: Uuid = Uuid.random()

    /**
     * 加入一個開局項目，結算時執行 [onSettle]。
     *
     * @param matchId 項目所屬場次。
     * @param operation 項目名稱。
     * @param onSettle 結算動作。
     * @param onClaim 被認領時的動作。
     * @param body 項目本體，收到等待 holds 的函式。
     * @return 項目被接受時為 true。
     */
    fun opening(
        matchId: Uuid,
        operation: String,
        onSettle: () -> Unit = {},
        onClaim: () -> Unit = {},
        body: suspend (suspend () -> Unit) -> Unit,
    ): Boolean = ownership.submitOpening(venueId, matchId, operation, blocksTable = true) {
        OpeningAdmission(
            body = { _, awaitHolds -> body(awaitHolds) },
            settlement = listOf(PresentationSettlementAction("settle $operation", worldAffine = false, action = onSettle)),
            onClaim = onClaim,
        )
    }

    /** 處理佇列目前能做的工作，包括工作自己加入的工作與完成後的結算。 */
    fun drain() {
        repeat(DRAIN_ROUNDS) { server.runPosted() }
    }
}

/** 不需要清理的 session 呈現狀態。 */
private object NoSessionState : TablePresentationSessionState<FakeServerThread> {
    override fun clearSession(): List<Pair<String, () -> Unit>> = emptyList()

    override fun fatalTeardown(): List<Pair<String, () -> Unit>> = emptyList()

    override fun hasRepairDebt(): Boolean = false

    override fun repair(world: FakeServerThread) = Unit
}

/** [PresentationOwnershipFixture.drain] 每次處理重複的輪數，涵蓋工作加入工作、完成後再結算的情況。 */
private const val DRAIN_ROUNDS = 4
