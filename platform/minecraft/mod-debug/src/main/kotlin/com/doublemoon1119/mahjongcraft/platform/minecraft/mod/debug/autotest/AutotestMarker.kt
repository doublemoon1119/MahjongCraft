package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.S2CChannel
import kotlinx.serialization.Serializable

/**
 * 自動測試的結果標記：伺服器在確認一段結果封包都已排出之後，在同一條連線上送出，客戶端收到時那段封包都已先到。
 *
 * @property runId 送出標記的自動測試執行。
 * @property sequence 這次執行內的標記序號。
 */
@Serializable
internal data class AutotestMarker(val runId: String, val sequence: Long)

/** [AutotestMarker] 的頻道。在模組初始化時宣告，所有載入器在客戶端都登記接收器。 */
internal object AutotestMarkerChannel {
    /** 頻道。 */
    val channel = S2CChannel("autotest_marker", AutotestMarker.serializer())
}
