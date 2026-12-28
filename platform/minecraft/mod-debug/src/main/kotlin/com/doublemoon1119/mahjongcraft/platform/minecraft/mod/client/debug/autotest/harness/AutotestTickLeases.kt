package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.submit
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate.AutotestClientTickCounts
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate.AutotestClientTickLease
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate.AutotestClientTickRate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate.TickEndProgress
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate.WorldTimeProgress
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.liveClientTimer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.deferredOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.executeDeferred
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate.AutotestTickRateOwner
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate.AutotestTickRateOwners
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate.TickLeaseResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate.TickLeaseState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate.integratedTickRateControl
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.DebugIntegratedServerAccess
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.util.concurrent.RejectedExecutionException

/**
 * 取得刻速租約的結果。
 *
 * @property lease 取得的租約；失敗時為 null。
 * @property failure 失敗的原因；成功時為 null。
 * @property result 失敗且世代已結束時的終止結果；其他情況為 null。
 * @property owner 登記過世代的擁有者（成功或登記之後才失敗）；登記之前就失敗時為 null。改回責任以它檢查。
 */
internal data class AutotestTickLeaseAcquisition(
    val lease: AutotestClientTickLease?,
    val failure: String?,
    val result: TickLeaseResult?,
    val owner: AutotestTickRateOwner? = null,
)

/**
 * 釋放刻速租約的結果。
 *
 * @property client 用戶端在要求結束時讀出的計數。
 * @property result 終止結果；伺服器在寫入結果之前就結束時為 null。
 * @property failure 等不到終止結果的原因；有結果時為 null。
 */
internal data class AutotestTickLeaseRelease(val client: AutotestClientTickCounts, val result: TickLeaseResult?, val failure: String?)

/**
 * 在目前的整合伺服器上取得刻速租約，等它公布或結束。
 *
 * - 抓住目前的整合伺服器、世界、連線與即時計時器；之後的伺服器工作都送到抓住的實例。
 * - 先在擁有者登記世代、把租約交給用戶端 hook，才送出取得任務。
 * - 等待的壽命綁在抓住的伺服器執行緒：它結束時停止路徑已寫入終止結果。送出任務與等待的期間被取消或丟出例外時，先釋放再丟出。
 *
 * @param intervalNanos 加速的每刻間隔，必須為正。
 * @param barrier 取得時是否先裝上柵欄，見 [AutotestClientTickLease.barrier]。
 * @param gateClosed 推進閘門，見 [AutotestTickRateOwner.runAcquire]；沒有時為 null。
 * @param registered 登記世代成功之後、任何可能暫停或丟出例外的動作之前呼叫，參數是登記的擁有者；讓呼叫端在取得途中被取消或丟出
 *   例外時也能檢查改回責任。
 * @return 取得的租約或失敗原因。
 */
internal suspend fun AutotestContext.acquireTickLease(
    intervalNanos: Long,
    barrier: Boolean = false,
    gateClosed: (() -> Boolean)? = null,
    registered: (AutotestTickRateOwner) -> Unit = {},
): AutotestTickLeaseAcquisition {
    if (intervalNanos <= 0L) return failedAcquisition("The interval must be positive: $intervalNanos")
    val server = client.singleplayerServer ?: return failedAcquisition("No integrated server")
    val level = client.level ?: return failedAcquisition("No client level")
    val connection = client.connection ?: return failedAcquisition("No connection")
    if (AutotestClientTickRate.lease?.isClosed == false) return failedAcquisition("Another tick lease is held")
    val timer = liveClientTimer(client)
    val ownerWork = server.executeDeferred { AutotestTickRateOwners.obtain(server) { integratedTickRateControl(server) } }
    val serverAlive = { server.runningThread.isAlive }
    val owner = when (val obtained = awaitWithLifetime("the tick rate owner", serverLifetime(serverAlive)) { deferredOutcome("the tick rate owner", ownerWork) }) {
        is AutotestWaitResult.Ready -> obtained.value ?: return failedAcquisition("The server has no tick rate owner")
        is AutotestWaitResult.Failed -> return failedAcquisition(obtained.reason)
    }
    val registration = owner.register()
    val generation = registration.generation ?: return failedAcquisition(registration.refusal ?: "Registration refused")
    registered(owner)
    val lease = AutotestClientTickLease(owner = owner, generation = generation, server = server, serverAlive = serverAlive, liveTimer = timer, level = level) {
        when {
            client.level !== level -> "The client level changed"
            client.connection !== connection -> "The connection changed"
            client.singleplayerServer !== server -> "The integrated server changed"
            else -> null
        }
    }
    lease.barrier = barrier
    AutotestClientTickRate.lease = lease
    var waited: AutotestWaitResult<TickLeaseState>? = null
    try {
        val rejected = try {
            server.execute { owner.runAcquire(generation, intervalNanos, gateClosed) }
            null
        } catch (e: RejectedExecutionException) {
            e
        }
        waited = if (rejected != null) {
            // 取得任務沒有被收下就不會寫入：直接結束這個世代，不必再靠伺服器的任務。
            owner.endUnaccepted(generation, "The server rejected the acquire task: $rejected")
            AutotestWaitResult.Failed("The server rejected the acquire task: $rejected")
        } else {
            awaitWithLifetime("the tick lease to be published", serverLifetime(serverAlive, owner, generation)) {
                lease.checkIdentity()
                when (val state = owner.state()) {
                    is TickLeaseState.Owned, is TickLeaseState.Closing, is TickLeaseState.Sealed, is TickLeaseState.Ended -> AutotestWaitOutcome.Ready(state)
                    else -> AutotestWaitOutcome.Pending("$state")
                }
            }
        }
    } finally {
        // 送出或等待被取消、丟出例外時也要釋放。
        if (waited == null) withContext(NonCancellable) { abandonTickLease(lease) }
    }
    val published = waited
    val reached = (published as? AutotestWaitResult.Ready)?.value
    if (reached is TickLeaseState.Owned) return AutotestTickLeaseAcquisition(lease = lease, failure = null, result = null, owner = owner)
    return AutotestTickLeaseAcquisition(
        lease = null,
        failure = (published as? AutotestWaitResult.Failed)?.reason ?: "The lease left acquisition without being owned: $reached",
        result = withContext(NonCancellable) { abandonTickLease(lease) },
        owner = owner,
    )
}

/**
 * 釋放沒有交給步驟的租約，並讓用戶端 hook 不再指向它。
 *
 * @param lease 租約。
 * @return 終止結果。
 */
private suspend fun AutotestContext.abandonTickLease(lease: AutotestClientTickLease): TickLeaseResult? = withContext(NonCancellable) {
    try {
        releaseTickLease(lease).result
    } finally {
        if (AutotestClientTickRate.lease === lease) AutotestClientTickRate.lease = null
    }
}

/**
 * 釋放刻速租約，不受取消影響：先在用戶端要求結束並讀出用戶端計數，再把釋放任務送到抓住的伺服器，等終止結果。
 *
 * - 結束後的租約留給用戶端 hook（一律走原版），供 [awaitClientRestored] 觀察；下一次取得時取代。
 * - 不等用戶端的換算：暫停中的用戶端不換算遊戲時間。
 *
 * @param lease 租約。
 * @return 用戶端計數的快照、終止結果，以及等不到終止結果的原因。用戶端回到原速另外由 [awaitClientRestored] 觀察。
 */
internal suspend fun AutotestContext.releaseTickLease(lease: AutotestClientTickLease): AutotestTickLeaseRelease = withContext(NonCancellable) {
    val counts = lease.close()
    val rejected = try {
        lease.server.execute { lease.owner.runRelease(lease.generation) }
        null
    } catch (e: RejectedExecutionException) {
        e
    }
    val known = (lease.owner.state() as? TickLeaseState.Ended)?.takeIf { it.generation == lease.generation }
    // 釋放任務沒有被收下而世代還沒結束時，沒有一方會寫入結果：回報失敗，改回責任由呼叫端交給停止路徑。
    if (rejected != null && known == null) {
        return@withContext AutotestTickLeaseRelease(client = counts, result = null, failure = "The server rejected the release task: $rejected")
    }
    val ended = awaitWithLifetime("the tick lease release", serverLifetime(lease.serverAlive, lease.owner, lease.generation)) {
        when (val state = lease.owner.state()) {
            is TickLeaseState.Ended -> if (state.generation == lease.generation) AutotestWaitOutcome.Ready(state.result) else AutotestWaitOutcome.Failed("A newer generation replaced ${lease.generation}")
            else -> if (state?.generation == lease.generation) AutotestWaitOutcome.Pending("$state") else AutotestWaitOutcome.Failed("A newer generation replaced ${lease.generation}")
        }
    }
    AutotestTickLeaseRelease(client = counts, result = (ended as? AutotestWaitResult.Ready)?.value, failure = (ended as? AutotestWaitResult.Failed)?.reason)
}

/**
 * 等即時計時器在租約結束後以原版間隔換算一次（用戶端回到原速的觀察），之後讓用戶端 hook 不再指向這個租約。
 *
 * 下列情況結束等待並回傳原因：
 * - 租約抓住的世界、連線或整合伺服器已換掉，或抓住的整合伺服器已停止；
 * - 用戶端 hook 已改指向別的租約（只有指向的租約收得到換算）；
 * - 用戶端暫停中（暫停時不換算遊戲時間；要觀察時先恢復）；
 * - 換算 hook 之外的獨立觀察顯示遊戲已推進而沒有換算：結束後已有 [RESTORE_FRAMES] 個推進遊戲時間的幀，或用戶端世界的遊戲時間
 *   已分 [RESTORE_FRAMES] 次往前，見 [WorldTimeProgress]。
 *
 * @param lease 已釋放的租約。
 * @return 觀察到時為 null；否則是原因。
 */
internal suspend fun AutotestContext.awaitClientRestored(lease: AutotestClientTickLease): String? {
    val worldTime = WorldTimeProgress()
    val restored = awaitWithLifetime("the client to convert with the vanilla interval", lifetime = { null }) {
        val advances = worldTime.observe(client.level?.gameTime)
        when {
            lease.conversionsAfterClose > 0 -> AutotestWaitOutcome.Ready(null)
            !lease.checkIdentity() -> AutotestWaitOutcome.Ready("The lease's world, connection or server changed")
            AutotestClientTickRate.lease !== lease -> AutotestWaitOutcome.Ready("Another lease replaced the observed lease")
            !lease.serverAlive() -> AutotestWaitOutcome.Ready("The lease's integrated server stopped")
            client.isPaused -> AutotestWaitOutcome.Ready("The client is paused and does not convert game time")
            lease.runningFramesAfterClose >= RESTORE_FRAMES || advances >= RESTORE_FRAMES -> AutotestWaitOutcome.Ready(
                value = "No vanilla conversion after ${lease.runningFramesAfterClose} running frame(s) and $advances world time advance(s): the conversion hook did not fire",
            )
            else -> AutotestWaitOutcome.Pending("No live conversion since the lease closed")
        }
    }
    if (AutotestClientTickRate.lease === lease) AutotestClientTickRate.lease = null
    return when (restored) {
        is AutotestWaitResult.Ready -> restored.value
        is AutotestWaitResult.Failed -> restored.reason
    }
}

/** 等用戶端回到原速時，判定換算 hook 沒有觸發所需的推進幀數或世界時間往前的次數。 */
private const val RESTORE_FRAMES = 3L

/** @return 整合伺服器目前是否暫停。 */
internal suspend fun AutotestContext.integratedServerPaused(): Boolean = onServer { (it as? DebugIntegratedServerAccess)?.`mahjongcraft$paused`() == true }

/**
 * 等整合伺服器離開暫停。
 *
 * 會暫停遊戲的畫面關掉之後，用戶端到下一幀、伺服器到下一刻才更新自己的暫停狀態，這之前取得租約會被拒。仍開著會暫停遊戲的畫面時
 * 不會離開暫停，立即結束等待。
 *
 * @return 等到時為 null；否則是原因。
 */
internal suspend fun AutotestContext.awaitServerUnpaused(): String? {
    val waited = awaitOutcome("the integrated server to leave the pause") {
        when {
            client.screen?.isPauseScreen == true -> AutotestWaitOutcome.Failed("A pausing screen is open: ${client.screen?.javaClass?.simpleName}")
            client.isPaused || integratedServerPaused() -> AutotestWaitOutcome.Pending("Paused")
            else -> AutotestWaitOutcome.Ready(Unit)
        }
    }
    return (waited as? AutotestWaitResult.Failed)?.reason
}

/** 失敗的取得。 */
private fun failedAcquisition(reason: String) = AutotestTickLeaseAcquisition(lease = null, failure = reason, result = null)

/**
 * 綁在抓住的伺服器執行緒的等待壽命：執行緒結束而世代還沒有終止結果時結束等待。
 *
 * @param serverAlive 抓住的伺服器主執行緒是否還活著。
 * @param owner 擁有者；為 null 時只看執行緒。
 * @param generation 世代號。
 */
private fun serverLifetime(serverAlive: () -> Boolean, owner: AutotestTickRateOwner? = null, generation: Long = 0L): () -> String? = {
    val ended = owner?.state()?.let { it is TickLeaseState.Ended && it.generation == generation } == true
    if (ended || serverAlive()) null else "The integrated server thread ended"
}

/**
 * 等租約兩邊各至少有 [quota] 個完成的刻。下列情況立即結束等待並回傳原因：
 * - 狀態離開這個世代的 [TickLeaseState.Owned]（干擾、關服、身分改變）；
 * - 用戶端 hook 與獨立觀察對不上；
 * - 伺服器有刻結束之前沒有主迴圈取樣；
 * - 伺服器自己的刻數比刻結束回執多前進 [TICK_END_GAP] 刻（刻結束的 hook 沒有觸發，見 [TickEndProgress]）。兩個值由送到伺服器的
 *   工作一次讀出，等待不因讀取而暫停。
 *
 * @param lease 租約。
 * @param quota 每邊至少完成的刻數。
 * @param serverTicks 在伺服器主執行緒讀伺服器自己的刻數。
 * @return 等到時為 null；否則是結束等待的原因。
 */
internal suspend fun AutotestContext.awaitTickLeaseQuota(lease: AutotestClientTickLease, quota: Long, serverTicks: () -> Int): String? {
    val progress = TickEndProgress(TICK_END_GAP)
    var read: Deferred<Pair<Int, Long>>? = null
    val waited = awaitWithLifetime("both sides to complete $quota accelerated ticks", serverLifetime(lease.serverAlive, lease.owner, lease.generation)) {
        lease.checkIdentity()
        var tickEndFailure: String? = null
        when (val sample = read?.let { deferredOutcome("the server tick read", it) }) {
            is AutotestWaitOutcome.Ready -> {
                read = null
                tickEndFailure = progress.observe(sample.value.first, sample.value.second)
            }
            is AutotestWaitOutcome.Failed -> tickEndFailure = sample.reason
            else -> Unit
        }
        if (read == null) read = runCatchingRejection { lease.server.executeDeferred { serverTicks() to lease.owner.tickEnds } }
        val state = lease.owner.state()
        val hookFailure = lease.liveHookFailure()
        when {
            tickEndFailure != null -> AutotestWaitOutcome.Failed(tickEndFailure)
            hookFailure != null -> AutotestWaitOutcome.Failed(hookFailure)
            lease.owner.sampleMisses > 0 -> AutotestWaitOutcome.Failed("The server loop sample hook missed ${lease.owner.sampleMisses} tick(s)")
            state !is TickLeaseState.Owned || state.generation != lease.generation -> AutotestWaitOutcome.Failed("The lease left its owned state: $state")
            lease.owner.liveCompleted >= quota && lease.liveCompletions >= quota -> AutotestWaitOutcome.Ready(Unit)
            else -> AutotestWaitOutcome.Pending("server ${lease.owner.liveCompleted}, client ${lease.liveCompletions}")
        }
    }
    return (waited as? AutotestWaitResult.Failed)?.reason
}

/** 判定刻結束的 hook 沒有觸發時，伺服器刻數比回執多前進的刻數。 */
private const val TICK_END_GAP = 3

/**
 * 送出伺服器工作；伺服器不收下時回傳 null（之後的檢查以伺服器執行緒的壽命收尾）。
 *
 * @param submit 送出工作。
 * @return 工作的結果。
 */
private fun <T> runCatchingRejection(submit: () -> Deferred<T>): Deferred<T>? = try {
    submit()
} catch (_: RejectedExecutionException) {
    null
}

/**
 * 租約目前記下的干擾原因。
 *
 * @param lease 租約。
 * @return 干擾原因；這個世代沒有記下干擾時為 null。
 */
internal fun tickLeaseInterference(lease: AutotestClientTickLease): String? = when (val state = lease.owner.state()) {
    is TickLeaseState.Closing -> state.interference.takeIf { state.generation == lease.generation }
    is TickLeaseState.Sealed -> state.interference.takeIf { state.generation == lease.generation }
    is TickLeaseState.Ended -> state.result.interference.takeIf { state.generation == lease.generation }
    else -> null
}
