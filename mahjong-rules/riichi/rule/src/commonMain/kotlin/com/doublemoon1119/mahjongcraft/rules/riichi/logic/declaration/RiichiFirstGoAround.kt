package com.doublemoon1119.mahjongcraft.rules.riichi.logic.declaration

import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiLegalActionValidator
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiPlayerTileAreaIds

/**
 * 判斷目前是否仍處於「場上沒有任何人鳴牌、且每個人都還沒打出第二張牌」的第一巡。
 *
 * 用於判斷九種九牌（見 [RiichiLegalActionValidator]）與雙立直（見開局後的立直宣告 use case）
 * 是否成立——兩者都要求場上尚未出現任何鳴牌或拔北，且輪到 [player] 打牌時，[player] 本人
 * 還沒打過牌、其他人也都最多只打過一張牌。
 *
 * @param player 欲判斷的玩家（通常是即將打牌的當前玩家）。
 * @return 是否仍在第一巡且無人鳴牌。
 */
fun TableState.isRiichiFirstGoAround(player: MahjongPlayer): Boolean = players.all { it.hand.exposedMelds.isEmpty() && !it.hasRiichiPulledNorth() } &&
    players.all { it.discardPile.entries.size <= 1 } &&
    player.discardPile.entries.isEmpty()

/**
 * 這位玩家本局是否拔過北。三人麻將的拔北與鳴牌一樣會中斷第一巡。
 *
 * @receiver 本局待檢查的玩家。
 * @return 玩家本局曾拔北時為 true。
 */
fun MahjongPlayer.hasRiichiPulledNorth(): Boolean = tileAreas[RiichiPlayerTileAreaIds.NORTH]?.tiles?.isNotEmpty() == true
