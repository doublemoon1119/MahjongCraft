package com.doublemoon1119.mahjongcraft.platform.minecraft.config

import kotlinx.serialization.Serializable

/** 伺服器處理 [ServerConfigRequest] 的結果。 */
@Serializable
enum class ServerConfigResponseResult {
    /** 只讀取，或修改已寫入設定檔並生效。 */
    ACCEPTED,

    /** 玩家沒有調整伺服器設定的權限。 */
    NO_PERMISSION,

    /** 設定在要求根據的值之後改變過，沒有修改。 */
    STALE,

    /** 設定檔改過但還沒重新載入，沒有修改。 */
    FILE_CHANGED,

    /** 修改會刪除牌譜或停止記錄，需要先確認，沒有修改。 */
    CONFIRMATION_REQUIRED,

    /** 無法讀取、寫入或套用設定。 */
    FAILED,
}
