package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.browse

import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** 歷史瀏覽的條件合併與等待上限，不修改伺服器執行限制。 */
internal object HistoryBrowseTiming {
    /** 快速修改條件時，僅保留最後一次有效輸入。 */
    val conditionDebounce: Duration = 300.milliseconds

    /** 包含傳輸與伺服器執行的 client 等待上限。 */
    val responseTimeout: Duration = 10.seconds

    /** 保存狀態輪詢單次要求的等待上限。輪詢本身另有次數與間隔政策。 */
    val archiveResponseTimeout: Duration = 5.seconds
}
