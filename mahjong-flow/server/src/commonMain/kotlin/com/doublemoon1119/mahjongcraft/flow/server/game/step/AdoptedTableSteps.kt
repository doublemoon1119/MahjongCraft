package com.doublemoon1119.mahjongcraft.flow.server.game.step

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.TableStep
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import kotlin.uuid.Uuid

/**
 * 建立結果成功時發布桌面步驟的動作，交給寫入的 `afterReleased`（另交給 `afterUnchanged` 時，沒有改變狀態也發布）。
 *
 * - 結果失敗、對局不存在或沒有步驟時不發布。
 * - 場次與開局世代取自寫入後的對局，步驟在交易鎖釋放後才建立。
 *
 * @param R 成功結果的型別。
 * @param gameId 對局場地。
 * @param steps 由成功結果建立要發布的步驟。
 * @return 寫入的提交後參數。
 */
internal fun <R> GamePresentationPublisher.publishAdoptedSteps(
    gameId: Uuid,
    steps: (R) -> List<TableStep>,
): (Game?, Outcome<R, GameError>) -> (() -> Unit)? = { game, outcome ->
    val value = (outcome as? Outcome.Success)?.value
    if (game == null || value == null) {
        null
    } else {
        {
            val adopted = steps(value)
            if (adopted.isNotEmpty()) publishTableSteps(gameId = gameId, matchId = game.matchId, openingGeneration = game.openingGeneration, steps = adopted)
        }
    }
}
