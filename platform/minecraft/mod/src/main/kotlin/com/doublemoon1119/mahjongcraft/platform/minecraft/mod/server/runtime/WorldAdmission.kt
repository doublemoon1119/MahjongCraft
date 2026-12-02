package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi

/**
 * 一次開啟存檔的准入階段，依序推進、不會倒退。只由伺服器執行緒上的生命週期轉送改變；其他執行緒只讀。
 *
 * - [EARLY]：初始階段，從執行環境建立起，到 started 的全部監聽器轉送完為止（轉送期間，先執行的監聽器已載入的東西仍屬於這個階段）。
 * - [READY]：started 的全部監聽器轉送完、沒有監聽器失敗，轉送期間也沒有收到停止通知。就緒只表示入口可用，權威資料是否可用另看
 *   存檔的資料狀態。
 * - [STOPPING]：收到這個存檔的第一個停止通知（stopping 或 stopped）起。
 * - [CLEANED]：清理開始起。
 *
 * 每個階段收到哪些入口見 [admits]。
 */
@MahjongCraftInternalApi
enum class WorldAdmission {
    /** 初始階段，尚未就緒。 */
    EARLY,

    /** 入口可用。 */
    READY,

    /** 已收到停止通知。 */
    STOPPING,

    /** 已開始清理。 */
    CLEANED,
    ;

    /**
     * 判斷這個階段是否收到某種入口。
     *
     * @param kind 入口的種類。
     * @return 收到時為 `true`。
     */
    fun admits(kind: WorldEntryKind): Boolean = when (this) {
        EARLY -> kind == WorldEntryKind.COLLECT
        READY -> true
        STOPPING -> kind == WorldEntryKind.CLEANUP
        CLEANED -> false
    }
}
