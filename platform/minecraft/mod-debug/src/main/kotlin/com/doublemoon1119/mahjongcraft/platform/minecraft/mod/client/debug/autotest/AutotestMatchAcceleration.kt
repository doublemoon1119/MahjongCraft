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
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate.TickLeaseOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.baselineTickIntervalNanos
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.server.MinecraftServer
import kotlin.time.Duration
import kotlin.uuid.Uuid

/** 加速的一輪中，牌桌沒有在推進時伺服器每刻的間隔（原版的十分之一）。 */
internal const val ACCELERATED_MATCH_INTERVAL_NANOS = 5_000_000L

/**
 * 執行 [block]，期間讓一張牌桌的對局可以加速打完。
 *
 * - 兩種模式都讓這張牌桌的 AI 決策不限等待，[block] 結束之後改回：AI 的結果與等待上限誰先到不影響這一場。卡住由 CI 的時間上限回報。
 * - 加速的一輪在 [block] 之前取得刻速租約（[ACCELERATED_MATCH_INTERVAL_NANOS]），閘門是這張牌桌正在推進；兩邊各完成一個加速刻之後
 *   才執行 [block]。[block] 結束之後（包括失敗或取消）釋放，並確認伺服器改回、用戶端回到原版換算、沒有干擾。原速的一輪不取得租約。
 * - 釋放之後一定檢查結果，包括取得之後任何失敗、例外或取消：無法確認伺服器改回時停止之後所有步驟，讓之後的步驟不會在錯的刻速下執行。
 *
 * @param server 整合伺服器。
 * @param tableId 牌桌識別碼。
 * @param block 開這一場並等它結束；失敗時回傳 null，並自行記錄。
 * @return [block] 的結果與加速的一輪的租約證據（原速時為 null）；失敗時為 null，已記錄。
 */
internal suspend fun <T : Any> AutotestContext.withMatchAcceleration(server: MinecraftServer, tableId: Uuid, block: suspend () -> T?): Pair<T, AutotestPlayLease?>? {
    val world = AutotestWorldServices.services(server)
    val accelerated = AutotestClientRunner.tickMode() == AutotestTickMode.ACCELERATED
    var lease: AutotestClientTickLease? = null
    var release: AutotestTickLeaseRelease? = null
    val returned = AutotestWorldServices.debug(server).aiDecisionTimeouts.override(tableId, Duration.INFINITE).use {
        try {
            if (accelerated) {
                val acquisition = acquireTickLease(intervalNanos = ACCELERATED_MATCH_INTERVAL_NANOS, gateClosed = { world.advanceManager.isAdvancing(tableId) })
                val held = acquisition.lease ?: return null.also { check("The tick lease is acquired", false, acquisition.failure) }
                lease = held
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
    }
    val held = lease ?: return returned?.let { it to null }
    val ended = checkNotNull(release)
    val result = checkNotNull(ended.result)
    if (result.outcome != TickLeaseOutcome.RESTORED || result.interference != null) return null
    val restored = awaitClientRestored(held)
    if (!check("The client converts with the vanilla interval after the lease", restored == null, restored)) return null
    if (returned == null) return null
    val evidence = AutotestPlayLease(
        baselineIntervalNanos = baselineTickIntervalNanos,
        intervalNanos = ACCELERATED_MATCH_INTERVAL_NANOS,
        restore = result.outcome.name.lowercase().replace('_', '-'),
        interference = result.interference,
        serverCompleted = result.server?.completed ?: 0L,
        clientCompleted = ended.client.completions,
    )
    return returned to evidence
}
