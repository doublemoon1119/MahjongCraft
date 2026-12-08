package com.doublemoon1119.mahjongcraft.flow.server.state

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import kotlin.uuid.Uuid

/**
 * 依同一場地前一個已提交的對局，為即將提交的 [candidate] 指定 [Game.decisionRevision]，並檢查 [Game.openingGeneration]。
 *
 * - 新的一場（沒有前一個對局，或前一個對局屬於另一場）：開局世代必須為 `0`，決策修訂設為 `0`。
 * - 同一場：開局世代只能沿用前值或正好加一；決策依據改變時決策修訂為前值加一，否則沿用前值。
 * - [candidate] 原本帶的決策修訂一律忽略。
 *
 * @param previous 同一場地目前已提交的對局。沒有時為 null。
 * @param candidate 即將提交的對局。
 * @return 帶有指定決策修訂的對局。與 [candidate] 的決策修訂相同時回傳 [candidate] 本身。
 * @throws IllegalStateException 開局世代不符上述規則，或決策修訂需要加一卻已是 [Long] 的最大值時。
 */
internal fun assignGameIdentity(previous: Game?, candidate: Game): Game {
    val revision = if (previous == null || previous.matchId != candidate.matchId) {
        check(candidate.openingGeneration == 0L) { "A new match must start at opening generation 0" }
        0L
    } else {
        check(
            candidate.openingGeneration == previous.openingGeneration ||
                (previous.openingGeneration < Long.MAX_VALUE && candidate.openingGeneration == previous.openingGeneration + 1L),
        ) { "Opening generation must stay the same or increase by one within a match" }
        if (previous.hasSameDecisionBasis(candidate)) {
            previous.decisionRevision
        } else {
            previous.nextDecisionRevision()
        }
    }
    return if (candidate.decisionRevision == revision) candidate else candidate.copy(decisionRevision = revision)
}

/**
 * 判斷同一場對局的兩個狀態是否有相同的決策依據，欄位見 [Game.decisionRevision]。
 *
 * @param other 要比較的對局狀態。
 * @return 決策依據都相同時為 true。
 */
internal fun Game.hasSameDecisionBasis(other: Game): Boolean = openingGeneration == other.openingGeneration &&
    pendingRuleDecision == other.pendingRuleDecision &&
    pendingTransition == other.pendingTransition &&
    isMatchOver == other.isMatchOver &&
    forcedAutoPlayPlayerIds == other.forcedAutoPlayPlayerIds &&
    aiPlayerStrategyKeys == other.aiPlayerStrategyKeys &&
    roundCompletion == other.roundCompletion &&
    ruleDecisionWin == other.ruleDecisionWin &&
    tableState.hasSameDecisionContent(other.tableState)

/**
 * 判斷兩個桌況除了各玩家立牌的排列順序以外是否相同。剛摸的牌、副露與其他桌況照常比較。
 *
 * @param other 要比較的桌況。
 * @return 相同時為 true。
 */
private fun TableState.hasSameDecisionContent(other: TableState): Boolean = this === other || this == other || withCanonicalHandOrder() == other.withCanonicalHandOrder()

/**
 * 把各玩家立牌依牌張識別碼排列，只用於比較。
 *
 * @return 立牌排列固定的桌況。
 */
private fun TableState.withCanonicalHandOrder(): TableState = copy(
    players = players.map { player ->
        player.copy(hand = player.hand.copy(tiles = player.hand.tiles.sortedBy { it.id.toString() }))
    },
)

/**
 * 為 [next] 中的每個對局指定身分，見 [assignGameIdentity]。
 *
 * @param previous 目前已提交的狀態。
 * @param next 即將提交的候選狀態。
 * @return 對局身分已指定的狀態。沒有任何對局需要改動時回傳 [next] 本身。
 * @throws IllegalStateException 任一對局的身分不符規則時。
 */
internal fun assignGameIdentities(previous: AuthoritativeStateSnapshot, next: AuthoritativeStateSnapshot): AuthoritativeStateSnapshot {
    val games = next.games.mapValues { (id, game) -> assignGameIdentity(previous.games[id], game) }
    return if (games.all { (id, game) -> game === next.games[id] }) next else next.copy(games = games)
}

/**
 * 檢查 [next] 新出現的場次都沒有在這一代用過。
 *
 * 場地的對局從無到有，或換成另一個場次時，該場次算新出現。新出現的場次不能是：
 * - [retiredMatchIds] 內，這一代已離開權威狀態的場次。
 * - [previous] 中任何場地目前的場次，包括同一筆交易中被移除或換掉的場地。
 *
 * 同一份快照內不同場地不能共用場次，由 [AuthoritativeStateSnapshot] 自己檢查。
 *
 * @param previous 目前已提交的狀態。
 * @param next 即將提交的候選狀態。
 * @param retiredMatchIds 這一代已離開權威狀態的場次。
 * @throws IllegalStateException 有新出現的場次重用了上述場次。
 */
internal fun checkMatchArrivals(previous: AuthoritativeStateSnapshot, next: AuthoritativeStateSnapshot, retiredMatchIds: Set<Uuid>) {
    val previousMatchIds = previous.games.values.mapTo(mutableSetOf()) { it.matchId }
    next.games.forEach { (venueId, game) ->
        if (previous.games[venueId]?.matchId == game.matchId) return@forEach
        check(game.matchId !in retiredMatchIds && game.matchId !in previousMatchIds) { "Match ${game.matchId} was already used in this load generation" }
    }
}

/**
 * 找出從 [previous] 到 [next] 離開權威狀態的場次：場地的對局被移除，或換成另一個場次。
 *
 * @param previous 原本已提交的狀態。
 * @param next 新採用的狀態。
 * @return 離開的場次。
 */
internal fun departedMatchIds(previous: AuthoritativeStateSnapshot, next: AuthoritativeStateSnapshot): Set<Uuid> = previous.games.values.filterTo(mutableSetOf()) { old -> next.games[old.id]?.matchId != old.matchId }.mapTo(mutableSetOf()) { it.matchId }
