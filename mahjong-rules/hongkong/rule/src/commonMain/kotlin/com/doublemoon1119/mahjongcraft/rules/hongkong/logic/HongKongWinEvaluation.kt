package com.doublemoon1119.mahjongcraft.rules.hongkong.logic

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.action.HONG_KONG_REVEAL_FLOWER_ACTION
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongPlayerTileAreaIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.scoring.HongKongHandValueCalculator
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.scoring.HongKongHandValueContextCalculator
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.scoring.HongKongHandValueResult
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.scoring.HongKongWinSituation

/**
 * 從權威桌況判斷食糊情境並計番，供合法動作、聽牌提示與正式結算共用。
 *
 * @param config 規則設定。
 */
internal class HongKongWinEvaluation(config: HongKongRuleConfig) {
    private val calculator = HongKongHandValueCalculator(config.minimumWinConstraint)
    private val contextCalculator = HongKongHandValueContextCalculator()

    /**
     * 計算自摸的番數。
     *
     * @param tableState 食糊前的桌況。
     * @param player 手牌不含食糊牌的玩家。
     * @param winningTile 剛摸到的牌。
     * @return 計番結果。
     */
    fun evaluateSelfDraw(tableState: TableState, player: MahjongPlayer, winningTile: IdentifiedTile): HongKongHandValueResult = evaluate(
        tableState = tableState,
        player = player,
        winningTile = winningTile,
        isTsumo = true,
        situation = HongKongWinSituation(
            isLastWallTile = tableState.tileWall.remainingCount == 0,
            consecutiveKongs = consecutiveKongs(player),
            isOpeningWin = player.id == tableState.dealerPlayerId && player.discardPile.entries.isEmpty() && player.hand.melds.isEmpty(),
        ),
    )

    /**
     * 計算食別人的牌的番數。
     *
     * @param tableState 食糊前的桌況。
     * @param player 手牌不含食糊牌的玩家。
     * @param winningTile 別人打出或用來開槓的牌。
     * @param isRobbingKong 是否為搶槓。
     * @return 計番結果。
     */
    fun evaluateClaim(tableState: TableState, player: MahjongPlayer, winningTile: IdentifiedTile, isRobbingKong: Boolean): HongKongHandValueResult = evaluate(
        tableState = tableState,
        player = player,
        winningTile = winningTile,
        isTsumo = false,
        situation = HongKongWinSituation(isRobbingKong = isRobbingKong, isOpeningWin = !isRobbingKong && isDealersFirstDiscard(tableState, player, winningTile)),
    )

    /**
     * 計算聽的一張牌食糊時的番數，不計要到當下才能確定的情境。
     *
     * @param tableState 目前桌況。
     * @param player 聽牌的玩家。
     * @param waitingTile 聽的牌。
     * @param isTsumo 是否以自摸食糊。
     * @return 計番結果。
     */
    fun evaluateWait(tableState: TableState, player: MahjongPlayer, waitingTile: IdentifiedTile, isTsumo: Boolean): HongKongHandValueResult = evaluate(
        tableState = tableState,
        player = player,
        winningTile = waitingTile,
        isTsumo = isTsumo,
        situation = HongKongWinSituation(),
    )

    /**
     * 計算剛亮出最後一張花牌時的花糊番數。
     *
     * @param tableState 花牌已亮出、尚未補牌的桌況。
     * @param player 亮出花牌的玩家。
     * @param isOpening 是否為開局補花。
     * @return 計番結果。花牌不足時不能食糊。
     */
    fun evaluateFlowerWin(tableState: TableState, player: MahjongPlayer, isOpening: Boolean): HongKongHandValueResult = calculator.calculateFlowerWin(
        flowers = flowersOf(player),
        situation = if (isOpening) {
            HongKongWinSituation()
        } else {
            HongKongWinSituation(isLastWallTile = tableState.tileWall.remainingCount == 0, consecutiveKongs = consecutiveKongs(player))
        },
    )

    /**
     * 計算剛摸到的牌是連續第幾次開槓後直接補進的牌。
     *
     * 剛摸到的牌是花牌時，亮出花牌的動作不影響計算。更早補過花就重新計算。
     *
     * @param player 剛摸牌的玩家。
     * @return 連續開槓次數。不是開槓後補進的牌時為 0。
     */
    fun consecutiveKongs(player: MahjongPlayer): Int {
        val history = player.actionHistory
        var index = if (history.lastOrNull() == HONG_KONG_REVEAL_FLOWER_ACTION) history.lastIndex - 1 else history.lastIndex
        var kongs = 0
        while (index >= 1 && history[index] == GameAction.Draw && history[index - 1] is GameAction.Kan) {
            kongs++
            index -= 2
        }
        return kongs
    }

    /**
     * 判斷是否為閒家以起手的牌食莊家打出的第一張牌。莊家開過槓就不算。
     *
     * @param tableState 目前桌況。
     * @param player 食糊的玩家。
     * @param winningTile 莊家打出的牌。
     * @return 成立時為 true。
     */
    private fun isDealersFirstDiscard(tableState: TableState, player: MahjongPlayer, winningTile: IdentifiedTile): Boolean {
        val dealer = tableState.players[tableState.dealerIndex]
        return player.id != dealer.id &&
            dealer.hand.melds.isEmpty() &&
            tableState.players.sumOf { it.discardPile.entries.size } == 1 &&
            dealer.discardPile.entries.singleOrNull()?.tile?.id == winningTile.id
    }

    /**
     * 以指定的情境計番。
     *
     * @param tableState 食糊前的桌況。
     * @param player 手牌不含食糊牌的玩家。
     * @param winningTile 食糊牌。
     * @param isTsumo 是否自摸。
     * @param situation 食糊情境。
     * @return 計番結果。
     */
    private fun evaluate(
        tableState: TableState,
        player: MahjongPlayer,
        winningTile: IdentifiedTile,
        isTsumo: Boolean,
        situation: HongKongWinSituation,
    ): HongKongHandValueResult = calculator.calculate(contextCalculator.calculate(HongKongHandValueContextCalculator.Input(tableState, player, winningTile, isTsumo, situation)))

    /**
     * 取得玩家已亮出的花牌牌面。
     *
     * @param player 玩家。
     * @return 依亮出順序排列的花牌。
     */
    private fun flowersOf(player: MahjongPlayer): List<Tile> = player.tileAreas[HongKongPlayerTileAreaIds.FLOWERS]?.tiles.orEmpty().map { it.tile }
}
