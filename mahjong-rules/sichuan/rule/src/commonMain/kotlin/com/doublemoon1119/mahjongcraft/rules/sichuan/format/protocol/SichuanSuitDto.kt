package com.doublemoon1119.mahjongcraft.rules.sichuan.format.protocol

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import kotlinx.serialization.Serializable

/** 定缺等四川麻將網路資料使用的數牌花色。 */
@Serializable
enum class SichuanSuitDto {
    /** 萬子。 */
    CHARACTER,

    /** 筒子。 */
    DOT,

    /** 條子。 */
    BAMBOO,
}

/** 將花色轉為網路 DTO。 */
fun Tile.Suit.toSichuanSuitDto(): SichuanSuitDto = when (this) {
    Tile.Suit.Character -> SichuanSuitDto.CHARACTER
    Tile.Suit.Dot -> SichuanSuitDto.DOT
    Tile.Suit.Bamboo -> SichuanSuitDto.BAMBOO
}

/** 還原花色。 */
fun SichuanSuitDto.toDomain(): Tile.Suit = when (this) {
    SichuanSuitDto.CHARACTER -> Tile.Suit.Character
    SichuanSuitDto.DOT -> Tile.Suit.Dot
    SichuanSuitDto.BAMBOO -> Tile.Suit.Bamboo
}
