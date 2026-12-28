package com.doublemoon1119.mahjongcraft.rules.sichuan.logic

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Meld
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.judgment.LegalActionContext
import com.doublemoon1119.mahjongcraft.logic.judgment.LegalActionValidator
import com.doublemoon1119.mahjongcraft.logic.judgment.ShantenResult
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanPlayerComponents
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.judgment.SichuanShantenCalculator
import kotlin.uuid.Uuid

/**
 * 四川麻將的合法動作判定器，只列出碰、槓與和牌等額外動作。一般捨牌由呼叫端依手牌建立。
 *
 * - 不能吃。定缺花色的牌不能碰、不能槓。
 * - 手上還有定缺花色的牌時不能和牌。
 * - 放過和牌後、到下次摸牌前，只能和番數比放過那次更高的牌。
 * - 加槓可以用剛摸進來的牌，也可以用早就在手上的牌。只能搶加槓，不能搶暗槓。
 * - 牌牆摸完後不能碰或槓。
 * - 手牌已鎖住時（見 [SichuanWinnerHandLock]）照常可以和，不能碰、明槓；暗槓與加槓必須用到剛摸的牌，
 *   而且槓前（摸牌前的手牌）與槓後（補牌前）聽的牌相同、不為空。
 *
 * @property config 規則設定。
 */
class SichuanLegalActionValidator(private val config: SichuanRuleConfig) : LegalActionValidator {
    private val shantenCalculator = SichuanShantenCalculator(sevenPairs = config.sevenPairs)
    private val winEvaluation = SichuanWinEvaluation(config)

    override fun getLegalActions(context: LegalActionContext): List<GameAction> {
        val tableState = context.tableState
        val player = context.player.copy(hand = context.handBeforeIncoming)
        val incomingTile = context.incomingTile
        val wallHasMoreTiles = tableState.tileWall.remainingCount > 0
        val voidSuit = player.components[SichuanPlayerComponents.VOID_SUIT]
        val locked = SichuanWinnerHandLock.isLocked(config, tableState, context.player)
        val legalActions = mutableListOf<GameAction>()

        if (context.sourceDirection == RelativeDirection.Self) {
            if (incomingTile != null) {
                if (canWin(tableState, player, context.handWithIncoming, incomingTile, discarderId = null, isRobbingKan = false)) {
                    legalActions += GameAction.Tsumo
                }
                if (wallHasMoreTiles) {
                    val kans = selfKanActions(context.handWithIncoming, incomingTile, voidSuit)
                    legalActions += if (locked) kans.filter { keepsWaits(context.handBeforeIncoming, context.handWithIncoming, incomingTile, it) } else kans
                }
            }
        } else if (incomingTile != null && context.sourceAction !is GameAction.Extension) {
            val sourceAction = context.sourceAction
            val isRobbing = sourceAction is GameAction.Kan
            val isRobbingAddedKan = sourceAction is GameAction.Kan && sourceAction.type == GameAction.KanType.ADDED_KAN
            if ((!isRobbing || isRobbingAddedKan) &&
                canWin(tableState, player, context.handWithIncoming, incomingTile, context.sourcePlayerId, isRobbingAddedKan)
            ) {
                legalActions += GameAction.Ron(incomingTile.id)
            }
            if (!locked && !isRobbing && wallHasMoreTiles && !isVoid(incomingTile.tile, voidSuit)) {
                legalActions += claimActions(player, incomingTile)
            }
        }
        if (legalActions.isNotEmpty()) legalActions += GameAction.Pass
        return legalActions
    }

    /**
     * 判斷這張牌能不能和：牌型成立、達到起和番數，而且比放過和牌時的番數更高。
     *
     * @param tableState 目前桌況。
     * @param player 手牌不含和牌張的玩家。
     * @param handWithIncoming 含和牌張的手牌。
     * @param incomingTile 和牌張。
     * @param discarderId 打出或加槓這張牌的玩家。自摸為 null。
     * @param isRobbingKan 是否搶加槓。
     * @return 可以和牌時為 true。
     */
    private fun canWin(
        tableState: TableState,
        player: MahjongPlayer,
        handWithIncoming: Hand,
        incomingTile: IdentifiedTile,
        discarderId: Uuid?,
        isRobbingKan: Boolean,
    ): Boolean {
        if (shantenCalculator.calculate(handWithIncoming) !is ShantenResult.Complete) return false
        val value = winEvaluation.evaluate(tableState, player, incomingTile, discarderId, isRobbingKan)
        if (!value.isWinningHand) return false
        val passedFan = player.components[SichuanPlayerComponents.PASSED_WIN_FAN] ?: return true
        return discarderId == null || value.totalFan > passedFan
    }

    /**
     * 列出暗槓與加槓。
     *
     * @param handWithIncoming 含剛摸入牌的手牌。
     * @param incomingTile 剛摸入的牌。組成暗槓時優先作為宣告牌。
     * @param voidSuit 定缺的花色。
     * @return 暗槓與加槓動作。
     */
    private fun selfKanActions(handWithIncoming: Hand, incomingTile: IdentifiedTile, voidSuit: Tile.Suit?): List<GameAction.Kan> {
        val standing = handWithIncoming.standingTiles.filterNot { isVoid(it.tile, voidSuit) }
        val closedKans = standing.groupBy { it.tile }
            .values
            .filter { it.size == 4 }
            .map { candidate ->
                val trigger = candidate.firstOrNull { it.id == incomingTile.id } ?: candidate.first()
                GameAction.Kan(GameAction.KanType.CLOSED_KAN, trigger.id, candidate.filterNot { it.id == trigger.id }.map { it.id })
            }
        val pungTiles = handWithIncoming.exposedMelds.filter { it.type == MeldType.Pon }.map { it.tiles.first().tile }.toSet()
        val addedKans = standing.filter { it.tile in pungTiles }
            .groupBy { it.tile }
            .values
            .map { candidates -> candidates.firstOrNull { it.id == incomingTile.id } ?: candidates.first() }
            .map { GameAction.Kan(GameAction.KanType.ADDED_KAN, it.id, emptyList()) }
        return closedKans + addedKans
    }

    /**
     * 手牌已鎖住時的槓是否合法：用到剛摸的牌，而且槓前與槓後聽的牌相同、不為空。聽的牌不算自己已經拿滿四張的牌，
     * 例如加槓用掉第四張後，原本也聽的那張牌就不再算。
     *
     * @param handBeforeIncoming 摸牌前的手牌。
     * @param handWithIncoming 含剛摸入牌的手牌。
     * @param incomingTile 剛摸入的牌。
     * @param kan 暗槓或加槓。
     * @return 合法時為 true。
     */
    private fun keepsWaits(handBeforeIncoming: Hand, handWithIncoming: Hand, incomingTile: IdentifiedTile, kan: GameAction.Kan): Boolean {
        val kanTileIds = setOf(kan.tileId) + kan.withTiles
        if (incomingTile.id !in kanTileIds) return false
        val before = liveWaits(handBeforeIncoming)
        if (before.isEmpty()) return false
        val standingAfter = handWithIncoming.standingTiles.filterNot { it.id in kanTileIds }
        val meldsAfter = if (kan.type == GameAction.KanType.CLOSED_KAN) {
            handWithIncoming.melds + Meld(
                type = MeldType.ClosedKan,
                tiles = handWithIncoming.standingTiles.filter { it.id in kanTileIds },
                sourceDirection = RelativeDirection.Self,
                publiclyRevealedTileIds = emptySet(),
                faceDownTileIds = emptySet(),
            )
        } else {
            handWithIncoming.melds
        }
        val meldsAfterKan = if (kan.type == GameAction.KanType.ADDED_KAN) {
            val added = handWithIncoming.standingTiles.first { it.id == kan.tileId }
            meldsAfter.map { meld -> if (meld.type == MeldType.Pon && meld.tiles.first().tile == added.tile) meld.copy(tiles = meld.tiles + added) else meld }
        } else {
            meldsAfter
        }
        return liveWaits(Hand(tiles = standingAfter, melds = meldsAfterKan)) == before
    }

    /**
     * 手牌聽的牌，去掉自己的立牌與副露已經拿滿四張的牌。
     *
     * @param hand 不含和牌張的手牌。
     * @return 還可能摸到或別人打出的聽牌。
     */
    private fun liveWaits(hand: Hand): Set<Tile> {
        val held = (hand.standingTiles + hand.melds.flatMap { it.tiles }).groupingBy { it.tile }.eachCount()
        return waits(hand).filterTo(mutableSetOf()) { (held[it] ?: 0) < TILE_COPIES }
    }

    /**
     * 列出別人打出的牌可以碰或明槓的組合。
     *
     * @param player 手牌不含來源牌的玩家。
     * @param incomingTile 別人打出的牌。
     * @return 鳴牌動作。
     */
    private fun claimActions(player: MahjongPlayer, incomingTile: IdentifiedTile): List<GameAction> {
        val matching = player.hand.standingTiles.filter { it.tile == incomingTile.tile }
        val actions = mutableListOf<GameAction>()
        if (matching.size >= 2) actions += GameAction.Pon(incomingTile.id, matching.take(2).map { it.id })
        if (matching.size == 3) actions += GameAction.Kan(GameAction.KanType.OPEN_KAN, incomingTile.id, matching.map { it.id })
        return actions
    }

    /**
     * 列出手牌聽的牌，不論番數。
     *
     * @param hand 不含和牌張的手牌。
     * @return 聽的牌。沒有聽牌時為空集合。
     */
    internal fun waits(hand: Hand): Set<Tile> = (shantenCalculator.calculate(Hand(tiles = hand.standingTiles, melds = hand.melds)) as? ShantenResult.Tenpai)
        ?.winningTiles
        ?.toSet()
        .orEmpty()

    /**
     * 列出玩家手牌聽的牌，不論番數。手上或副露還有定缺花色的牌時沒有聽牌。
     *
     * @param player 手牌的主人，用來讀取定缺花色。
     * @param hand 不含和牌張的手牌。
     * @return 聽的牌。沒有聽牌時為空集合。
     */
    internal fun waits(player: MahjongPlayer, hand: Hand = player.hand): Set<Tile> {
        val voidSuit = player.components[SichuanPlayerComponents.VOID_SUIT]
        return if (hand.allTiles.any { isVoid(it.tile, voidSuit) }) emptySet() else waits(hand)
    }

    /** 判斷這張牌是否屬於定缺的花色。 */
    private fun isVoid(tile: Tile, voidSuit: Tile.Suit?): Boolean = voidSuit != null && (tile as? Tile.Numeric)?.suit == voidSuit
}

/** 每種牌的張數。 */
private const val TILE_COPIES: Int = 4
