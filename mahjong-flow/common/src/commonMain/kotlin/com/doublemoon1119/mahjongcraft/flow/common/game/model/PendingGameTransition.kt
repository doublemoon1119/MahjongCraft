package com.doublemoon1119.mahjongcraft.flow.common.game.model

/**
 * 本局收尾中尚待完成的權威遊戲流程。可以在相關呈現開始前就已排定，例如 [SettleExhaustiveDraw] 與 [BeginRoundEndDecision]。
 *
 * 使用 sealed interface 讓後續需要攜帶流程參數時可新增 `data class` 分支。呈現用的役種、
 * 贏家或展示理由不屬於權威流程參數，不應放在這裡。
 *
 * 待完成流程以「所在的局（場地 [Game.id]、[Game.matchId]、`TableState.roundSerial`、[Game.openingGeneration]）加上種類」識別，
 * 不另帶序號。接手的工作只在沒有開著的規則選擇時處理，並在寫入交易內重新確認；已掛著待完成流程時，只有排定它的同一筆
 * 寫入能從沒有選擇的狀態開啟新的規則選擇流程；已開著的流程仍可推進到下一步。成立的前提是：同一局內同一種類在沒有開著的規則選擇時被清除或取代後，不會再次掛上。
 *
 * - [SettleExhaustiveDraw] 在牌山摸完或開發指令提前結束本局時掛上，結算前需要規則選擇時與開啟選擇同一筆寫入；在一般
 *   流局結算的同一筆寫入中換成 [BeginRoundEndDecision]。結算前的選擇讓本局以其他方式結束時，在關閉選擇的同一筆寫入中
 *   移除。之後本局繼續（例如和牌後其他玩家續打）並再次摸完時可再次掛上。移除前選擇一直開著，沒有工作會接手前一次登記。
 * - [BeginRoundEndDecision] 在開啟本局結算後的規則選擇時換成 [AdvanceRound]，規則不需要選擇時也一樣。
 * - [AdvanceRound] 完成即進入下一局，或改掛 [ReturnToRoom]。
 * - [ReturnToRoom] 完成即移除對局。
 *
 * 任何寫入路徑（新的種類，或既有種類的新登記方式）讓同一種類在同一局內、沒有開著的規則選擇時被清除後再次掛上，須同時為它
 * 加上持久化的序號。
 */
sealed interface PendingGameTransition {
    /** 本局已結算，待呈現結束後進入下一局或判定終局。 */
    data object AdvanceRound : PendingGameTransition

    /** 本局待以一般流局結算結束：牌山已摸完，或開發指令提前結束本局。結算前的規則選擇開著時，等選擇完成後才結算。 */
    data object SettleExhaustiveDraw : PendingGameTransition

    /** 本局已結算，待開啟本局結算後的規則選擇並排定換局。結算呈現通常在這之前發布；恢復時不重新呈現。 */
    data object BeginRoundEndDecision : PendingGameTransition

    /** 整場對局已結束，待呈現結束後返回房間的持久化意圖。 */
    data object ReturnToRoom : PendingGameTransition
}
