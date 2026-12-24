package com.doublemoon1119.mahjongcraft.flow.server.game.step

import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundDirective
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.ContinuingWinTileAreaProvider

/**
 * 生效的胡牌後續判定。
 *
 * @property directive 本局後續的決策。
 * @property wonTileAreaId 作出判定的 resolver 指定的和牌張牌區，見 [ContinuingWinTileAreaProvider]。沒有指定時為 null。
 */
data class ResolvedWinContinuation(val directive: WinRoundDirective, val wonTileAreaId: String?)
