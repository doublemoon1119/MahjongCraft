package com.doublemoon1119.mahjongcraft.flow.server.game.presentation

import com.doublemoon1119.mahjongcraft.flow.common.concurrent.internal.concurrentMutableMap
import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.SettledWinPresentation
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionCredential
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.currentRoundConclusionClaimScope
import kotlin.uuid.Uuid

/**
 * 一次胡牌結算完成後，把已建構好的呈現內容從胡牌 use case 交給接續本局收尾的流程的暫存交接點。
 *
 * 為什麼需要交接點：
 *
 * - 胡牌 use case（`DeclareTsumoUseCase`／`RespondToDiscardUseCase`／`RespondToRobbingUseCase`）擁有建構
 *   [SettledWinPresentation] 所需的全部素材：算役結果、規則模組與各種 resolver registry。
 * - 但它執行的當下還不知道本局會不會就此結束，要等接續本局收尾的流程詢問過規則才知道。
 * - use case 也不能直接回傳這份內容。`GameActionRouter` 對所有指令（含第三方擴充指令）統一回傳
 *   `Outcome<Unit, GameError>`，改它就得改動每一種指令的回傳型別，連摸牌、捨牌都得認識胡牌演出型別。
 *
 * 以結束本局那筆寫入的 [RoundConclusionCredential] 為鍵：
 *
 * - 只暫存給目前協程情境中、仍登記著這份憑據的範圍。沒有範圍（例如直接呼叫或恢復流程）或範圍已結束時不暫存。
 * - 範圍結束時丟棄沒有被取走的內容，取用與丟棄都只動同一份憑據的內容。
 *
 * 刻意**不持久化**：伺服器重啟後沒有任何路徑會消費殘留值，恢復流程不重播胡牌呈現。跨重啟的呈現狀態由平台自行保存。
 */
class WinPresentationHandoff {
    /** 以憑據索引、等待接續流程取走的胡牌呈現資料。 */
    private val presentations = concurrentMutableMap<RoundConclusionCredential, SettledWinPresentation>()

    /**
     * 暫存 [credential] 這次胡牌的呈現內容。
     *
     * @param credential 結束本局那筆寫入的憑據。
     * @param presentation 已建構的胡牌呈現資料。
     * @return 是否暫存。目前情境沒有仍登記著 [credential] 的範圍時為 false。
     */
    suspend fun stage(credential: RoundConclusionCredential, presentation: SettledWinPresentation): Boolean {
        val scope = currentRoundConclusionClaimScope(credential.venueId)?.takeIf { it.holds(credential) } ?: return false
        presentations[credential] = presentation
        return scope.lifetime.onClose(this to credential) { presentations.remove(credential) }
    }

    /**
     * 取出並清除 [credential] 暫存的呈現內容。
     *
     * @param credential 結束本局那筆寫入的憑據。
     * @return 這次胡牌的呈現內容。沒有暫存內容時為 null。
     */
    fun take(credential: RoundConclusionCredential): SettledWinPresentation? = presentations.remove(credential)

    /**
     * [venueId] 是否還有尚未取走的暫存內容。
     *
     * @param venueId 場地。
     * @return 有時為 true。
     */
    internal fun hasStaged(venueId: Uuid): Boolean = presentations.keys.any { it.venueId == venueId }

    /**
     * 丟棄 [venueId] 上 [matchId] 這一場尚未取走的暫存內容，例如場次中止時。同一場地之後的場次不受影響。
     *
     * @param venueId 場地。
     * @param matchId 場次。
     */
    fun discard(venueId: Uuid, matchId: Uuid) {
        presentations.keys.filter { it.venueId == venueId && it.matchId == matchId }.forEach(presentations::remove)
    }
}
