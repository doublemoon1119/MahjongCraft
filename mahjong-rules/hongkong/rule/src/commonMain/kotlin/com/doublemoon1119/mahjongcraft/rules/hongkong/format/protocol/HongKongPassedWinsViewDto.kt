package com.doublemoon1119.mahjongcraft.rules.hongkong.format.protocol

import com.doublemoon1119.mahjongcraft.format.protocol.component.ComponentViewDto
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongPassedWins
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.tile.HongKongTileFaces
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 只向玩家本人交付的過水。
 *
 * @property tileIndices 放過的牌面在 [HongKongTileFaces.ALL] 中的位置，由小到大排列。
 */
@Serializable
@SerialName("mahjongcraft:hongkong/player_view/passed_wins")
data class HongKongPassedWinsViewDto(val tileIndices: List<Int>) : ComponentViewDto

/** 將過水轉為網路 DTO。 */
fun HongKongPassedWins.toHongKongDto(): HongKongPassedWinsViewDto = HongKongPassedWinsViewDto(tiles.map { HongKongTileFaces.ALL.indexOf(it) }.sorted())

/** 將網路 DTO 還原為過水。 */
fun HongKongPassedWinsViewDto.toDomain(): HongKongPassedWins = HongKongPassedWins(tileIndices.mapTo(mutableSetOf()) { HongKongTileFaces.ALL[it] })
