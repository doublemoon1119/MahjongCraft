package com.doublemoon1119.mahjongcraft.flow.server.state.result

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import kotlin.uuid.Uuid

/**
 * 接收終局事實登記的一方，見 [AuthoritativeStateStore.setMatchResultFactSink]。
 *
 * 設定了接收者時，store 在終局寫入採用時把事實登記到收件匣，接收者之後以 [AuthoritativeStateStore.pendingMatchResultFacts]
 * 取用並以 [AuthoritativeStateStore.acknowledgeMatchResult] 確認。
 */
interface MatchResultFactSink {
    /** 不擷取也不接收喚醒的接收者。設定它時 store 不再登記新的事實；已登記的事實仍可取用與確認。 */
    companion object {
        /** 停用終局事實收件匣的共用接收者。 */
        val NONE: MatchResultFactSink = object : MatchResultFactSink {
            override fun capture(venueId: Uuid, game: Game): Any? = null

            override fun available() = Unit
        }
    }

    /**
     * 在新狀態採用之前擷取這筆事實需要的資料，例如對局目前的呈現來源。
     *
     * 在 store 交易鎖內同步執行，可能不在主執行緒。須快、不可掛起、不得重入 store。丟錯時事實照常登記，
     * [MatchResultFact.attachment] 為 null；可以隔離的失敗回報，其他依提交後通知的規則延後丟出。
     *
     * @param venueId 對局所在的場地。
     * @param game 已結束、即將採用的對局。
     * @return 隨事實保存的資料。
     */
    fun capture(venueId: Uuid, game: Game): Any?

    /**
     * 喚醒提示：有新的事實可以取用。交易鎖釋放後呼叫，不受呼叫端取消影響；交易沒有登記事實時不呼叫。
     *
     * 丟錯時可以隔離的失敗回報，其他依提交後通知的規則延後丟出。事實不依賴這個提示，取用端仍應定期取用。
     *
     * 鎖釋放後其他寫入者可能已經提交，所以這個呼叫可能與另一次喚醒或 [capture] 同時發生，喚醒的順序也不一定是登記的順序；
     * 實作須執行緒安全，處理順序以收件匣為準。
     */
    fun available()
}
