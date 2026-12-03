package com.doublemoon1119.mahjongcraft.flow.server.game.orchestration

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome

/**
 * 命令因牌山摸完而失敗後，[RoundConclusionFollowUp.afterWallExhausted] 的處理結果。
 */
internal sealed interface WallExhaustedFollowUp {
    /**
     * 已依回報的局面處理：發布規則專屬結果、排定一般流局結算，或開啟結算前的規則選擇。命令保留牌山摸完的回饋。
     */
    data object Handled : WallExhaustedFollowUp

    /**
     * 對局已不是回報時的局面，或本局結算後的換局已不適用，這次回報不再往下處理；另一個工作已接手或局面已改變。
     * 這之前已提交的寫入與已發布的呈現保留。
     */
    data object Stale : WallExhaustedFollowUp

    /**
     * 規則違反契約而中止這一場。
     *
     * @property error 取代命令回饋的中止錯誤。
     */
    data class Aborted(val error: Outcome.Error<GameError>) : WallExhaustedFollowUp
}
