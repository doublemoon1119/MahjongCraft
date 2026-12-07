package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundDecisionBasis
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome

/**
 * 情境呈現之後開啟局首規則選擇。
 *
 * - 重讀場地目前的對局。它與這次載入寫入的對局是同一場地、同一場次、同一局與同一開局世代時，以重讀到的對局建立開窗依據。
 * - 重讀時場地沒有對局，或重讀到的對局已不是這一局時，不開窗。
 *
 * @param loaded 這次載入寫入的對局。
 * @param currentGame 讀取場地目前的對局。
 * @param begin 以依據開啟局首規則選擇。
 * @return 載入應拒絕時的原因；可以繼續時為 null。
 *   - 開窗成功，或規則不需要選擇時為 null。
 *   - 重讀時沒有對局、已不是這一局，或開窗交易讀到的局面已不是依據的局面時，回報場地已換局。
 *   - 開窗交易時對局已不存在、場次因規則違反契約而中止，或其他開窗失敗時，回報對應的原因。
 */
internal suspend fun openRoundStartDecision(
    loaded: Game,
    currentGame: suspend () -> Game?,
    begin: suspend (RoundDecisionBasis) -> Outcome<Boolean, GameError>,
): String? {
    val current = currentGame()
    if (current == null || !RoundDecisionBasis.of(loaded).isSameRound(current)) return MOVED_ON
    val opened = begin(RoundDecisionBasis.of(current))
    if (opened !is Outcome.Error) return null
    return when (val error = opened.error) {
        is GameError.Superseded -> MOVED_ON
        is GameError.GameNotFound -> "The game was removed before the round-start decision opened"
        is GameError.MatchAborted -> "The match was aborted while opening the round-start decision: ${error.reasonId}"
        else -> "The round-start decision could not be opened: $error"
    }
}

/** 開局前選擇開窗前場地已換局時的拒絕原因。 */
private const val MOVED_ON = "The table moved on before the round-start decision opened"
