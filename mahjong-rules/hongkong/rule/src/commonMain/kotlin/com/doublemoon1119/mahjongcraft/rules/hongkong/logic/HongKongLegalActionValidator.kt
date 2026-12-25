package com.doublemoon1119.mahjongcraft.rules.hongkong.logic

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.judgment.LegalActionContext
import com.doublemoon1119.mahjongcraft.logic.judgment.LegalActionValidator
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.shape.HongKongWinningShape

/**
 * 香港麻將的合法動作判定器，只列出上、碰、槓與食糊。一般捨牌由呼叫端依手牌建立。
 *
 * - 番數沒有達到起糊番數，或是過水期間放過的牌，不能食糊。
 * - 牌牆還有牌可以補時才能開槓。上或碰之後，同一回合不能開槓。
 * - 牌牆摸完後打出的牌只能食糊，不能上、碰、槓。
 * - 加槓可以搶。暗槓只有十三么可以搶。
 * - 會造成包牌時，不能上、碰、槓剛打過或放過的同一種牌，見 [HongKongLiabilityRules.hasPassed]。
 *
 * @property config 規則設定。
 */
class HongKongLegalActionValidator(private val config: HongKongRuleConfig) : LegalActionValidator {
    private val winEvaluation = HongKongWinEvaluation(config)

    override fun getLegalActions(context: LegalActionContext): List<GameAction> {
        val incomingTile = context.incomingTile ?: return emptyList()
        val player = context.player.copy(hand = context.handBeforeIncoming)
        val wallHasMoreTiles = context.tableState.tileWall.remainingCount > 0
        val sourceAction = context.sourceAction
        val actions: List<GameAction> = when {
            context.sourceDirection == RelativeDirection.Self -> buildList {
                if (winEvaluation.evaluateSelfDraw(context.tableState, player, incomingTile).isWinningHand) add(GameAction.Tsumo)
                if (wallHasMoreTiles) addAll(selfKongActions(context.handWithIncoming, incomingTile))
            }
            sourceAction is GameAction.Extension -> emptyList()
            sourceAction is GameAction.Kan -> listOfNotNull(GameAction.Ron(incomingTile.id).takeIf { canRob(context.tableState, player, incomingTile, sourceAction.type) })
            else -> buildList {
                if (canClaimWin(context.tableState, player, incomingTile)) add(GameAction.Ron(incomingTile.id))
                if (wallHasMoreTiles) addAll(claimActions(context.tableState, player, incomingTile, context.sourceDirection))
            }
        }
        return if (actions.isEmpty()) emptyList() else actions + GameAction.Pass
    }

    /**
     * 判斷能不能食別人打出的牌。
     *
     * @param tableState 目前桌況。
     * @param player 手牌不含這張牌的玩家。
     * @param discard 別人打出的牌。
     * @return 沒有過水，牌型完整且達到起糊番數時為 true。
     */
    private fun canClaimWin(tableState: TableState, player: MahjongPlayer, discard: IdentifiedTile): Boolean = HongKongPassRules.allowsWin(player, discard.tile) &&
        winEvaluation.evaluateClaim(tableState, player, discard, isRobbingKong = false).isWinningHand

    /**
     * 判斷能不能搶槓。
     *
     * @param tableState 目前桌況。
     * @param player 手牌不含這張牌的玩家。
     * @param kongTile 別人用來開槓的牌。
     * @param kongType 開槓的種類。
     * @return 可以搶時為 true。
     */
    private fun canRob(tableState: TableState, player: MahjongPlayer, kongTile: IdentifiedTile, kongType: GameAction.KanType): Boolean {
        if (kongType == GameAction.KanType.OPEN_KAN || !HongKongPassRules.allowsWin(player, kongTile.tile)) return false
        val result = winEvaluation.evaluateClaim(tableState, player, kongTile, isRobbingKong = true)
        return result.isWinningHand && (kongType == GameAction.KanType.ADDED_KAN || result.shape == HongKongWinningShape.ThirteenOrphans)
    }

    /**
     * 列出暗槓與加槓。
     *
     * @param hand 含剛摸入牌的手牌。
     * @param drawnTile 剛摸入的牌，可以用來開槓時優先使用。
     * @return 開槓動作。
     */
    private fun selfKongActions(hand: Hand, drawnTile: IdentifiedTile): List<GameAction.Kan> {
        val pungFaces = hand.melds.filter { it.type == MeldType.Pon }.map { it.tiles.first().tile }
        return hand.standingTiles.groupBy { it.tile }.values.mapNotNull { copies ->
            val trigger = copies.firstOrNull { it.id == drawnTile.id } ?: copies.first()
            when {
                copies.size == COPIES_PER_TILE -> GameAction.Kan(GameAction.KanType.CLOSED_KAN, trigger.id, copies.map { it.id } - trigger.id)
                trigger.tile in pungFaces -> GameAction.Kan(GameAction.KanType.ADDED_KAN, trigger.id, emptyList())
                else -> null
            }
        }
    }

    /**
     * 列出別人打出的牌可以上、碰或明槓的組合。
     *
     * @param tableState 目前桌況。
     * @param player 手牌不含來源牌的玩家。
     * @param discard 別人打出的牌。
     * @param sourceDirection 打牌者的相對方位。
     * @return 鳴牌動作。
     */
    private fun claimActions(
        tableState: TableState,
        player: MahjongPlayer,
        discard: IdentifiedTile,
        sourceDirection: RelativeDirection,
    ): List<GameAction> {
        val actions = HongKongClaims.actions(player.hand.standingTiles, discard, sourceDirection)
        if (!config.liability) return actions
        val harmless = actions.filter { action -> HongKongLiabilityRules.causedBy(player.hand, discard.tile, meldTypeOf(action)) == null }
        return if (harmless.size == actions.size || HongKongPassRules.allowsLiableClaim(player, discard.tile)) actions else harmless
    }

    /**
     * 取得鳴牌動作完成的副露種類。
     *
     * @param action 上、碰或明槓。
     * @return 副露種類。
     */
    private fun meldTypeOf(action: GameAction): MeldType = when (action) {
        is GameAction.Chi -> MeldType.Chi
        is GameAction.Pon -> MeldType.Pon
        else -> MeldType.OpenKan
    }

    private companion object {
        /** 每種牌的張數。 */
        const val COPIES_PER_TILE: Int = 4
    }
}
