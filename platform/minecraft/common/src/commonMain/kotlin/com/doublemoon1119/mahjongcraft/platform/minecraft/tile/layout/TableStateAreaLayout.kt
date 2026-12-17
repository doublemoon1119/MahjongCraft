package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout

import com.doublemoon1119.mahjongcraft.flow.common.game.service.toPresentation
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSeatLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile

/**
 * 一位玩家在桌上呈現的副露。暗槓是否翻開由規則設定決定。
 *
 * @param revealsClosedKanTiles 暗槓是否翻開。
 * @return 依宣告順序排列的副露。
 */
fun MahjongPlayer.meldTileGroups(revealsClosedKanTiles: Boolean): List<MahjongMeldTileGroup> = hand.melds.map { it.toPresentation(revealsClosedKanTiles).toTileGroup() }

/**
 * 依權威桌況算出每個座位要避開的其他座位的牌，與桌面擺放使用同一份計算。
 *
 * @param tileLayout 該規則的桌面牌位配置。
 * @param wallClearance 牌牆在這一局剩下時間裡可能佔到的範圍。沒有實體牌牆時為 null。
 * @return 依座位順序排列、每個座位要避開的範圍。
 */
fun TableState.seatAreaObstacles(tileLayout: TableTileLayoutProfile, wallClearance: MahjongTableWallClearance?): List<MahjongSeatAreaObstacles> = MahjongTableAreaLayout.obstaclesBySeat(
    seatLayout = MahjongTableSeatLayout.forPlayerCount(players.size),
    tileLayout = tileLayout,
    wallClearance = wallClearance,
    seats = players.map { player ->
        MahjongSeatAreaContent(
            melds = player.meldTileGroups(config.revealsClosedKanTiles),
            setAsideTileCount = player.setAsideTiles.size,
            standingTileCount = player.hand.tiles.size,
        )
    },
)
