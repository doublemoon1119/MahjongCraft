package com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.history.fixture

import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.AiDecisionContext
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.AiDecisionPhase
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.AiStrategyServices
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.MahjongAiStrategy
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.RuleDecisionAiContext
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.defaultSubmission
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTileSnapshot
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.table.TableStateSnapshot
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.action.RiichiGameAction
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.flower.TaiwanFlowerRuleDecisionIds
import kotlin.uuid.Uuid

/**
 * 照 [HistoryFixtureScript] 做決定的 AI。
 *
 * - 腳本有寫的照做。
 * - 沒寫的時候：輪到自己就打出剛摸到的牌（規則不讓打時打出第一張可以打的牌），回應一律放過。規則問要不要以花牌和牌時放棄，其餘規則選擇使用預設的回答。
 * - 不使用任何亂數，同樣的對局一定做出同樣的決定。
 * - 腳本要求的動作此時不合法時，記下原因，改用預設的決定讓對局繼續。
 *
 * @property script 這次產生的腳本進度。
 * @property services 把立直等規則擴充動作轉成命令。
 */
class HistoryFixtureAiStrategy(
    private val script: HistoryFixtureScript,
    private val services: AiStrategyServices,
) : MahjongAiStrategy {
    override suspend fun decideGameCommand(context: AiDecisionContext): GameCommand {
        val self = context.snapshot.players.first { it.id == context.selfId }
        return when (context.phase) {
            AiDecisionPhase.OwnTurn -> ownTurn(context, self.seatWind)
            AiDecisionPhase.RespondingToDiscard -> respondToDiscard(context, self.seatWind)
            AiDecisionPhase.RespondingToRobbing -> {
                val ron = context.legalActions.firstOrNull { it is GameAction.Ron }
                if (ron != null && script.next(self.seatWind) == HistoryFixtureAction.Ron) {
                    script.consume(self.seatWind)
                    GameCommand.RespondToRobbing(ron, checkNotNull(context.reactionId))
                } else {
                    GameCommand.RespondToRobbing(GameAction.Pass, checkNotNull(context.reactionId))
                }
            }
        }
    }

    override suspend fun decideRuleDecision(context: RuleDecisionAiContext): RuleDecisionSubmission {
        val spec = context.inputSpec
        if (spec is RuleDecisionInputSpec.TileSelection) return selectTiles(context, spec)
        if (context.stepId != TaiwanFlowerRuleDecisionIds.SPECIAL_FLOWER_WIN || spec !is RuleDecisionInputSpec.SingleChoice) return context.defaultSubmission()
        val pass = checkNotNull(spec.passOptionId) { "A special flower win offers a pass option" }
        val wind = context.snapshot.players.first { it.id == context.selfId }.seatWind
        if (script.next(wind) != HistoryFixtureAction.AcceptSpecialFlowerWin) return RuleDecisionSubmission.Choice(pass)
        script.consume(wind)
        return RuleDecisionSubmission.Choice(spec.optionIds.first { it != pass })
    }

    /**
     * 回答規則的選牌：腳本有寫時選指定的牌，否則使用預設的回答。
     *
     * @param context 決策情境。
     * @param spec 可以選的牌。
     * @return 選牌的提交。
     */
    private fun selectTiles(context: RuleDecisionAiContext, spec: RuleDecisionInputSpec.TileSelection): RuleDecisionSubmission {
        val self = context.snapshot.players.first { it.id == context.selfId }
        val action = script.next(self.seatWind) as? HistoryFixtureAction.SelectTiles ?: return context.defaultSubmission()
        script.consume(self.seatWind)
        val available = handTiles(context.snapshot, context.selfId).filter { it.id in spec.eligibleTileIds }.toMutableList()
        val selected = action.tiles.mapNotNull { wanted -> available.firstOrNull { it.tile == wanted.tile }?.also(available::remove) }
        if (selected.size != action.tiles.size) {
            script.fail("${self.seatWind} cannot $action now")
            return context.defaultSubmission()
        }
        return RuleDecisionSubmission.Tiles(selected.mapTo(linkedSetOf()) { it.id })
    }

    /**
     * 輪到自己時的決定。
     *
     * @param context 決策情境。
     * @param wind 這一家的自風。
     * @return 要執行的命令。
     */
    private fun ownTurn(context: AiDecisionContext, wind: Wind): GameCommand {
        val action = script.next(wind)?.takeIf(HistoryFixtureAction::ownTurn) ?: return discardDrawn(context, wind)
        val command = when (action) {
            is HistoryFixtureAction.Discard -> handTiles(context).firstOrNull { it.tile == action.tile.tile && discardable(context, it.id) }?.let { GameCommand.Discard(it.id) }
            is HistoryFixtureAction.Riichi -> context.legalActions.filterIsInstance<GameAction.Extension>()
                .filter { it.value.id == RiichiGameAction.Riichi.id }
                .flatMap { services.extensionCommandCandidates(it.value, context) }
                .firstOrNull { candidate -> handTiles(context).any { it.id == candidate.discardTileId && it.tile == action.tile.tile } }
                ?.command
            HistoryFixtureAction.Tsumo -> GameCommand.Tsumo.takeIf { GameAction.Tsumo in context.legalActions }
            is HistoryFixtureAction.ClosedKan -> kan(context, GameAction.KanType.CLOSED_KAN, action.tile.tile)
            is HistoryFixtureAction.AddedKan -> kan(context, GameAction.KanType.ADDED_KAN, action.tile.tile)
            HistoryFixtureAction.PullNorth -> context.legalActions.filterIsInstance<GameAction.Extension>()
                .filter { it.value.id == RiichiGameAction.PullNorth.id }
                .flatMap { services.extensionCommandCandidates(it.value, context) }
                .firstOrNull()
                ?.command
            HistoryFixtureAction.DeclareExhaustiveDraw -> context.legalActions.filterIsInstance<GameAction.ExhaustiveDraw>().firstOrNull()?.let { GameCommand.DeclareExhaustiveDraw(it.reason) }
            else -> null
        }
        if (command == null) {
            script.fail("$wind cannot $action now")
            script.consume(wind)
            return discardDrawn(context, wind)
        }
        script.consume(wind)
        return command
    }

    /**
     * 回應捨牌：腳本下一個決定是這次可以做的回應時照做，否則放過。
     *
     * @param context 決策情境。
     * @param wind 這一家的自風。
     * @return 回應命令。
     */
    private fun respondToDiscard(context: AiDecisionContext, wind: Wind): GameCommand {
        val reactionId = checkNotNull(context.reactionId)
        val hand = handTiles(context).associate { it.id to it.tile }
        val action = script.next(wind)?.takeUnless(HistoryFixtureAction::ownTurn)
        val chosen = when (action) {
            HistoryFixtureAction.Ron -> context.legalActions.firstOrNull { it is GameAction.Ron }
            is HistoryFixtureAction.Pon -> context.legalActions.filterIsInstance<GameAction.Pon>().firstOrNull { pon -> pon.withTiles.all { hand[it] == action.tile.tile } }
            is HistoryFixtureAction.OpenKan -> context.legalActions.filterIsInstance<GameAction.Kan>()
                .firstOrNull { kan -> kan.type == GameAction.KanType.OPEN_KAN && kan.withTiles.all { hand[it] == action.tile.tile } }
            is HistoryFixtureAction.Chi -> context.legalActions.filterIsInstance<GameAction.Chi>()
                .firstOrNull { chi -> chi.withTiles.mapNotNull { hand[it] }.sortedBy(Tile::toString) == action.handTiles.map { it.tile }.sortedBy(Tile::toString) }
            else -> null
        } ?: return GameCommand.RespondToDiscard(GameAction.Pass, reactionId)
        script.consume(wind)
        val withTiles = when (chosen) {
            is GameAction.Pon -> chosen.withTiles
            is GameAction.Chi -> chosen.withTiles
            is GameAction.Kan -> chosen.withTiles
            else -> null
        }
        return if (withTiles == null) GameCommand.RespondToDiscard(chosen, reactionId) else GameCommand.RespondToDiscard(chosen, reactionId, withTiles)
    }

    /**
     * 打出剛摸到的牌。
     *
     * - 規則不讓打剛摸到的牌時（例如川麻要先打完定缺的牌），打出手上第一張可以打的牌。
     * - 沒有剛摸到的牌時，記下腳本少寫了這一步，同樣改打第一張可以打的牌。
     *
     * @param context 決策情境。
     * @param wind 這一家的自風。
     * @return 捨牌命令。
     */
    private fun discardDrawn(context: AiDecisionContext, wind: Wind): GameCommand {
        val drawn = context.snapshot.players.first { it.id == context.selfId }.hand.lastDrawn
        if (drawn != null && discardable(context, drawn.id)) return GameCommand.Discard(drawn.id)
        if (drawn == null) script.fail("$wind has no scripted discard and no drawn tile to discard")
        return GameCommand.Discard(handTiles(context).first { discardable(context, it.id) }.id)
    }

    /**
     * 指定種類與牌面的槓。
     *
     * @param context 決策情境。
     * @param type 槓的種類。
     * @param tile 槓的牌面。
     * @return 槓的命令。此時不能這樣槓時為 null。
     */
    private fun kan(context: AiDecisionContext, type: GameAction.KanType, tile: Tile): GameCommand? {
        val hand = handTiles(context).associate { it.id to it.tile }
        val kan = context.legalActions.filterIsInstance<GameAction.Kan>().firstOrNull { it.type == type && hand[it.tileId] == tile } ?: return null
        return GameCommand.Kan(kan.type, kan.tileId)
    }

    /**
     * 自己手上的牌，包含剛摸到的牌，剛摸到的排在最前面。
     *
     * @param context 決策情境。
     * @return 手上的牌。
     */
    private fun handTiles(context: AiDecisionContext): List<IdentifiedTileSnapshot> = handTiles(context.snapshot, context.selfId)

    /**
     * 一位玩家手上的牌，包含剛摸到的牌，剛摸到的排在最前面。
     *
     * @param snapshot 桌況快照。
     * @param playerId 玩家。
     * @return 手上的牌。
     */
    private fun handTiles(snapshot: TableStateSnapshot, playerId: Uuid): List<IdentifiedTileSnapshot> {
        val hand = snapshot.players.first { it.id == playerId }.hand
        return (listOfNotNull(hand.lastDrawn) + hand.standingTiles).distinctBy(IdentifiedTileSnapshot::id)
    }

    /**
     * 規則是否允許打出這張牌。
     *
     * @param context 決策情境。
     * @param tileId 牌的識別碼。
     * @return 可以打出時為 true。
     */
    private fun discardable(context: AiDecisionContext, tileId: Uuid): Boolean = context.discardableTileIds?.contains(tileId) ?: true
}
