package com.doublemoon1119.mahjongcraft.flow.server.state

import com.doublemoon1119.mahjongcraft.flow.server.state.result.DepartedMatchListener
import com.doublemoon1119.mahjongcraft.flow.server.state.result.MatchResultFactSink

/** 權威交易提交時呼叫的通知。執行順序見 [AuthoritativeStateStore.update]。 */
enum class CommitCallback {
    /** 採用新狀態之前，替終局寫入擷取事實需要的資料，見 [MatchResultFactSink.capture]。 */
    MATCH_RESULT_CAPTURE,

    /** 採用之前準備存檔內容，或存檔發布可能趕不上最後一次存檔，見 [AuthoritativeStateSaveTarget]。 */
    SAVE_HAND_OFF,

    /** 把離開場地的場次交給 [DepartedMatchListener]。 */
    DEPARTED_MATCHES,

    /** 告訴這次交易的呼叫端哪些場地的對局改變了。 */
    RECEIPT,

    /** 交易自己附帶、在新狀態採用後執行的動作。 */
    AFTER_ADOPTED,

    /** 把交易的事實交給已提交事實的接收者。 */
    COMMITTED_FACTS,

    /** 交易鎖釋放後通知已提交事實的接收者。 */
    RELEASED,

    /** 交易自己附帶的鎖釋放後動作：在交易鎖內以採用的狀態取得動作，以及鎖釋放後執行動作，兩個階段的失敗都歸在這裡。 */
    AFTER_RELEASED,

    /** 交易鎖釋放後提示有新的終局事實，見 [MatchResultFactSink.available]。 */
    MATCH_RESULT_AVAILABLE,
}
