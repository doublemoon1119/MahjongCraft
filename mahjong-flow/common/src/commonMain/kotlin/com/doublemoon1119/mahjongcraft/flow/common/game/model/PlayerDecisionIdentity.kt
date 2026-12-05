package com.doublemoon1119.mahjongcraft.flow.common.game.model

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import kotlin.uuid.Uuid

/**
 * 對局正在等一位玩家做的那一個決策。同一個決策期間不變；決策換掉、換局或換場之後不同。
 *
 * - 自己回合以對局的決策修訂（[Game.decisionRevision]）區分。改變決策依據的寫入都會推進修訂，例如桌況、規則選擇、待完成流程、
 *   強制自動操作名單或 AI 策略的改變；只有計時或立牌排列順序改變時不推進。
 * - 回應他家打牌或搶和時，以那一次回應機會區分。其他玩家先回應不改變；這位玩家已回應之後就不再是他的決策。
 * - 規則選擇以選擇視窗區分。其他參與者先提交不改變；同一個規則的下一步是新的視窗。
 *
 * @property matchId 場次。
 * @property roundSerial 局序。
 * @property openingGeneration 開局世代。
 * @property phase 決策種類。
 * @property occasionId 回應機會或規則選擇視窗的識別碼。自己回合為 null。
 * @property ownTurnRevision 自己回合時的決策修訂。其他決策為 null。
 */
data class PlayerDecisionIdentity(
    val matchId: Uuid,
    val roundSerial: Int,
    val openingGeneration: Long,
    val phase: PlayerDecisionPhase,
    val occasionId: Uuid?,
    val ownTurnRevision: Long?,
)
