package com.doublemoon1119.mahjongcraft.flow.common.game.model

import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase

/**
 * 本局收尾中尚待完成的權威遊戲流程。可以在相關呈現開始前就已排定，例如 [SettleExhaustiveDraw] 與 [BeginRoundEndDecision]。
 *
 * 呈現用的役種、贏家或展示理由不屬於權威流程參數，不應放在這裡。
 *
 * 待完成流程以「所在的局（場地 [Game.id]、[Game.matchId]、`TableState.roundSerial`、[Game.openingGeneration]）加上種類」識別。
 * 同一局內可能多次掛上的種類另帶實例編號：
 *
 * - 實例編號取掛上它的那一筆寫入提交後的 [Game.decisionRevision]，也就是前值的 [Game.nextDecisionRevision]。
 * - 同一場對局內修訂只增不減，所以同一局的兩次登記實例編號不同，接手的工作可以分辨自己要處理的是哪一次。
 *
 * 接手的工作只在沒有開著的規則選擇時處理，並在寫入交易內重新確認。已掛著待完成流程時，只有排定它的同一筆寫入能從沒有選擇的
 * 狀態開啟新的規則選擇流程；已開著的流程仍可推進到下一步。不帶實例編號的種類成立的前提是：同一局內同一種類在沒有開著的
 * 規則選擇時被清除或取代後，不會再次掛上。
 *
 * - [ResolveExhaustedWall] 在摸牌時發現牌山已摸完的命令寫入中掛上。判定反應後的特殊結果成立時換成 [BeginRoundEndDecision]；
 *   不成立時換成 [SettleExhaustiveDraw]。掛著時只接受不改變決策依據的寫入（例如計時與立牌排列），以及上述兩種接手的寫入、
 *   移除對局與換局的寫入。
 * - [SettleExhaustiveDraw] 在牌山摸完、判定反應後的特殊結果不成立時掛上，結算前需要規則選擇時與開啟選擇同一筆寫入；在一般
 *   流局結算的同一筆寫入中換成 [BeginRoundEndDecision]。結算前的選擇讓本局以其他方式結束時，在關閉選擇的同一筆寫入中
 *   移除。之後本局繼續（例如和牌後其他玩家續打）並再次摸完時可再次掛上。移除前選擇一直開著，沒有工作會接手前一次登記。
 * - [ConcludeRound] 在本局由某一筆寫入結束、尚未寫入結算摘要時掛上。補上摘要時換成 [BeginRoundEndDecision]；判定和牌後
 *   本局繼續時換成 [AwaitContinuationPresentation]。
 * - [AwaitContinuationPresentation] 沒有要移動的和牌張時，在續打的和牌呈現排入後移除；沒有工作接續時由恢復流程直接移除。
 *   有要移動的和牌張時，由恢復流程等呈現結束後，在移牌的同一筆寫入移除。
 * - [BeginRoundEndDecision] 在開啟本局結算後的規則選擇時換成 [AdvanceRound]，規則不需要選擇時也一樣。
 * - [AdvanceRound] 完成即進入下一局，或改掛 [ReturnToRoom]。
 * - [ReturnToRoom] 完成即移除對局。
 *
 * 任何寫入路徑（新的種類，或既有種類的新登記方式）讓不帶實例編號的種類在同一局內、沒有開著的規則選擇時被清除後再次掛上，
 * 須同時讓它帶上實例編號。
 */
sealed interface PendingGameTransition {
    /**
     * 同一局內可能多次掛上、帶實例編號的種類。
     *
     * @property instance 實例編號，見 [PendingGameTransition]。必須大於 `0`。
     */
    sealed interface Instanced : PendingGameTransition {
        val instance: Long
    }

    /**
     * 摸牌時發現牌山已摸完，本局尚待判定反應後的特殊結果，或排定一般流局結算。
     *
     * 成立時本局進行中、場次未結束、沒有本局的結算摘要，也沒有開著的規則選擇。
     *
     * @property instance 實例編號，見 [PendingGameTransition]。必須大於 `0`。
     */
    data class ResolveExhaustedWall(override val instance: Long) : Instanced {
        init {
            require(instance > 0L) { "Pending transition instance must be positive" }
        }
    }

    /** 本局已結算，待呈現結束後進入下一局或判定終局。 */
    data object AdvanceRound : PendingGameTransition

    /** 本局待以一般流局結算結束：牌山已摸完。結算前的規則選擇開著時，等選擇完成後才結算。 */
    data object SettleExhaustiveDraw : PendingGameTransition

    /**
     * 本局已由一筆寫入結束，尚待寫入結算摘要；和牌時另待判定本局要不要繼續。
     *
     * 成立時桌況處於 [TurnPhase.RoundOver]、沒有本局的結算摘要，也沒有開著的規則選擇。
     *
     * @property instance 實例編號，見 [PendingGameTransition]。必須大於 `0`。
     * @property previousTableState 結束本局的那一筆寫入之前的桌況，與目前桌況同桌同局。隨權威狀態保存，提供給和牌後的
     *   續局判定；不放進觀看者快照、公開事件或歷史。
     * @property winBasis 本局以和牌結束時的和牌依據。以流局結束時為 null。
     */
    data class ConcludeRound(
        override val instance: Long,
        val previousTableState: TableState,
        val winBasis: ConcludedWinBasis?,
    ) : Instanced {
        init {
            require(instance > 0L) { "Pending transition instance must be positive" }
        }
    }

    /**
     * 本局已結算，待開啟本局結算後的規則選擇並排定換局。結算呈現通常在這之前發布；恢復時不重新呈現。
     *
     * 成立時已有本局的結算摘要，也沒有開著的規則選擇。
     *
     * @property instance 實例編號，見 [PendingGameTransition]。必須大於 `0`。
     */
    data class BeginRoundEndDecision(override val instance: Long) : Instanced {
        init {
            require(instance > 0L) { "Pending transition instance must be positive" }
        }
    }

    /**
     * 和牌後本局繼續，待前一次和牌的呈現排入後才讓續打開始。[wonTile] 有值時，改為等呈現結束、把牌移到贏家面前後才開始。
     *
     * 等待期間不接受任何玩家命令，也不收斂或代為提交續打的規則選擇；決策沒有作答權，也不計時。
     *
     * 成立時本局進行中、沒有本局的結算摘要，開著的規則選擇只能是 [RuleDecisionTiming.WIN_CONTINUES]。
     *
     * @property instance 實例編號，見 [PendingGameTransition]。必須大於 `0`。
     * @property wonTile 呈現結束後要移到贏家面前的和牌張。牌留在原處時為 null。
     */
    data class AwaitContinuationPresentation(override val instance: Long, val wonTile: WonTileMove? = null) : Instanced {
        init {
            require(instance > 0L) { "Pending transition instance must be positive" }
        }
    }

    /** 整場對局已結束，待呈現結束後返回房間的持久化意圖。 */
    data object ReturnToRoom : PendingGameTransition
}
