package com.doublemoon1119.mahjongcraft.flow.common.game.model

/**
 * 呈現結束後尚待完成的權威遊戲流程。
 *
 * 使用 sealed interface 讓後續需要攜帶流程參數時可新增 `data class` 分支。呈現用的役種、
 * 贏家或展示理由不屬於權威流程參數，不應放在這裡。
 *
 * 待完成流程以「所在的局（[Game.matchId]、`TableState.roundSerial`、[Game.openingGeneration]）加上種類」識別，
 * 不另帶序號。成立的前提是同一局內同一種類清除或被取代後不會再次掛上：
 *
 * - [AdvanceRound] 完成即進入下一局，或改掛 [ReturnToRoom]。
 * - [SettleExhaustiveDraw] 在一般流局結算時清除，之後接 [AdvanceRound]。
 * - [ReturnToRoom] 完成即移除對局。
 *
 * 任何寫入路徑（新的種類，或既有種類的新登記方式）讓同一種類在同一局內再次掛上時，須同時為它加上持久化的序號。
 */
sealed interface PendingGameTransition {
    /** 本局已結算，待呈現結束後進入下一局或判定終局。 */
    data object AdvanceRound : PendingGameTransition

    /** 本局待以一般流局結算結束，例如牌山已摸完且結算前的規則選擇已完成時。 */
    data object SettleExhaustiveDraw : PendingGameTransition

    /** 整場對局已結束，待呈現結束後返回房間的持久化意圖。 */
    data object ReturnToRoom : PendingGameTransition
}
