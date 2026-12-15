package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history

/** 單場牌譜的保存狀態，由權威記錄狀態與儲存端證據判定。 */
internal enum class HistoryArchiveStatus {
    /** 已存有完整牌譜。 */
    SAVED,

    /** 對局仍在進行，或事件尚未寫完。 */
    PENDING,

    /** 依記錄政策不保存，例如有 AI 參與或沒有開局。 */
    EXCLUDED,

    /** 伺服器關閉了牌譜記錄或查詢。 */
    DISABLED,

    /** 記錄中斷或事件有缺口，牌譜無法完整保存。 */
    FAILED,

    /** 找不到牌譜，例如已被清理。 */
    MISSING,

    /** 查詢者無權查看這一場。 */
    DENIED,
}
