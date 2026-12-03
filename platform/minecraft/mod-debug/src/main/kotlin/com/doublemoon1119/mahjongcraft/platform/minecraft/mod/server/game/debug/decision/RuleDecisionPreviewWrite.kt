package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.decision

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionStep
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import kotlin.uuid.Uuid

/**
 * 開發用規則選擇預覽的寫入結果。
 *
 * @property reply 回覆給指令發起者的訊息。
 */
internal sealed interface RuleDecisionPreviewWrite {
    val reply: String

    /**
     * 開啟了預覽。
     *
     * @property windowId 預覽視窗的身分，取消時只關閉這個視窗。
     * @property order 在開啟預覽的寫入交易內取得的開啟順序。
     */
    data class Opened(val windowId: Uuid, val order: Long) : RuleDecisionPreviewWrite {
        override val reply: String get() = "started"
    }

    /** 關閉了預覽。 */
    data object Closed : RuleDecisionPreviewWrite {
        override val reply: String get() = "cancelled"
    }

    /** 牌桌沒有對局。 */
    data object GameNotFound : RuleDecisionPreviewWrite {
        override val reply: String get() = "failed: game not found"
    }

    /** 已有規則選擇開著，預覽不取代它。 */
    data object DecisionOpen : RuleDecisionPreviewWrite {
        override val reply: String get() = "failed: a rule decision is already open"
    }

    /** 本局已排定收尾的流程，預覽不插進去。 */
    data object TransitionPending : RuleDecisionPreviewWrite {
        override val reply: String get() = "failed: a transition is pending"
    }

    /** 開著的不是這次開啟的預覽，或沒有開著的選擇，不關閉。 */
    data object NotAPreview : RuleDecisionPreviewWrite {
        override val reply: String get() = "failed: no rule decision preview is open"
    }
}

/**
 * 在 [tableId] 的對局開啟開發用的規則選擇預覽，請 [playerId] 輸入。
 *
 * - 已有規則選擇開著，或已掛著待完成流程時不開啟：預覽不取代正式選擇，也不插進本局收尾。
 * - 檢查與寫入在同一次權威寫入內完成。
 *
 * @param tableId 牌桌識別碼。
 * @param gameRepository 讀取對局並寫入預覽。
 * @param playerId 要輸入的玩家。
 * @param stepId 預覽步驟的 ID。
 * @param inputFor 依讀到的對局建立玩家的輸入規格。
 * @param nextOpeningOrder 在開啟預覽的寫入交易內取得開啟順序。
 * @return 寫入結果。開啟時帶著預覽視窗的身分與開啟順序。
 */
internal suspend fun openRuleDecisionPreview(
    tableId: Uuid,
    gameRepository: GameRepository,
    playerId: Uuid,
    stepId: String,
    inputFor: (Game) -> RuleDecisionInputSpec,
    nextOpeningOrder: () -> Long,
): RuleDecisionPreviewWrite = gameRepository.updateGame(tableId) { game ->
    when {
        game == null -> null to RuleDecisionPreviewWrite.GameNotFound
        game.pendingRuleDecision != null -> game to RuleDecisionPreviewWrite.DecisionOpen
        game.pendingTransition != null -> game to RuleDecisionPreviewWrite.TransitionPending
        else -> {
            val preview = PendingRuleDecision.open(
                step = RuleDecisionStep(stepId = stepId, stepIndex = 0, inputSpecsByPlayerId = mapOf(playerId to inputFor(game))),
                timing = RuleDecisionTiming.ROUND_START,
            )
            game.copy(pendingRuleDecision = preview) to RuleDecisionPreviewWrite.Opened(preview.id, nextOpeningOrder())
        }
    }
}

/**
 * 關閉 [tableId] 的對局中由 [openRuleDecisionPreview] 開啟的預覽。
 *
 * - 只關閉身分為 [previewWindowId] 的視窗；其他選擇（包括步驟 ID 相同的正式選擇）維持開著。
 * - 檢查與寫入在同一次權威寫入內完成。
 *
 * @param tableId 牌桌識別碼。
 * @param gameRepository 讀取對局並寫入關閉。
 * @param previewWindowId 記錄中的預覽視窗身分。目前沒有記錄中的預覽身分時為 null。
 * @return 寫入結果。
 */
internal suspend fun closeRuleDecisionPreview(
    tableId: Uuid,
    gameRepository: GameRepository,
    previewWindowId: Uuid?,
): RuleDecisionPreviewWrite = gameRepository.updateGame(tableId) { game ->
    when {
        game == null -> null to RuleDecisionPreviewWrite.GameNotFound
        previewWindowId == null || game.pendingRuleDecision?.id != previewWindowId -> game to RuleDecisionPreviewWrite.NotAPreview
        else -> game.copy(pendingRuleDecision = null) to RuleDecisionPreviewWrite.Closed
    }
}
