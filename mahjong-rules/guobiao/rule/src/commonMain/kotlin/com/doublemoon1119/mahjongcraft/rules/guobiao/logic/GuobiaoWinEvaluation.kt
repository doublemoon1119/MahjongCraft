package com.doublemoon1119.mahjongcraft.rules.guobiao.logic

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.scoring.GuobiaoHandValueCalculator
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.scoring.GuobiaoHandValueContextCalculator
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.scoring.GuobiaoHandValueResult
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.scoring.GuobiaoWinSituation
import kotlin.uuid.Uuid

/**
 * 從權威桌況判斷和牌情境並計番，供合法動作、聽牌提示與正式結算共用。
 *
 * @param config 規則設定。
 */
internal class GuobiaoWinEvaluation(config: GuobiaoRuleConfig) {
    private val contextCalculator = GuobiaoHandValueContextCalculator()
    private val handValueCalculator = GuobiaoHandValueCalculator(config.minimumWinConstraint)

    /**
     * 計算一次和牌的番數。
     *
     * @param tableState 和牌前的權威桌況。
     * @param player 手牌不含和牌張的玩家。
     * @param winningTile 和牌張。
     * @param isTsumo 是否自摸。
     * @param isRobbingKong 是否搶別人的加槓。
     * @return 計番結果。
     */
    fun evaluate(
        tableState: TableState,
        player: MahjongPlayer,
        winningTile: IdentifiedTile,
        isTsumo: Boolean,
        isRobbingKong: Boolean,
    ): GuobiaoHandValueResult = evaluate(
        tableState = tableState,
        player = player,
        winningTile = winningTile,
        isTsumo = isTsumo,
        situation = GuobiaoWinSituation(
            isLastWallTile = tableState.tileWall.remainingCount == 0,
            isReplacementWin = isTsumo && isKongReplacement(player),
            isRobbingKong = isRobbingKong,
            isLastOfItsKind = isLastOfItsKind(tableState, winningTile),
        ),
    )

    /**
     * 計算聽的一張牌和下時的番數。只計目前就能確定的和絕張，不計最後一張牌、槓上開花與搶槓和。
     *
     * @param tableState 目前桌況。
     * @param player 聽牌的玩家。
     * @param waitingTile 聽的牌。
     * @param isTsumo 是否以自摸和下。
     * @return 計番結果。
     */
    fun evaluateWait(tableState: TableState, player: MahjongPlayer, waitingTile: IdentifiedTile, isTsumo: Boolean): GuobiaoHandValueResult = evaluate(
        tableState = tableState,
        player = player,
        winningTile = waitingTile,
        isTsumo = isTsumo,
        situation = GuobiaoWinSituation(
            isLastOfItsKind = player.hand.standingTiles.none { it.tile == waitingTile.tile } && isLastOfItsKind(tableState, waitingTile),
        ),
    )

    /**
     * 以指定的和牌情境計番。
     *
     * @param tableState 和牌前的權威桌況。
     * @param player 手牌不含和牌張的玩家。
     * @param winningTile 和牌張。
     * @param isTsumo 是否自摸。
     * @param situation 和牌情境。
     * @return 計番結果。
     */
    private fun evaluate(
        tableState: TableState,
        player: MahjongPlayer,
        winningTile: IdentifiedTile,
        isTsumo: Boolean,
        situation: GuobiaoWinSituation,
    ): GuobiaoHandValueResult = handValueCalculator.calculate(
        context = contextCalculator.calculate(
            input = GuobiaoHandValueContextCalculator.Input(
                tableState = tableState,
                player = player,
                incomingTile = winningTile,
                isTsumo = isTsumo,
                situation = situation,
            ),
        ),
    )

    /**
     * 判斷摸牌位上的牌是否為開槓後直接補進的牌。中間補過花就不算。
     *
     * @param player 摸牌的玩家。
     * @return 是開槓後直接補進的牌時為 true。
     */
    private fun isKongReplacement(player: MahjongPlayer): Boolean = player.actionHistory.lastOrNull() == GameAction.Draw &&
        player.actionHistory.dropLast(1).lastOrNull() is GameAction.Kan

    /**
     * 判斷同一種牌的另外三張是否已經亮在桌面上。
     *
     * @param tableState 目前桌況。
     * @param winningTile 和牌張，不計入已亮出的張數。
     * @return 另外三張都已亮出時為 true。
     */
    private fun isLastOfItsKind(tableState: TableState, winningTile: IdentifiedTile): Boolean = tableState.players
        .flatMap { player -> player.discardPile.entries.map { it.tile } + player.hand.melds.filter { it.type != MeldType.ClosedKan }.flatMap { it.tiles } }
        .filter { it.id != winningTile.id }
        .hasThreeOf(winningTile.tile)

    /** 依識別碼去除重複後，是否有三張 [tile]。被吃碰槓的牌同時留在牌河紀錄與副露中。 */
    private fun List<IdentifiedTile>.hasThreeOf(tile: Tile): Boolean = filter { it.tile == tile }.mapTo(mutableSetOf<Uuid>()) { it.id }.size == 3
}
