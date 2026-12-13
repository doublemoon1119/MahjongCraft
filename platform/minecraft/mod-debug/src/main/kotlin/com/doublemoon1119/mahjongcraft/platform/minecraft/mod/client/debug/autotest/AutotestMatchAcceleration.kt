@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate.AutotestClientTickLease
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate.AutotestTickLeaseRelease
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate.acquireTickLease
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate.awaitClientRestored
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate.awaitTickLeaseQuota
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate.releaseTickLease
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestPlayLease
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestTickMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate.AutotestTickRateOwner
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate.AutotestTickRateOwners
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate.TickLeaseOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate.TickLeaseResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate.TickLeaseState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.baselineTickIntervalNanos
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.server.MinecraftServer
import kotlin.time.Duration
import kotlin.uuid.Uuid

/** 加速的一輪中，閘門打開時伺服器每刻的間隔（原版的十分之一）。 */
internal const val ACCELERATED_MATCH_INTERVAL_NANOS = 5_000_000L

/**
 * 執行 [block]，期間讓一張牌桌的對局可以加速打完。
 *
 * - 兩種模式都讓這張牌桌的 AI 決策不限等待，[block] 結束之後改回：AI 的結果與等待上限誰先到不影響這一場。卡住由 CI 的時間上限回報。
 * - 加速的一輪以 [withTickLease] 執行 [block]，閘門是這張牌桌正在推進，兩邊各完成一個加速刻之後才執行。原速的一輪不取得租約。
 *
 * @param server 整合伺服器。
 * @param tableId 牌桌識別碼。
 * @param block 開這一場並等它結束；失敗時回傳 null，並自行記錄。
 * @return [block] 的結果與加速的一輪的租約證據（原速時為 null）；失敗時為 null，已記錄。
 */
internal suspend fun <T : Any> AutotestContext.withMatchAcceleration(server: MinecraftServer, tableId: Uuid, block: suspend () -> T?): Pair<T, AutotestPlayLease?>? {
    val world = AutotestWorldServices.services(server)
    return AutotestWorldServices.debug(server).aiDecisionTimeouts.override(tableId, Duration.INFINITE).use {
        if (AutotestClientRunner.tickMode() == AutotestTickMode.ACCELERATED) {
            withTickLease(server, gateClosed = { world.advanceManager.isAdvancing(tableId) }, awaitFastTick = true, block = block)
        } else {
            block()?.let { it to null }
        }
    }
}

/**
 * 持有刻速租約執行 [block]：閘門打開時以 [ACCELERATED_MATCH_INTERVAL_NANOS] 前進，關著時回到基準間隔。
 *
 * - [awaitFastTick] 時兩邊各完成一個加速刻之後才執行 [block]；否則租約一發布就執行，閘門一直關著時整段以基準間隔進行。
 * - [block] 結束之後（包括失敗、例外或取消）釋放，並確認伺服器改回、沒有干擾；無法確認時停止之後所有步驟。之後確認用戶端回到原版換算。
 * - 登記過世代的擁有者在最後一定檢查（包括取得失敗、例外或取消）：仍有改回責任或停止路徑沒能改回時記為失敗並停止之後所有步驟；
 *   責任屬於目前的整合伺服器時離開世界，讓停止路徑改回。
 *
 * @param server 整合伺服器。
 * @param gateClosed 閘門是否關著。
 * @param awaitFastTick 是否先等兩邊各完成一個加速刻。
 * @param block 要執行的工作；失敗時回傳 null，並自行記錄。
 * @return [block] 的結果與租約證據；失敗時為 null，已記錄。
 */
internal suspend fun <T : Any> AutotestContext.withTickLease(
    server: MinecraftServer,
    gateClosed: () -> Boolean,
    awaitFastTick: Boolean,
    block: suspend () -> T?,
): Pair<T, AutotestPlayLease>? {
    var owner: AutotestTickRateOwner? = null
    try {
        var lease: AutotestClientTickLease? = null
        var release: AutotestTickLeaseRelease? = null
        val returned = try {
            val acquisition = acquireTickLease(intervalNanos = ACCELERATED_MATCH_INTERVAL_NANOS, gateClosed = gateClosed) { owner = it }
            val held = acquisition.lease ?: return null.also {
                check("The tick lease is acquired", false, "${acquisition.failure} ${acquisition.result}")
                if (!baselineConfirmed(acquisition.result)) abortRun("The failed tick lease acquisition left the tick rate unconfirmed")
            }
            lease = held
            if (awaitFastTick) {
                val quota = awaitTickLeaseQuota(held, quota = 1) { server.tickCount }
                if (!check("Both sides complete an accelerated tick before the match", quota == null, quota)) return null
            }
            block()
        } finally {
            lease?.let { held ->
                try {
                    release = withContext(NonCancellable) { releaseTickLease(held) }
                } finally {
                    val result = release?.result
                    val restoredServer = result?.outcome == TickLeaseOutcome.RESTORED && result.interference == null
                    if (!check("The tick lease restores the server's tick rate", restoredServer, "$result ${release?.failure}")) {
                        abortRun("The tick lease did not restore the server's tick rate")
                    }
                }
            }
        }
        val held = lease
        val ended = checkNotNull(release)
        val result = checkNotNull(ended.result)
        if (result.outcome != TickLeaseOutcome.RESTORED || result.interference != null) return null
        val restored = awaitClientRestored(held)
        if (!check("The client converts with the vanilla interval after the lease", restored == null, restored)) return null
        val evidence = AutotestPlayLease(
            baselineIntervalNanos = baselineTickIntervalNanos,
            intervalNanos = ACCELERATED_MATCH_INTERVAL_NANOS,
            restore = result.outcome.name.lowercase().replace('_', '-'),
            interference = result.interference,
            serverCompleted = result.server?.completed ?: 0L,
            clientCompleted = ended.client.completions,
        )
        return returned?.let { it to evidence }
    } finally {
        owner?.let { withContext(NonCancellable) { recoverTickRate(it) } }
    }
}

/**
 * 擁有者仍有改回責任、停止路徑沒能改回，或世代的終止結果無法確認刻速是基準時：記為失敗並停止之後所有步驟。責任屬於目前的整合
 * 伺服器時離開世界，讓停止路徑改回。
 *
 * @param owner 登記過世代的擁有者。
 */
private suspend fun AutotestContext.recoverTickRate(owner: AutotestTickRateOwner) {
    val ended = (owner.state() as? TickLeaseState.Ended)?.result
    val unconfirmed = ended != null && !baselineConfirmed(ended)
    if (!owner.cleanupPending && owner.stopCleanup != TickLeaseOutcome.RESTORE_FAILED && !unconfirmed) return
    abortRun("The integrated server's tick rate could not be restored")
    check("The tick rate is restored after the lease", false, "${owner.state()} stop cleanup ${owner.stopCleanup}")
    val current = client.singleplayerServer?.let { AutotestTickRateOwners.get(it) }?.takeIf { it === owner && it.cleanupPending } ?: return
    AutotestWorld.saveAndQuit(client)
    if (waitToLeaveWorld("Left the world so the stop path restores the tick rate")) {
        check("The stop path restores the leftover tick rate", current.stopCleanup == TickLeaseOutcome.RESTORED, "${current.stopCleanup} ${current.state()}")
    }
}

/**
 * 終止結果是否確定刻速是基準：沒有寫入、不符合資格或已改回，而且沒有干擾。外部寫入取代、改回失敗與伺服器停止都不算。
 *
 * @param result 終止結果；沒有時為 false。
 * @return 確定是基準時為 true。
 */
private fun baselineConfirmed(result: TickLeaseResult?): Boolean = result != null &&
    result.interference == null &&
    result.outcome in setOf(TickLeaseOutcome.NOT_WRITTEN, TickLeaseOutcome.INELIGIBLE, TickLeaseOutcome.RESTORED, TickLeaseOutcome.RESTORED_WITH_ERROR)
