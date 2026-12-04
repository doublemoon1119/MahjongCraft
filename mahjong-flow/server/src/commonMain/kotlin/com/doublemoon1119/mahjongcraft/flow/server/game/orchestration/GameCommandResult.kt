package com.doublemoon1119.mahjongcraft.flow.server.game.orchestration

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome

/**
 * 一次命令的結果。命令本身的結果、是否生效與之後的系統銜接分開記錄。
 *
 * @property outcome 命令本身的結果：
 *   - 命令被拒絕（包括牌山已摸完）時保留拒絕，之後的銜接不改變它。
 *   - 命令本身因規則違反契約而中止這一場時為 [GameError.MatchAborted]；中止依據已過期而沒有中止時為 [GameError.GameNotFound]。
 *   - 送出時讀到的那一場在命令寫入之前已被取代或移除，或對局已不在等送出者看到的決策時為 [GameError.Superseded]。
 * @property applied 命令是否有改變對局的寫入已生效。命令之後被拒絕或中止時，已生效的寫入仍保留。
 * @property followUp 之後的系統銜接。銜接中止這一場時，[outcome] 仍是命令本身的結果。
 */
data class GameCommandResult(
    val outcome: Outcome<Unit, GameError>,
    val applied: Boolean,
    val followUp: CommandFollowUp,
) {
    /** 對局是否已接受這個命令：已有生效的寫入，或命令合法成功。 */
    val accepted: Boolean get() = applied || outcome is Outcome.Success

    /** 命令是否完成了玩家的這次決策：已有生效的寫入，而且命令成功。 */
    val completed: Boolean get() = applied && outcome is Outcome.Success
}
