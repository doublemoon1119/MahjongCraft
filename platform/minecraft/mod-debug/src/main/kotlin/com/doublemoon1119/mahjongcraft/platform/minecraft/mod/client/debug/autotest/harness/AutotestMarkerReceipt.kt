package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestMarker
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitOutcome
import net.minecraft.client.multiplayer.ClientPacketListener

/**
 * 依客戶端記下的事件判斷伺服器送出的標記是否已收到。案例一次只等一個標記，所以第一個收到的標記就是要判斷的那一個。
 *
 * - 還沒收到任何標記時繼續等。
 * - 第一個標記不在 [connection] 上，或不是 [sent]（執行或序號不同）時失敗。
 * - 是 [sent] 時完成，交出標記之前的事件。
 *
 * @param events 案例開始之後記下的事件，依收到的順序。
 * @param sent 伺服器送出的標記。
 * @param connection 案例開始時客戶端的連線。
 * @return 判斷結果。
 */
internal fun markerReceipt(
    events: List<AutotestClientResultEvent>,
    sent: AutotestMarker,
    connection: ClientPacketListener?,
): AutotestWaitOutcome<List<AutotestClientResultEvent>> {
    val index = events.indexOfFirst { it is AutotestClientResultEvent.Marker }
    if (index < 0) return AutotestWaitOutcome.Pending("No marker yet")
    val marker = events[index] as AutotestClientResultEvent.Marker
    return when {
        marker.connection !== connection -> AutotestWaitOutcome.Failed("The marker arrived on another connection")
        marker.marker != sent -> AutotestWaitOutcome.Failed("Received marker ${marker.marker} instead of $sent")
        else -> AutotestWaitOutcome.Ready(events.subList(0, index))
    }
}
