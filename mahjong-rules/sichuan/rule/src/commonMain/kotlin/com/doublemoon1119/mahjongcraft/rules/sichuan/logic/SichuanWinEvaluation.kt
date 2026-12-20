package com.doublemoon1119.mahjongcraft.rules.sichuan.logic

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring.SichuanFanType
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring.SichuanHandValueCalculator
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring.SichuanHandValueContextCalculator
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring.SichuanHandValueResult
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring.SichuanWinSituation
import kotlin.uuid.Uuid

/**
 * 從權威桌況判斷和牌情境並計番，供合法動作、放過和牌與正式結算共用同一套判斷。
 *
 * @param config 規則設定。
 */
internal class SichuanWinEvaluation(config: SichuanRuleConfig) {
    private val contextCalculator = SichuanHandValueContextCalculator()
    private val handValueCalculator = SichuanHandValueCalculator(config)

    /**
     * 計算一次和牌的番數。
     *
     * @param tableState 和牌前的權威桌況。
     * @param player 手牌不含和牌張的玩家。
     * @param winningTile 和牌張。
     * @param discarderId 打出或加槓這張牌的玩家。自摸為 null。
     * @param isRobbingKan 是否搶加槓。
     * @return 計番結果。
     */
    fun evaluate(
        tableState: TableState,
        player: MahjongPlayer,
        winningTile: IdentifiedTile,
        discarderId: Uuid?,
        isRobbingKan: Boolean,
    ): SichuanHandValueResult = handValueCalculator.calculate(
        context = contextCalculator.calculate(
            input = SichuanHandValueContextCalculator.Input(
                tableState = tableState,
                player = player,
                incomingTile = winningTile,
                isTsumo = discarderId == null,
                situation = situation(tableState, player, discarderId, isRobbingKan),
            ),
        ),
    )

    /**
     * 計算聽的一張牌和下時的番數，不計槓上開花、槓上炮、搶槓、海底等和牌當下的情境。供流局查大叫使用。
     *
     * @param tableState 目前桌況。
     * @param player 聽牌的玩家。
     * @param waitingTile 聽的牌。
     * @return 番數。這張牌湊不成和牌時為 0。
     */
    fun evaluateWait(tableState: TableState, player: MahjongPlayer, waitingTile: IdentifiedTile): Int {
        val value = evaluateWaitValue(tableState = tableState, player = player, waitingTile = waitingTile, isTsumo = false)
        return if (value.isWinningHand) value.totalFan else 0
    }

    /**
     * 計算聽的一張牌以自摸或和別人的牌和下時的計番結果，不計槓上開花、槓上炮、搶槓、海底等和牌當下的情境。
     *
     * @param tableState 目前桌況。
     * @param player 聽牌的玩家。
     * @param waitingTile 聽的牌。
     * @param isTsumo 是否以自摸和下。
     * @return 計番結果。
     */
    fun evaluateWaitValue(tableState: TableState, player: MahjongPlayer, waitingTile: IdentifiedTile, isTsumo: Boolean): SichuanHandValueResult = handValueCalculator.calculate(
        context = contextCalculator.calculate(
            input = SichuanHandValueContextCalculator.Input(
                tableState = tableState,
                player = player,
                incomingTile = waitingTile,
                isTsumo = isTsumo,
                situation = SichuanWinSituation(),
            ),
        ),
    )

    /**
     * 依桌況判斷槓上開花、槓上炮、搶槓、海底與天胡、地胡。
     *
     * - 槓上開花：自摸，而且自己最近的動作是槓後補摸。
     * - 槓上炮：和別人的牌，而且打出者最近的動作是槓、補摸、打牌。
     * - 海底：牌牆已經摸完。
     * - 天胡：莊家還沒打過牌就自摸。地胡：閒家還沒打過牌、全桌沒有人碰槓就自摸。棄三張玩法開局打出的三張不算。
     *
     * @param tableState 和牌前的權威桌況。
     * @param player 和牌的玩家。
     * @param discarderId 打出或加槓這張牌的玩家。自摸為 null。
     * @param isRobbingKan 是否搶加槓。
     * @return 和牌情境。
     */
    private fun situation(
        tableState: TableState,
        player: MahjongPlayer,
        discarderId: Uuid?,
        isRobbingKan: Boolean,
    ): SichuanWinSituation {
        val isTsumo = discarderId == null
        val ownActions = player.actionHistory
        val isWinAfterKan = isTsumo && ownActions.lastOrNull() == GameAction.Draw && ownActions.dropLast(1).lastOrNull() is GameAction.Kan
        val discarderActions = discarderId?.let { id -> tableState.players.first { it.id == id }.actionHistory }.orEmpty()
        val isWinOnKanDiscard = !isTsumo &&
            !isRobbingKan &&
            discarderActions.lastOrNull() is GameAction.Discard &&
            discarderActions.dropLast(1).lastOrNull() == GameAction.Draw &&
            discarderActions.dropLast(2).lastOrNull() is GameAction.Kan
        // 血戰到底和血流成河和牌後不捨牌，捨牌區仍是空的；已經和過的玩家不再算天和、地和。
        val hasWonBefore = ownActions.any { it == GameAction.Tsumo || it is GameAction.Ron }
        val isOpening = isTsumo &&
            !hasWonBefore &&
            player.discardPile.entries.isEmpty() &&
            tableState.players.all { it.hand.melds.isEmpty() }
        val openingWin = when {
            !isOpening -> null
            player.id == tableState.dealerPlayerId -> SichuanFanType.HEAVENLY_WIN
            else -> SichuanFanType.EARTHLY_WIN
        }
        return SichuanWinSituation(
            isWinAfterKan = isWinAfterKan,
            isWinOnKanDiscard = isWinOnKanDiscard,
            isRobbingKan = isRobbingKan,
            isLastTile = tableState.tileWall.remainingCount == 0,
            openingWin = openingWin,
        )
    }
}
