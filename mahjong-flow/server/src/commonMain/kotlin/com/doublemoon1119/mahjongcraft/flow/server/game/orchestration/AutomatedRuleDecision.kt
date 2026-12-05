package com.doublemoon1119.mahjongcraft.flow.server.game.orchestration

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import kotlin.uuid.Uuid

/**
 * 需要由伺服器代為完成的一次規則選擇提交。
 *
 * @property playerId 提交的參與者。
 * @property command 要送出的提交命令。
 * @property clearsForcedAutoPlay 參與者是否在強制自動操作名單內。採用這次提交的那一筆寫入一併解除他的強制自動操作，之後的銜接失敗也不恢復。
 * @property basis 提交內容所依據的權威遊戲。提交只應在權威遊戲仍是這個遊戲時套用。
 */
data class AutomatedRuleDecision(
    val playerId: Uuid,
    val command: GameCommand.SubmitRuleDecision,
    val clearsForcedAutoPlay: Boolean,
    val basis: Game,
)
