package com.doublemoon1119.mahjongcraft.flow.server.state

/** 權威交易提交後依序呼叫的通知。 */
enum class CommitCallback {
    /** 告訴這次交易的呼叫端哪些場地的對局改變了。 */
    RECEIPT,

    /** 交易自己附帶、在新狀態採用後執行的動作。 */
    AFTER_ADOPTED,

    /** 通知平台有尚未保存的變更。 */
    DIRTY_LISTENER,

    /** 把交易的事實交給已提交事實的接收者。 */
    COMMITTED_FACTS,

    /** 交易鎖釋放後通知已提交事實的接收者。 */
    RELEASED,
}
