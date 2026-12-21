package com.doublemoon1119.mahjongcraft.storage.history.sqlite

/** 歷史儲存記錄的等級，由最詳細到最嚴重。 */
enum class HistoryLogLevel {
    /** 每一段執行的 SQL。 */
    TRACE,

    /** 開發時使用的細節。 */
    DEBUG,

    /** 一般運作的事件。 */
    INFO,

    /** 有資料無法使用，但其他部分照常運作。 */
    WARN,

    /** 記錄或封存失敗。 */
    ERROR,
}
