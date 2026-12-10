package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.bootstrap

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.AppCoroutineScope
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.concurrency.ServerStopRunner
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryOutboxWriter
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * 停止一個世界時各段等待的時限。預設值供正式環境使用，測試可以縮短。
 *
 * @property applicationShutdown 等待應用作用域的工作自行結束的上限。
 * @property applicationCancellationGrace 要求取消應用作用域的工作之後，再等它們結束的上限。
 * @property ordinaryGroup 本體一般步驟（應用工作、事件停止、計時器結算）共用的上限。組裝時附加的一般步驟與之後的呈現佇列閒置等待
 *   另外各用一次同樣的上限。
 * @property historyGroup 牌譜寫入器最後寫入與解除接線的上限。包含最後寫入自己的時限，以及等待背景工作與結束移轉的時間；
 *   逾時之後另有 [runnerCancellationGrace]。
 * @property presentationGroup 等待呈現佇列已認領的工作結算的上限。
 * @property finalStep 每一個最後步驟各自的上限。
 * @property runnerCancellationGrace 一組步驟逾時被取消之後，再等它收尾的上限。
 * @property venueDrain 關閉場地寫入之後等待持有中的寫入結束的上限，短於 [finalStep]。
 * @property permitRevoke 結束權威寫入時等待進行中發布許可的上限。
 */
@MahjongCraftInternalApi
class WorldStopTimings(
    val applicationShutdown: Duration = AppCoroutineScope.DEFAULT_SHUTDOWN_TIMEOUT,
    val applicationCancellationGrace: Duration = AppCoroutineScope.DEFAULT_CANCELLATION_GRACE,
    val ordinaryGroup: Duration = ServerStopRunner.STOP_TIMEOUT,
    val historyGroup: Duration = HistoryOutboxWriter.SHUTDOWN_FLUSH_TIMEOUT + HISTORY_DETACH_ALLOWANCE,
    val presentationGroup: Duration = ServerStopRunner.STOP_TIMEOUT,
    val finalStep: Duration = ServerStopRunner.FINAL_STEP_TIMEOUT,
    val runnerCancellationGrace: Duration = ServerStopRunner.CANCELLATION_GRACE,
    val venueDrain: Duration = 4.seconds,
    val permitRevoke: Duration = 2.seconds,
) {
    private companion object {
        /** 牌譜寫入器最後寫入之外，等待背景工作與結束進行中移轉的時間。 */
        val HISTORY_DETACH_ALLOWANCE: Duration = 3.seconds
    }
}
