package com.doublemoon1119.mahjongcraft.ai.api.extension.v0

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.table.TableStateSnapshot
import kotlin.uuid.Uuid

/**
 * 供 [MahjongAiStrategy] 做決策所需的完整情境。
 *
 * @property snapshot 由呼叫端依 [selfId] 的可見範圍建立、並套用規則狀態投影的桌況快照。
 *           包含自己的手牌與規則允許公開的資訊，不包含他人隱藏牌面或私人規則狀態。
 *           呼叫端不可直接使用尚未套用規則狀態投影的低階快照。
 * @property selfId 這位 AI 玩家自己的 Uuid。明確傳入，不從 [snapshot] 裡哪位玩家的手牌可見來推斷。
 * @property phase 目前所處的決策情境，見 [AiDecisionPhase]。
 * @property legalActions 目前情境下的合法動作清單，由呼叫端依規則算好後提供，AI 不重新實作規則判斷。捨牌本身不在
 *           清單裡：依 `LegalActionValidator` 的約定，捨牌是自己回合永遠可用的預設動作。
 * @property discardableTileIds 規則允許本次一般捨牌打出的牌。`null` 表示規則未限制。
 * @property reactionId 目前反應視窗的識別碼。[AiDecisionPhase.RespondingToDiscard] 與
 *           [AiDecisionPhase.RespondingToRobbing] 階段必須提供，其他階段為 null。
 * @property discardReactionCommands 由呼叫端依同一份權威桌況與規則 policy 建立的完整、可執行捨牌反應命令。
 *           命令只包含公開決策所需的動作、視窗識別碼與實體牌 ID，不暴露效果物件或私人規則狀態。空清單表示呼叫端未提供具體候選。
 */
data class AiDecisionContext(
    val snapshot: TableStateSnapshot,
    val selfId: Uuid,
    val phase: AiDecisionPhase,
    val legalActions: List<GameAction>,
    val discardableTileIds: Set<Uuid>? = null,
    val reactionId: Uuid? = null,
    val discardReactionCommands: List<GameCommand.RespondToDiscard> = emptyList(),
) {
    init {
        val isReaction = phase == AiDecisionPhase.RespondingToDiscard || phase == AiDecisionPhase.RespondingToRobbing
        require(isReaction == (reactionId != null)) {
            if (isReaction) "A reaction decision needs the reaction window ID" else "Only a reaction decision has a reaction window ID"
        }
    }
}
