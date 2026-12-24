package com.doublemoon1119.mahjongcraft.rules.guobiao.logic

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.judgment.LegalActionContext
import com.doublemoon1119.mahjongcraft.logic.judgment.LegalActionValidator
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.action.GUOBIAO_REVEAL_FLOWER_ACTION
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.component.GuobiaoTableComponents
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.tile.GuobiaoTileTypes

/**
 * 國標麻將的合法動作判定器，只列出補花、吃、碰、槓與和牌。一般捨牌由呼叫端依手牌建立。
 *
 * - 番數沒有達到起和番數時不能和牌。
 * - 放過和牌後沒有限制，也可以和自己打過的牌。
 * - 牌牆還有牌可以補時才能開槓。吃或碰之後，同一巡不能開槓。
 * - 牌牆摸完後打出的牌只能和，不能吃、碰、槓。
 * - 只能搶加槓。
 * - 玩家可以不補花時，摸牌後手上有花牌而且牌牆還有牌，才能補花。手上有花牌時不能和牌，打出的花牌也不能吃碰槓或和。
 * - 開局逐家詢問是否補花時，莊家已經摸了第一張牌，但還沒輪到任何人行動，所以沒有合法動作。
 *
 * @property config 規則設定。
 */
class GuobiaoLegalActionValidator(private val config: GuobiaoRuleConfig) : LegalActionValidator {
    private val winEvaluation = GuobiaoWinEvaluation(config)

    override fun getLegalActions(context: LegalActionContext): List<GameAction> {
        if (context.tableState.components[GuobiaoTableComponents.OPENING_FLOWER_PROGRESS] != null) return emptyList()
        val incomingTile = context.incomingTile ?: return emptyList()
        val player = context.player.copy(hand = context.handBeforeIncoming)
        val wallHasMoreTiles = context.tableState.tileWall.remainingCount > 0
        val actions = if (context.sourceDirection == RelativeDirection.Self) {
            buildList {
                if (canWin(context, player, incomingTile, isTsumo = true, isRobbingKong = false)) add(GameAction.Tsumo)
                if (wallHasMoreTiles && config.canKeepFlowers && context.handWithIncoming.standingTiles.any { GuobiaoTileTypes.isFlower(it.tile) }) {
                    add(GUOBIAO_REVEAL_FLOWER_ACTION)
                }
                if (wallHasMoreTiles) addAll(selfKongActions(context.handWithIncoming, incomingTile))
            }
        } else {
            val sourceAction = context.sourceAction
            val isKong = sourceAction is GameAction.Kan
            val isAddedKong = sourceAction is GameAction.Kan && sourceAction.type == GameAction.KanType.ADDED_KAN
            buildList {
                if (sourceAction is GameAction.Extension) return@buildList
                if ((!isKong || isAddedKong) && canWin(context, player, incomingTile, isTsumo = false, isRobbingKong = isAddedKong)) {
                    add(GameAction.Ron(incomingTile.id))
                }
                if (!isKong && wallHasMoreTiles) addAll(claimActions(player, incomingTile, context.sourceDirection))
            }
        }
        return if (actions.isEmpty()) emptyList() else actions + GameAction.Pass
    }

    /**
     * 判斷這張牌能不能和。
     *
     * @param context 目前的判定情境。
     * @param player 手牌不含和牌張的玩家。
     * @param winningTile 和牌張。
     * @param isTsumo 是否自摸。
     * @param isRobbingKong 是否搶加槓。
     * @return 牌型完整且達到起和番數時為 true。
     */
    private fun canWin(
        context: LegalActionContext,
        player: MahjongPlayer,
        winningTile: IdentifiedTile,
        isTsumo: Boolean,
        isRobbingKong: Boolean,
    ): Boolean = winEvaluation.evaluate(
        tableState = context.tableState,
        player = player,
        winningTile = winningTile,
        isTsumo = isTsumo,
        isRobbingKong = isRobbingKong,
    ).isWinningHand

    /**
     * 列出暗槓與加槓。
     *
     * @param hand 含剛摸入牌的手牌。
     * @param drawnTile 剛摸入的牌，可以用來開槓時優先使用。
     * @return 開槓動作。
     */
    private fun selfKongActions(hand: Hand, drawnTile: IdentifiedTile): List<GameAction.Kan> {
        val pungTiles = hand.melds.filter { it.type == MeldType.Pon }.map { it.tiles.first().tile }.toSet()
        return hand.standingTiles.groupBy { it.tile }.mapNotNull { (tile, copies) ->
            val trigger = copies.firstOrNull { it.id == drawnTile.id } ?: copies.first()
            when {
                copies.size == 4 -> GameAction.Kan(GameAction.KanType.CLOSED_KAN, trigger.id, (copies - trigger).map { it.id })
                tile in pungTiles -> GameAction.Kan(GameAction.KanType.ADDED_KAN, trigger.id, emptyList())
                else -> null
            }
        }
    }

    /**
     * 列出別人打出的牌可以吃、碰或明槓的組合。
     *
     * @param player 手牌不含來源牌的玩家。
     * @param discard 別人打出的牌。
     * @param sourceDirection 打牌者的相對方位。只能吃上家的牌。
     * @return 鳴牌動作。
     */
    private fun claimActions(player: MahjongPlayer, discard: IdentifiedTile, sourceDirection: RelativeDirection): List<GameAction> = buildList {
        val standing = player.hand.standingTiles
        val matching = standing.filter { it.tile == discard.tile }
        if (matching.size >= 2) add(GameAction.Pon(discard.id, matching.take(2).map { it.id }))
        if (matching.size == 3) add(GameAction.Kan(GameAction.KanType.OPEN_KAN, discard.id, matching.map { it.id }))
        val number = discard.tile as? Tile.Numeric
        if (sourceDirection == RelativeDirection.Left && number != null) {
            CHOW_OFFSETS.forEach { offsets ->
                val partners = offsets.mapNotNull { offset -> standing.firstOrNull { it.tile.isNumber(number.suit, number.value + offset) }?.id }
                if (partners.size == offsets.size) add(GameAction.Chi(discard.id, partners))
            }
        }
    }

    /**
     * 判斷是否為指定花色與點數的數牌。
     *
     * @param suit 花色。
     * @param value 點數，可以超出一到九。
     * @return 相同時為 true。
     */
    private fun Tile.isNumber(suit: Tile.Suit, value: Int): Boolean = this is Tile.Numeric && this.suit == suit && this.value == value

    private companion object {
        /** 吃牌時，手中兩張牌相對於來源牌的點數差。 */
        val CHOW_OFFSETS: List<List<Int>> = listOf(listOf(-2, -1), listOf(-1, 1), listOf(1, 2))
    }
}
