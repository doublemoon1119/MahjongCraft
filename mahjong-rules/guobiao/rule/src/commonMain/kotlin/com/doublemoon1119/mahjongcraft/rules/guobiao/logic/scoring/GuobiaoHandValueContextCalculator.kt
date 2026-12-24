package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.scoring

import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.toValue
import com.doublemoon1119.mahjongcraft.logic.judgment.HandValueContextCalculator
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoPlayerTileAreaIds

/** 將權威桌況與規則判斷的和牌情境組成國標麻將的計番輸入。 */
class GuobiaoHandValueContextCalculator : HandValueContextCalculator<GuobiaoHandValueContext, GuobiaoHandValueContextCalculator.Input> {
    /**
     * 正式結算或假設和牌所需的資料。
     *
     * @property tableState 目前權威桌況。
     * @property player 手牌不含和牌張的玩家。
     * @property incomingTile 獨立傳入的和牌張。
     * @property isTsumo 是否自摸。
     * @property situation 規則依桌況判斷的和牌情境。
     */
    data class Input(
        val tableState: TableState,
        val player: MahjongPlayer,
        val incomingTile: IdentifiedTile,
        val isTsumo: Boolean,
        val situation: GuobiaoWinSituation,
    )

    override fun calculate(input: Input): GuobiaoHandValueContext {
        require(input.player.hand.allTiles.none { it.id == input.incomingTile.id }) { "Winning tile must be supplied separately from the hand" }
        return GuobiaoHandValueContext(
            hand = input.player.hand,
            winningTileValue = input.incomingTile.toValue(),
            isTsumo = input.isTsumo,
            roundWind = input.tableState.prevalentWind,
            seatWind = input.player.seatWind,
            flowers = input.player.tileAreas[GuobiaoPlayerTileAreaIds.FLOWERS]?.tiles.orEmpty().map { it.tile },
            situation = input.situation,
        )
    }
}
