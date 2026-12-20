package com.doublemoon1119.mahjongcraft.flow.server.game.policy

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInPlayerComponents
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.WinnerHandAudience
import kotlin.uuid.Uuid

/**
 * 本局已和牌、手牌對所有讀取者公開的玩家。本局在胡牌後繼續時，規則可以讓贏家的手牌只給自己看
 * （[WinnerHandAudience.OWNER]），這些贏家不列入。
 *
 * @param continuationPending 和牌已成立、規則還沒決定本局是否繼續。這段期間還沒記下擺法的贏家不列入，
 *   等規則決定後才依公開範圍公開。
 * @return 手牌公開的贏家識別碼。
 */
internal fun TableState.winnerPlayerIds(continuationPending: Boolean = false): Set<Uuid> = players.filter { player ->
    val winnerHand = player.components[BuiltInPlayerComponents.WINNER_HAND]
    player.actionHistory.any { it is GameAction.Tsumo || it is GameAction.Ron } &&
        winnerHand?.audience != WinnerHandAudience.OWNER &&
        (winnerHand != null || !continuationPending)
}.mapTo(linkedSetOf()) { it.id }

/**
 * 和牌已成立、規則還沒決定本局是否繼續。
 *
 * @return 等待本局結束判定時為 true。
 */
internal fun Game.winContinuationPending(): Boolean = pendingTransition is PendingGameTransition.ConcludeRound
