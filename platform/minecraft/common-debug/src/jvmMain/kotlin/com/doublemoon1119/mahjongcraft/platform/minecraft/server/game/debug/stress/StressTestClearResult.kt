package com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.stress

/** 刪除壓力測試資料庫的結果。 */
enum class StressTestClearResult {
    /** 已刪除。 */
    CLEARED,

    /** 檔案保留下來（關閉可能仍在進行或沒有完成），路徑記在伺服器日誌。這個資料環境不再使用。 */
    FILES_KEPT,

    /** 沒有壓力測試資料庫。 */
    NOTHING_TO_CLEAR,

    /** 壓力測試仍在執行，須先停止。 */
    RUNNING,
}
