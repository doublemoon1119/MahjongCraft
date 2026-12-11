package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue

/** [TablePresentationQueue.submitDetailed] 的結果。 */
enum class PresentationSubmission {
    /** 項目已被接受，之後恰好結算一次。 */
    ACCEPTED,

    /** 沒有開放的 session，或 session 已關閉或截止；準備函式沒有執行。 */
    CLOSED,

    /** 佇列開放，但準備函式回傳 null，或準備、提交丟出一般例外；登記的撤銷已執行。 */
    REJECTED,
}
