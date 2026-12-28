package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.environment

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepTickLease
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestTickLeaseAcquisition
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestTickLeaseRelease
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorld
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.acquireTickLease
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.awaitClientRestored
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.awaitServerUnpaused
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.awaitTickLeaseQuota
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.integratedServerPaused
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.releaseTickLease
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.tickLeaseInterference
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate.AutotestClientTickLease
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate.AutotestClientTickRate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate.WorldTimeProgress
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.probeRequestedTicks
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.deferredOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.executeDeferred
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate.AutotestTickRateOwner
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate.AutotestTickRateOwners
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate.TickLeaseOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate.TickLeaseState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate.TickRateInterferenceCase
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate.baselineTickIntervalNanos
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate.currentTickIntervalNanos
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate.serverTickRateInterferences
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate.writeTickIntervalExternally
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.server.MinecraftServer
import net.minecraft.util.HttpUtil
import net.minecraft.world.level.GameType
import java.util.concurrent.RejectedExecutionException

/**
 * 整合伺服器與用戶端一起加速（刻速租約）的驗證，排在建立測試世界之後、任何牌桌之前。
 *
 * - 探測：全新的計時器經過 50／20／70 毫秒，原版要求 1／0／1 刻，以租約間隔要求 10／4／14 刻。
 * - 正常的租約：兩邊各完成至少 [QUOTA] 刻；改回之後伺服器回到基準間隔，用戶端回到原版換算；每個 hook 都觸發且與獨立觀察對得上。
 * - 柵欄：用戶端一直被擋時從未以租約間隔換算，窗口不開。
 * - 外部寫入讓租約失效，寫入的值保留：寫入與基準同值、寫入與加速同值（之後由步驟自己寫回基準）。
 * - 這個版本的伺服器干擾（1.21.1 的凍結、單步要求、sprint 要求，sprint 另外確認 sprint 分支的 hook）讓租約失效並在結束時改回。
 * - 擁有中暫停：租約失效，釋放在恢復之前完成，暫停期間世界時間不前進；恢復之後可以再取得新的租約。暫停中取得：不寫入。
 * - 關服與區網開放在拋棄式世界做，之後回到共用的測試世界：關服以停止路徑結束並改回；區網開放讓租約失效，之後的取得被拒。
 * - 每個案例結束時（含失敗、例外與取消）確認共用的測試世界完好：沒有殘留的改回責任、沒有還沒結束的租約、仍是同一個世界、連線
 *   與整合伺服器、伺服器的刻間隔是基準值。不完好時記為失敗並要求停止之後所有步驟；步驟結束時有殘留責任就離開世界讓停止路徑改回。
 * - 自動測試讓視窗一直視為有焦點，失去焦點不會經由焦點事件發生；只有暫停畫面的路徑，由暫停的案例涵蓋。
 */
internal object AutotestAccelerationStep : AutotestStep {
    override val id: String = "acceleration"

    override val tickLease: AutotestStepTickLease = AutotestStepTickLease.NONE

    /** 租約的每刻間隔：原版的十倍速。 */
    private const val INTERVAL_NANOS = 5_000_000L

    /** 租約的每刻毫秒。 */
    private const val INTERVAL_MILLIS = 5f

    /** 每邊至少完成的加速刻數。 */
    private const val QUOTA = 20L

    /** 以伺服器刻數為檢查點時等的刻數：sprint 分支走過、改回後以基準排程的一輪已發生。 */
    private const val CHECKPOINT_TICKS = 3

    /** 拋棄式世界的存檔名稱。 */
    private const val DISPOSABLE_LEVEL_ID = "mahjongcraft-autotest-acceleration"

    /** 以獨立的推進判定某個 hook 沒有觸發時，等世界時間往前的次數。 */
    private const val PROGRESS_FRAMES = 3L

    /** 每個 hook 在正常的租約中都要觸發。 */
    private val HOOKS = listOf("advance", "advance-running", "denominator", "requested", "tick-loop-bound", "client-tick", "level-tick", "world-time")

    /** 這次執行中登記過世代的擁有者；改回責任一律以它們檢查，不以「目前的整合伺服器」查。 */
    private val touchedOwners = linkedSetOf<AutotestTickRateOwner>()

    /** 共用的測試世界：步驟開始時抓住，確認回到共用世界之後重新抓住。 */
    private var fixture: SharedFixture? = null

    /**
     * 共用的測試世界的身分。
     *
     * @property server 整合伺服器。
     * @property level 用戶端世界。
     * @property connection 連線。
     */
    private class SharedFixture(val server: MinecraftServer, val level: Any, val connection: Any)

    override suspend fun run(context: AutotestContext) {
        touchedOwners.clear()
        fixture = null
        try {
            runCases(context)
        } finally {
            withContext(NonCancellable) { recoverCleanup(context) }
        }
    }

    /** 依序執行各案例；正常的租約沒通過、或要求停止之後所有步驟時不再繼續。 */
    private suspend fun runCases(context: AutotestContext) {
        fixture = captureFixture(context)
        if (fixture == null) {
            context.abortRun("The shared test world is not entered")
            return
        }
        probe(context)
        var normal = false
        if (!case(context, "the normal lease") { normal = normalLease(context) } || !normal) return
        if (!case(context, "the barrier lease") { barrier(context) }) return
        if (!case(context, "the external baseline write") { externalBaselineWrite(context) }) return
        if (!case(context, "the external accelerated write") { externalAcceleratedWrite(context) }) return
        for (interference in serverTickRateInterferences()) {
            if (!case(context, "the ${interference.name}") { serverInterference(context, interference) }) return
        }
        if (!case(context, "the pause while owned") { pauseWhileOwned(context) }) return
        if (!case(context, "the lease after resuming") { leaseAfterResuming(context) }) return
        if (!case(context, "the pause before acquiring") { pauseBeforeAcquire(context) }) return
        case(context, "the disposable world cases") { disposableWorlds(context) }
    }

    /**
     * 執行一個案例，結束時（含失敗、例外與取消）一定檢查共用的測試世界（[fixtureIntact]）。
     *
     * @param context 自動測試的環境。
     * @param name 案例名稱。
     * @param block 案例。
     * @return 共用的測試世界完好、而且沒有要求停止之後所有步驟時為 true。
     */
    private suspend fun case(context: AutotestContext, name: String, block: suspend () -> Unit): Boolean {
        var intact = false
        try {
            block()
        } finally {
            intact = withContext(NonCancellable) { fixtureIntact(context, name) }
        }
        return intact && usable(context)
    }

    /**
     * 檢查共用的測試世界；不完好時記為失敗並要求停止之後所有步驟。不丟出例外（取消除外）。
     *
     * @param context 自動測試的環境。
     * @param name 剛結束的案例名稱。
     * @return 完好時為 true。
     */
    private suspend fun fixtureIntact(context: AutotestContext, name: String): Boolean {
        val failure = try {
            fixtureFailure(context)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            "Checking the shared test world failed: $e"
        }
        if (failure == null) return true
        context.check("The shared test world is intact after $name", false, failure)
        context.abortRun("The shared test world is not intact after $name: $failure")
        return false
    }

    /** @return 共用的測試世界不完好的原因；完好時為 null。 */
    private suspend fun fixtureFailure(context: AutotestContext): String? {
        touchedOwners.firstOrNull { it.cleanupPending || it.stopCleanup == TickLeaseOutcome.RESTORE_FAILED }?.let {
            return "A tick rate is not restored: ${it.state()} stop cleanup ${it.stopCleanup}"
        }
        if (AutotestClientTickRate.lease?.isClosed == false) return "A tick lease is still held"
        val shared = fixture ?: return "The shared test world is not captured"
        identityFailure(context, shared)?.let { return it }
        val interval = onCaptured(context, shared.server, "the tick interval read") { currentTickIntervalNanos(shared.server) }
        // 讀取期間可能換了世界或連線：讀到的值只在身分沒變時才算數。
        identityFailure(context, shared)?.let { return it }
        return when (interval) {
            is AutotestWaitResult.Failed -> interval.reason
            is AutotestWaitResult.Ready -> if (interval.value == baselineTickIntervalNanos) null else "The server tick interval is ${interval.value} ns"
        }
    }

    /** @return 用戶端不在 [shared] 這個共用世界時的原因；仍在時為 null。 */
    private fun identityFailure(context: AutotestContext, shared: SharedFixture): String? {
        val client = context.client
        val same = client.singleplayerServer === shared.server && client.level === shared.level && client.connection === shared.connection
        return if (same) null else "The client is no longer in the shared test world"
    }

    /** @return 目前用戶端所在世界的身分；不在世界中時為 null。 */
    private fun captureFixture(context: AutotestContext): SharedFixture? {
        val client = context.client
        val server = client.singleplayerServer ?: return null
        val level = client.level ?: return null
        val connection = client.connection ?: return null
        return SharedFixture(server, level, connection)
    }

    /** 探測計時器：原版與租約間隔各自要求的刻數。 */
    private fun probe(context: AutotestContext) {
        val client = context.client
        val mismatches = AutotestClientTickRate.probeBranchMismatches
        listOf(50L to (1 to 10), 20L to (0 to 4), 70L to (1 to 14)).forEach { (elapsed, expected) ->
            val (vanilla, vanillaMillis) = probeRequestedTicks(client, elapsed, null)
            context.check("A fresh timer requests ${expected.first} tick(s) after $elapsed ms at the vanilla rate", vanilla == expected.first, "$vanilla at $vanillaMillis ms")
            val (fast, fastMillis) = probeRequestedTicks(client, elapsed, INTERVAL_MILLIS)
            context.check("A fresh timer requests ${expected.second} tick(s) after $elapsed ms at the lease rate", fast == expected.second && fastMillis == INTERVAL_MILLIS, "$fast at $fastMillis ms")
        }
        val branchMismatches = AutotestClientTickRate.probeBranchMismatches - mismatches
        context.check("The probe conversions match the vanilla branch observation", branchMismatches == 0L, "$branchMismatches")
    }

    /**
     * 正常的租約。
     *
     * @return 通過時為 true；之後的案例依賴它。
     */
    private suspend fun normalLease(context: AutotestContext): Boolean {
        var quotaFailure: String? = null
        val (lease, release) = leased(context, "Normal lease") { quotaFailure = context.awaitTickLeaseQuota(it, QUOTA) { checkNotNull(fixture).server.tickCount } } ?: return false
        val result = release.result
        val server = result?.server
        val client = release.client
        val evidence = listOf(
            context.check("Both sides complete at least $QUOTA accelerated ticks", quotaFailure == null, quotaFailure),
            context.check("The normal lease is restored without interference", result?.outcome == TickLeaseOutcome.RESTORED && result.interference == null, "$result ${release.failure}"),
            context.check(
                name = "The server opens the window and completes at least $QUOTA admitted ticks with every loop sampled",
                passed = server != null && server.opened && server.completed >= QUOTA && server.admitted >= server.completed && server.sampleMisses == 0L,
                detail = "$server",
            ),
            context.check(
                name = "The client completes at least $QUOTA admitted ticks",
                passed = client.completions >= QUOTA && client.executedTicks >= client.completions && client.admittedBatches > 0,
                detail = "$client",
            ),
            context.check("Every client hook fires", HOOKS.all { (client.hookCalls[it] ?: 0L) > 0L }, "${client.hookCalls}"),
            context.check("Every client hook matches its independent observation", client.hookMismatches.isEmpty(), "${client.hookMismatches}"),
        ).all { it }
        // 已知 hook 失效或改回沒有成功時，回到原速的觀察沒有意義。
        if (!evidence || !usable(context)) return false
        val recovery = listOf(
            clientRestored(context, lease, "the normal lease"),
            serverBaselineSampled(context, lease.owner, checkNotNull(fixture).server),
            baselineRestored(context, "after the normal lease"),
        )
        return recovery.all { it }
    }

    /** 柵欄一直裝著：用戶端從未以租約間隔換算，窗口不開。 */
    private suspend fun barrier(context: AutotestContext) {
        val (lease, release) = leased(context, "Barrier lease", barrier = true) { lease ->
            val blocked = awaitBarrierBlock(context, lease)
            context.check("The barrier blocks a conversion", blocked == null, blocked)
        } ?: return
        val client = release.client
        context.check("A barred client never converts with the lease interval", client.fastConversions == 0L && client.admittedBatches == 0L, "$client")
        context.check("The window never opens while the client is barred", release.result?.server?.opened == false, "${release.result}")
        context.check("The barred lease is restored", release.result?.outcome == TickLeaseOutcome.RESTORED, "${release.result}")
        if (usable(context)) clientRestored(context, lease, "the barred lease")
    }

    /**
     * 等柵欄擋下一次換算。下列情況結束等待並回傳原因：租約已不是擁有中（例如暫停或區網開放讓它失效）、身分改變、或用戶端世界的遊戲
     * 時間已分 [PROGRESS_FRAMES] 次往前而沒有擋下（換算 hook 沒有觸發），見 [WorldTimeProgress]。
     *
     * @param context 自動測試的環境。
     * @param lease 裝著柵欄的租約。
     * @return 擋下時為 null；否則是原因。
     */
    private suspend fun awaitBarrierBlock(context: AutotestContext, lease: AutotestClientTickLease): String? {
        val client = context.client
        val worldTime = WorldTimeProgress()
        val blocked = context.awaitWithLifetime("the barrier to block a conversion", lifetime = { null }) {
            val advances = worldTime.observe(client.level?.gameTime)
            when {
                lease.liveBlocked > 0 -> AutotestWaitOutcome.Ready(null)
                !lease.checkIdentity() || lease.owner.state() !is TickLeaseState.Owned -> AutotestWaitOutcome.Ready(
                    value = "The lease left ownership before a blocked conversion: ${tickLeaseInterference(lease) ?: lease.owner.state()}",
                )
                advances >= PROGRESS_FRAMES -> AutotestWaitOutcome.Ready("No blocked conversion after $advances world time advance(s): the conversion hook did not fire")
                else -> AutotestWaitOutcome.Pending("No blocked conversion yet")
            }
        }
        return when (blocked) {
            is AutotestWaitResult.Ready -> blocked.value
            is AutotestWaitResult.Failed -> blocked.reason
        }
    }

    /** 外部寫入與基準同值：租約失效，寫入的值保留。 */
    private suspend fun externalBaselineWrite(context: AutotestContext) {
        interference(context, "external write of the baseline value", "External tick rate write", TickLeaseOutcome.EXTERNALLY_SUPERSEDED) {
            context.onServer { writeTickIntervalExternally(it, baselineTickIntervalNanos) }
        }
    }

    /** 外部寫入與加速同值：租約失效，寫入的值保留；之後由步驟在同一個伺服器寫回基準並確認。 */
    private suspend fun externalAcceleratedWrite(context: AutotestContext) {
        val server = checkNotNull(fixture).server
        // 送出加速值的寫入之前才需要寫回：取得失敗時不碰伺服器的刻速，殘留責任留給停止路徑。
        var armed = false
        try {
            interference(context, "external write of the accelerated value", "External tick rate write", TickLeaseOutcome.EXTERNALLY_SUPERSEDED) {
                armed = true
                context.onServer { writeTickIntervalExternally(it, INTERVAL_NANOS) }
            }
            val kept = onCaptured(context, server, "the kept interval read") { currentTickIntervalNanos(server) }
            context.check("The external accelerated value is kept after the lease", (kept as? AutotestWaitResult.Ready)?.value == INTERVAL_NANOS, "$kept")
        } finally {
            if (armed) {
                // 外部的值不屬於擁有者的改回責任，由步驟在同一個伺服器寫回並確認；沒有確認（含途中丟出例外）時之後的步驟不能用。
                var failure: String? = "The baseline write-back did not complete"
                try {
                    failure = withContext(NonCancellable) { writeBaselineBack(context, server) }
                } finally {
                    failure?.let { context.abortRun("The tick rate could not be written back to the baseline: $it") }
                }
            }
        }
    }

    /**
     * 在抓住的伺服器把刻間隔寫回基準並讀回確認；不丟出例外（取消除外）。
     *
     * @param context 自動測試的環境。
     * @param server 抓住的整合伺服器。
     * @return 寫回並確認時為 null；否則是原因。
     */
    private suspend fun writeBaselineBack(context: AutotestContext, server: MinecraftServer): String? {
        val written = onCaptured(context, server, "the baseline write") { writeTickIntervalExternally(server, baselineTickIntervalNanos) }
        if (written is AutotestWaitResult.Failed) return written.reason
        val read = onCaptured(context, server, "the baseline read") { currentTickIntervalNanos(server) }
        val interval = (read as? AutotestWaitResult.Ready)?.value
        val passed = context.check("The server tick interval is the baseline after writing the baseline back", interval == baselineTickIntervalNanos, "$read")
        return if (passed) null else "$read"
    }

    /**
     * 在抓住的伺服器執行 [action] 並等結果；伺服器不收下、停止或 [action] 丟出例外時回傳失敗，不丟出（取消除外）。
     *
     * @param context 自動測試的環境。
     * @param server 抓住的整合伺服器。
     * @param operation 動作的說明。
     * @param action 在伺服器主執行緒執行的動作。
     * @return 結果或失敗原因。
     */
    private suspend fun <T> onCaptured(context: AutotestContext, server: MinecraftServer, operation: String, action: () -> T): AutotestWaitResult<T> {
        val work = try {
            server.executeDeferred(action)
        } catch (e: RejectedExecutionException) {
            return AutotestWaitResult.Failed("The server rejected $operation: $e")
        }
        return context.awaitWithLifetime(operation, lifetime = { if (server.isRunning) null else "The integrated server stopped" }) { deferredOutcome(operation, work) }
    }

    /**
     * 這個版本的一個伺服器干擾。
     *
     * @param context 自動測試的環境。
     * @param case 干擾案例。
     */
    private suspend fun serverInterference(context: AutotestContext, case: TickRateInterferenceCase) {
        var sprintTicks = 0L
        interference(context, case.name, case.reason, TickLeaseOutcome.RESTORED) { lease ->
            sprintTicks = lease.owner.sprintTicks
            context.onServer(case.action)
            if (case.runsSprintTick) awaitServerTicks(context, CHECKPOINT_TICKS)
        }
        if (!usable(context)) return
        if (case.runsSprintTick) {
            val observed = context.onServer { AutotestTickRateOwners.get(it)?.sprintTicks ?: 0L } - sprintTicks
            context.check("The sprint branch hook fires after the ${case.name}", observed > 0L, "$observed")
        }
        baselineRestored(context, "after the ${case.name}")
    }

    /**
     * 擁有中的一次干擾：[interfere] 做完時干擾已發生（同步的入口，或由它自己等到檢查點），之後立即讀擁有者記下的原因。
     *
     * @param context 自動測試的環境。
     * @param name 干擾名稱。
     * @param reason 預期的失效原因。
     * @param outcome 預期的處置。
     * @param interfere 造成干擾。
     */
    private suspend fun interference(
        context: AutotestContext,
        name: String,
        reason: String,
        outcome: TickLeaseOutcome,
        interfere: suspend (AutotestClientTickLease) -> Unit,
    ) {
        var recorded: String? = null
        val (lease, release) = leased(context, "Lease with $name") {
            interfere(it)
            recorded = tickLeaseInterference(it)
        } ?: return
        context.check("The $name invalidates the lease", recorded == reason, recorded ?: "No interference recorded: the hook for $name did not fire")
        context.check("The lease with $name ends as $outcome", release.result?.outcome == outcome && release.result.interference == reason, "${release.result}")
        if (usable(context)) clientRestored(context, lease, "the lease with $name")
    }

    /** 擁有中暫停：租約失效；釋放在恢復之前完成，暫停期間世界時間不前進；恢復之後可以再取得新的租約。 */
    private suspend fun pauseWhileOwned(context: AutotestContext) {
        val client = context.client
        try {
            var paused = false
            var recorded: String? = null
            var before = 0L
            val (lease, release) = leased(context, "Lease paused while owned") {
                client.pauseGame(false)
                // 伺服器在同一次刻處理中設定暫停旗標並走暫停分支，所以看到旗標時暫停的 hook 已經執行過。
                paused = context.waitUntil { context.integratedServerPaused() }
                recorded = tickLeaseInterference(it)
                before = context.onServer { server -> server.overworld().gameTime }
            } ?: return
            val after = context.onServer { server -> server.overworld().gameTime }
            context.check("The integrated server pauses", paused)
            context.check("Pausing invalidates the lease", recorded == "Paused", recorded ?: "No interference recorded: the pause hook did not fire")
            context.check("The paused lease is restored", release.result?.outcome == TickLeaseOutcome.RESTORED, "${release.result}")
            context.check("The release completes while still paused without advancing the world", client.isPaused && before == after, "paused ${client.isPaused}, $before -> $after")
            if (!usable(context)) return
            baselineRestored(context, "after the pause")
            client.setScreen(null)
            resumed(context)
            clientRestored(context, lease, "the paused lease")
        } finally {
            if (client.screen != null) client.setScreen(null)
        }
    }

    /** 等暫停結束並記錄。用戶端也離開暫停之後才結束，之後可以觀察它回到原速。 */
    private suspend fun resumed(context: AutotestContext) {
        val failure = context.awaitServerUnpaused()
        context.check("The game resumes after the pause", failure == null, failure)
    }

    /** 恢復之後的租約：暫停沒有留下會影響下一個租約的狀態。 */
    private suspend fun leaseAfterResuming(context: AutotestContext) {
        var quotaFailure: String? = null
        val (_, release) = leased(context, "Lease after resuming") { quotaFailure = context.awaitTickLeaseQuota(it, QUOTA) { checkNotNull(fixture).server.tickCount } } ?: return
        context.check("A lease after resuming completes its quota", quotaFailure == null && release.client.hookMismatches.isEmpty(), "$quotaFailure ${release.client}")
        context.check("The lease after resuming is restored", release.result?.outcome == TickLeaseOutcome.RESTORED, "${release.result}")
    }

    /** 暫停中取得：取得任務重新檢查資格，不寫入。 */
    private suspend fun pauseBeforeAcquire(context: AutotestContext) {
        val client = context.client
        var unexpected: AutotestClientTickLease? = null
        try {
            client.pauseGame(false)
            if (!context.check("The integrated server pauses", context.waitUntil { context.integratedServerPaused() })) return
            unexpected = refused(context, "A paused server refuses the lease without writing")
            if (usable(context)) baselineRestored(context, "after the refused lease")
        } finally {
            client.setScreen(null)
        }
        resumed(context)
        // 暫停中不換算遊戲時間：意外取得的租約在恢復之後才觀察回到原速。
        if (usable(context)) unexpected?.let { clientRestored(context, it, "the unexpected lease") }
    }

    /**
     * 關服與區網開放在拋棄式世界做，之後回到共用的測試世界。中途失敗、取消或還在進入時，也先關掉拋棄式世界（看用戶端是否還有世界或
     * 整合伺服器），再回到共用的測試世界；回不去時停止之後所有步驟。
     */
    private suspend fun disposableWorlds(context: AutotestContext) {
        val client = context.client
        var returned = false
        try {
            if (!leaveWorld(context, "Left the shared test world for the disposable world cases")) return
            if (!context.waitToEnterWorld("Entered a disposable world for the stop case", AutotestWorld.createAndEnter(client, DISPOSABLE_LEVEL_ID))) return
            serverStop(context)
            if (!usable(context)) return
            if (client.level != null && !leaveWorld(context, "Left the disposable world after the stop case")) return
            if (!context.waitToEnterWorld("Entered a disposable world for the LAN case", AutotestWorld.createAndEnter(client, DISPOSABLE_LEVEL_ID))) return
            lanPublication(context)
            if (!usable(context)) return
            leaveWorld(context, "Left the disposable world")
        } finally {
            // 從第一次離開起，任何出口（失敗、例外、取消）在確認回到共用的測試世界之前都要求停止之後所有步驟。
            try {
                returned = withContext(NonCancellable) { returnToSharedWorld(context) }
            } finally {
                if (!returned) context.abortRun("The shared test world could not be re-established")
            }
        }
    }

    /**
     * 關掉還在的世界（含還在進入中的整合伺服器），再回到共用的測試世界；不丟出例外（取消除外）。
     *
     * @return 確認回到共用的測試世界時為 true。
     */
    private suspend fun returnToSharedWorld(context: AutotestContext): Boolean {
        val client = context.client
        // 有殘留改回責任時由 [recoverCleanup] 離開，以便讀到停止路徑的結果。
        if (touchedOwners.any { it.cleanupPending }) return false
        return try {
            if ((client.level != null || client.singleplayerServer != null) && !leaveWorld(context, "Left the disposable world before returning")) {
                false
            } else {
                context.waitToEnterWorld("Re-entered the shared test world", AutotestWorld.reenter(client)) && captureFixture(context)?.also { fixture = it } != null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            context.check("Re-entered the shared test world", false, "$e")
            false
        }
    }

    /** 擁有中關服：停止路徑結束這個世代並改回。 */
    private suspend fun serverStop(context: AutotestContext) {
        val acquisition = acquire(context)
        val lease = acquisition.lease
        if (!context.check("Stop case: the lease is acquired", lease != null, "${acquisition.failure} ${acquisition.result}") || lease == null) return
        var release: AutotestTickLeaseRelease? = null
        val left = try {
            leaveWorld(context, "Left the disposable world while the lease is owned")
        } finally {
            try {
                release = withContext(NonCancellable) { context.releaseTickLease(lease) }
            } finally {
                markCleanup(context, lease.owner)
            }
        }
        // 世界已經離開：這只讓用戶端 hook 不再指向這個租約，結果不是回到原速的觀察。
        context.awaitClientRestored(lease)
        if (!left) return
        context.check("Stopping the server ends the lease", release.result?.outcome == TickLeaseOutcome.SERVER_STOPPED, "${release.result} ${release.failure}")
        val restored = context.check("The stop path restores the tick rate", lease.owner.stopCleanup == TickLeaseOutcome.RESTORED, "${lease.owner.stopCleanup}")
        if (!restored) context.abortRun("The stop path could not restore the tick rate")
    }

    /** 擁有中開放區網：租約失效並改回；之後的取得被拒。 */
    private suspend fun lanPublication(context: AutotestContext) {
        interference(context, "LAN publication", "LAN publication", TickLeaseOutcome.RESTORED) {
            // 與原版的區網畫面相同，在用戶端執行緒上開放；開放的入口在開始監聽之前同步讓租約失效。
            val published = context.client.singleplayerServer?.publishServer(GameType.CREATIVE, false, HttpUtil.getAvailablePort()) == true
            context.check("The disposable world opens to LAN", published)
        }
        if (!usable(context)) return
        val unexpected = refused(context, "A world open to LAN refuses the lease")
        if (usable(context)) unexpected?.let { clientRestored(context, it, "the unexpected lease") }
    }

    /**
     * 預期被拒的取得；意外取得時照常釋放並檢查改回責任。
     *
     * 兩種沒有寫入的結束都算被拒：取得任務自己檢查出不能取得，或伺服器在任務執行之前就先讓這個世代失效。暫停中的伺服器兩者都可能先到。
     *
     * @param context 自動測試的環境。
     * @param name 檢查名稱。
     * @return 意外取得而已釋放的租約，由呼叫端在可以觀察時確認回到原速；被拒時為 null。
     */
    private suspend fun refused(context: AutotestContext, name: String): AutotestClientTickLease? {
        val acquisition = acquire(context)
        context.check(
            name = name,
            passed = acquisition.lease == null &&
                acquisition.result?.let { result ->
                    result.outcome == TickLeaseOutcome.INELIGIBLE ||
                        result.outcome == TickLeaseOutcome.NOT_WRITTEN &&
                        result.interference != null &&
                        result.acquireError == null
                } == true,
            detail = "${acquisition.failure} ${acquisition.result}",
        )
        val lease = acquisition.lease ?: return null
        try {
            withContext(NonCancellable) { context.releaseTickLease(lease) }
        } finally {
            markCleanup(context, lease.owner)
        }
        return lease
    }

    /**
     * 取得租約、執行 [during]、一定釋放。
     *
     * @param context 自動測試的環境。
     * @param name 案例名稱。
     * @param barrier 取得時是否裝上柵欄。
     * @param during 擁有中要做的事。
     * @return 租約與釋放結果；取得失敗時為 null。
     */
    private suspend fun leased(
        context: AutotestContext,
        name: String,
        barrier: Boolean = false,
        during: suspend (AutotestClientTickLease) -> Unit,
    ): Pair<AutotestClientTickLease, AutotestTickLeaseRelease>? {
        val acquisition = acquire(context, barrier)
        val lease = acquisition.lease
        if (!context.check("$name: the lease is acquired", lease != null, "${acquisition.failure} ${acquisition.result}") || lease == null) return null
        var release: AutotestTickLeaseRelease? = null
        try {
            during(lease)
        } finally {
            try {
                release = withContext(NonCancellable) { context.releaseTickLease(lease) }
            } finally {
                markCleanup(context, lease.owner)
            }
        }
        return lease to release
    }

    /**
     * 取得租約，記下登記過世代的擁有者；沒有取得時確認取得的回滾沒有留下改回責任。
     *
     * @param context 自動測試的環境。
     * @param barrier 取得時是否裝上柵欄。
     * @return 取得的結果。
     */
    private suspend fun acquire(context: AutotestContext, barrier: Boolean = false): AutotestTickLeaseAcquisition {
        // 登記成功時立即記下擁有者：取得途中被取消或丟出例外時，步驟結束的檢查仍看得到它的改回責任。
        val acquisition = context.acquireTickLease(INTERVAL_NANOS, barrier) { touchedOwners += it }
        if (acquisition.lease == null) markCleanup(context, acquisition.owner)
        return acquisition
    }

    /**
     * 擁有者有殘留的改回責任時，先要求停止之後所有步驟；離開世界與停止路徑的結果由 [recoverCleanup] 處理。
     *
     * @param context 自動測試的環境。
     * @param owner 擁有者；沒有時不做事。
     */
    private fun markCleanup(context: AutotestContext, owner: AutotestTickRateOwner?) {
        if (owner == null) return
        touchedOwners += owner
        if (owner.cleanupPending) context.abortRun("The integrated server's tick rate could not be restored")
    }

    /**
     * 步驟結束時（含例外與取消），檢查這次執行登記過世代的每個擁有者：還有殘留的改回責任、或停止路徑沒能改回時，記為失敗並要求停止
     * 之後所有步驟。殘留責任屬於目前的整合伺服器時離開世界，讓停止路徑改回（擁有者保留原本的終止結果）。
     *
     * @param context 自動測試的環境。
     */
    private suspend fun recoverCleanup(context: AutotestContext) {
        val failed = touchedOwners.filter { it.cleanupPending || it.stopCleanup == TickLeaseOutcome.RESTORE_FAILED }
        if (failed.isEmpty()) return
        context.abortRun("The integrated server's tick rate could not be restored")
        failed.forEach { context.check("The tick rate is restored after the cases", false, "${it.state()} stop cleanup ${it.stopCleanup}") }
        val current = context.client.singleplayerServer?.let { AutotestTickRateOwners.get(it) }?.takeIf { it in failed && it.cleanupPending } ?: return
        if (leaveWorld(context, "Left the world so the stop path restores the tick rate")) {
            context.check("The stop path restores the leftover tick rate", current.stopCleanup == TickLeaseOutcome.RESTORED, "${current.stopCleanup} ${current.state()}")
        }
    }

    /** @return 沒有要求停止之後所有步驟時為 true。 */
    private fun usable(context: AutotestContext): Boolean = context.abortReason == null

    /**
     * 等用戶端回到原版換算並記成檢查。
     *
     * @param context 自動測試的環境。
     * @param lease 已釋放的租約。
     * @param name 租約的說明。
     * @return 通過時為 true。
     */
    private suspend fun clientRestored(context: AutotestContext, lease: AutotestClientTickLease, name: String): Boolean {
        val failure = context.awaitClientRestored(lease)
        return context.check("The client converts with the vanilla interval after $name", failure == null, failure)
    }

    /**
     * 伺服器在改回之後以基準間隔排程過至少一輪，在抓住的伺服器上觀察。每次在伺服器主執行緒一次讀出樣本數、是否被取代與刻數：已有
     * 樣本就通過（之後才被取代不影響）；沒有樣本而改回的值已被取代時說明取代；等到 [CHECKPOINT_TICKS] 刻之後仍沒有就判定取樣 hook
     * 沒有觸發；等待本身結束（例如伺服器停止）時回報那個原因。
     *
     * @param context 自動測試的環境。
     * @param owner 擁有者。
     * @param server 擁有者所屬的整合伺服器。
     * @return 通過時為 true。
     */
    private suspend fun serverBaselineSampled(context: AutotestContext, owner: AutotestTickRateOwner, server: MinecraftServer): Boolean {
        val name = "The server schedules with the restored baseline interval after the lease"
        val start = when (val tick = onCaptured(context, server, "the server tick read") { server.tickCount }) {
            is AutotestWaitResult.Failed -> return context.check(name, false, tick.reason)
            is AutotestWaitResult.Ready -> tick.value
        }
        val observed = context.awaitWithLifetime("the baseline sample", lifetime = { if (server.isRunning) null else "The integrated server stopped" }) {
            when (val read = onCaptured(context, server, "the baseline sample read") { Triple(owner.baselineSamplesAfterEnd, owner.restoreSuperseded, server.tickCount) }) {
                is AutotestWaitResult.Failed -> AutotestWaitOutcome.Failed(read.reason)
                is AutotestWaitResult.Ready -> {
                    val (samples, superseded, tick) = read.value
                    if (samples > 0 || superseded || tick >= start + CHECKPOINT_TICKS) AutotestWaitOutcome.Ready(read.value) else AutotestWaitOutcome.Pending("$samples sample(s)")
                }
            }
        }
        val (samples, superseded, tick) = when (observed) {
            is AutotestWaitResult.Failed -> return context.check(name, false, observed.reason)
            is AutotestWaitResult.Ready -> observed.value
        }
        val detail = when {
            samples > 0 -> "$samples sample(s)"
            superseded -> "The restored value was superseded by another write before the first sample"
            else -> "No sample after ${tick - start} server tick(s): the loop sample hook did not fire"
        }
        return context.check(name, samples > 0, detail)
    }

    /**
     * 等伺服器的刻數前進 [ticks] 刻（伺服器自己的刻計數，與租約的 hook 無關）。
     *
     * @param context 自動測試的環境。
     * @param ticks 刻數。
     */
    private suspend fun awaitServerTicks(context: AutotestContext, ticks: Int) {
        val start = context.onServer { it.tickCount }
        context.check("The server advances $ticks tick(s)", context.waitUntil { context.onServer { it.tickCount } >= start + ticks })
    }

    /**
     * @param context 自動測試的環境。
     * @param moment 時機說明。
     * @return 伺服器的刻間隔是基準值時記為通過。
     */
    private suspend fun baselineRestored(context: AutotestContext, moment: String): Boolean {
        val interval = context.onServer { currentTickIntervalNanos(it) }
        return context.check("The server tick interval is the baseline $moment", interval == baselineTickIntervalNanos, "$interval ns")
    }

    /**
     * 存檔並離開目前的世界，等整合伺服器確實結束。
     *
     * @param context 自動測試的環境。
     * @param name 檢查名稱。
     * @return 離開時為 true。
     */
    private suspend fun leaveWorld(context: AutotestContext, name: String): Boolean {
        AutotestWorld.saveAndQuit(context.client)
        return context.waitToLeaveWorld(name)
    }
}
