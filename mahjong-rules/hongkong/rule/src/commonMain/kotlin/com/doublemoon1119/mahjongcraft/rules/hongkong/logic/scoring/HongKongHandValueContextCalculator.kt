package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.scoring

import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.toValue
import com.doublemoon1119.mahjongcraft.logic.judgment.HandValueContextCalculator
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongPlayerTileAreaIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig

/** 將權威桌況與已判斷的食糊情境組成香港麻將的計番輸入。 */
class HongKongHandValueContextCalculator : HandValueContextCalculator<HongKongHandValueContext, HongKongHandValueContextCalculator.Input> {
    /**
     * 正式結算或假設食糊所需的資料。
     *
     * @property tableState 目前權威桌況。
     * @property player 手牌不含食糊牌的玩家。
     * @property incomingTile 獨立傳入的食糊牌。
     * @property isTsumo 是否自摸。
     * @property situation 依桌況判斷的食糊情境。
     */
    data class Input(
        val tableState: TableState,
        val player: MahjongPlayer,
        val incomingTile: IdentifiedTile,
        val isTsumo: Boolean,
        val situation: HongKongWinSituation,
    )

    override fun calculate(input: Input): HongKongHandValueContext {
        val player = input.player
        require(player.hand.allTiles.none { it.id == input.incomingTile.id }) { "Winning tile must be supplied separately from the hand" }
        return HongKongHandValueContext(
            hand = player.hand,
            winningTileValue = input.incomingTile.toValue(),
            isTsumo = input.isTsumo,
            roundWind = input.tableState.prevalentWind,
            seatWind = player.seatWind,
            useFlowerTiles = (input.tableState.config as HongKongRuleConfig).useFlowerTiles,
            flowers = player.tileAreas[HongKongPlayerTileAreaIds.FLOWERS]?.tiles.orEmpty().map { it.tile },
            situation = input.situation,
        )
    }
}
