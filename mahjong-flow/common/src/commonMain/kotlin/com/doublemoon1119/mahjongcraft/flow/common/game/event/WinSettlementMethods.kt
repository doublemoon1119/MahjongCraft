package com.doublemoon1119.mahjongcraft.flow.common.game.event

import com.doublemoon1119.mahjongcraft.flow.api.event.v0.WinMethod
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.BuiltInRoundOutcomeIds

/**
 * 判斷同一筆交易中的和牌結算是自摸還是榮和。
 *
 * 先看交易中接受的自摸動作與裁定的榮和；兩者都沒有時，才由內建的結算原因判斷。都無法判斷時（例如規則直接成立的和牌）
 * 為 [WinMethod.UNKNOWN]。
 *
 * @param P 玩家的識別方式，例如玩家 UUID 或座位。
 * @property selfDrawActors 交易中宣告自摸的玩家。
 * @param ronResolved 交易是否裁定了榮和。
 * @param outcomeIds 交易中各筆和牌結算的原因識別碼。
 */
internal class WinSettlementMethods<P>(
    private val selfDrawActors: Set<P>,
    ronResolved: Boolean,
    outcomeIds: List<String>,
) {
    /** 是否只能由結算原因判斷。 */
    private val decidedByOutcome = selfDrawActors.isEmpty() && !ronResolved

    /** 結算原因顯示全部都是自摸。 */
    private val selfDrawOutcome = decidedByOutcome && BuiltInRoundOutcomeIds.TSUMO in outcomeIds && BuiltInRoundOutcomeIds.RON !in outcomeIds

    /** 和牌張是否由付款的玩家打出或被搶走；此時各筆結算的責任玩家就是放銃的玩家。 */
    val isDiscardWin: Boolean = (ronResolved && selfDrawActors.isEmpty()) ||
        (decidedByOutcome && BuiltInRoundOutcomeIds.RON in outcomeIds && BuiltInRoundOutcomeIds.TSUMO !in outcomeIds)

    /**
     * 一位贏家的和牌方式。
     *
     * @param winner 贏家。
     * @return 和牌方式。
     */
    fun methodOf(winner: P): WinMethod = when {
        winner in selfDrawActors || selfDrawOutcome -> WinMethod.SELF_DRAW
        isDiscardWin -> WinMethod.DISCARD
        else -> WinMethod.UNKNOWN
    }
}
