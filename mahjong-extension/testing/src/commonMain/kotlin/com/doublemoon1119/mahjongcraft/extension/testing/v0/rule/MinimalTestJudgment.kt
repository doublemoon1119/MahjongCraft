package com.doublemoon1119.mahjongcraft.extension.testing.v0.rule

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.base.TileValue
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.base.toValue
import com.doublemoon1119.mahjongcraft.logic.judgment.HandValueCalculator
import com.doublemoon1119.mahjongcraft.logic.judgment.HandValueContext
import com.doublemoon1119.mahjongcraft.logic.judgment.HandValueContextCalculator
import com.doublemoon1119.mahjongcraft.logic.judgment.HandValueResult
import com.doublemoon1119.mahjongcraft.logic.judgment.LegalActionContext
import com.doublemoon1119.mahjongcraft.logic.judgment.LegalActionValidator
import com.doublemoon1119.mahjongcraft.logic.judgment.ShantenCalculator
import com.doublemoon1119.mahjongcraft.logic.judgment.ShantenResult
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState

/** 兩張相同的牌就完成；一張牌時聽同一張。 */
internal object MinimalTestShantenCalculator : ShantenCalculator {
    override fun calculate(hand: Hand): ShantenResult {
        val tiles = hand.standingTiles.map { it.tile }
        return when {
            hand.melds.isNotEmpty() -> ShantenResult.NotTenpai(1)
            tiles.size == 2 && tiles[0] == tiles[1] -> ShantenResult.Complete
            tiles.size == 1 -> ShantenResult.Tenpai(tiles)
            else -> ShantenResult.NotTenpai(1)
        }
    }
}

/** 自己摸牌後完成時可以自摸；別人的捨牌只能跳過。 */
internal object MinimalTestLegalActionValidator : LegalActionValidator {
    override fun getLegalActions(context: LegalActionContext): List<GameAction> = when {
        context.sourceDirection != RelativeDirection.Self -> listOf(GameAction.Pass)
        context.player.id != context.tableState.currentPlayer.id || context.incomingTile == null -> emptyList()
        MinimalTestShantenCalculator.calculate(context.handWithIncoming) is ShantenResult.Complete -> listOf(GameAction.Tsumo)
        else -> emptyList()
    }
}

/**
 * 最簡測試規則的胡牌計算上下文。
 *
 * @property hand 胡牌當下的手牌。
 * @property winningTileValue 使手牌完成的牌值。
 * @property isTsumo 是否為自摸。
 * @property isMenzen 是否沒有副露。
 * @property roundWind 場風。
 * @property seatWind 胡牌玩家的自風。
 */
internal data class MinimalTestHandValueContext(
    override val hand: Hand,
    override val winningTileValue: TileValue,
    override val isTsumo: Boolean,
    override val isMenzen: Boolean,
    override val roundWind: Wind,
    override val seatWind: Wind,
) : HandValueContext

/** 最簡測試規則的胡牌結果，沒有任何加成。 */
internal data object MinimalTestHandValueResult : HandValueResult

/**
 * 建立胡牌計算上下文需要的局面。
 *
 * @property tableState 胡牌當下的桌況。
 * @property player 胡牌玩家。
 * @property incomingTile 使手牌完成的牌。
 * @property isTsumo 是否為自摸。
 */
internal data class MinimalTestHandValueInput(
    val tableState: TableState,
    val player: MahjongPlayer,
    val incomingTile: IdentifiedTile,
    val isTsumo: Boolean,
)

/** 從胡牌局面建立計算上下文。 */
internal object MinimalTestHandValueContextCalculator : HandValueContextCalculator<MinimalTestHandValueContext, MinimalTestHandValueInput> {
    override fun calculate(input: MinimalTestHandValueInput): MinimalTestHandValueContext = MinimalTestHandValueContext(
        hand = input.player.hand,
        winningTileValue = input.incomingTile.toValue(),
        isTsumo = input.isTsumo,
        isMenzen = input.player.hand.exposedMelds.isEmpty(),
        roundWind = input.tableState.prevalentWind,
        seatWind = input.player.seatWind,
    )
}

/** 完成的手牌一律是同一個結果。 */
internal object MinimalTestHandValueCalculator : HandValueCalculator<MinimalTestHandValueContext, MinimalTestHandValueResult> {
    override fun calculate(context: MinimalTestHandValueContext): MinimalTestHandValueResult {
        require(MinimalTestShantenCalculator.calculate(context.hand) is ShantenResult.Complete) { "The hand is not complete" }
        return MinimalTestHandValueResult
    }
}
