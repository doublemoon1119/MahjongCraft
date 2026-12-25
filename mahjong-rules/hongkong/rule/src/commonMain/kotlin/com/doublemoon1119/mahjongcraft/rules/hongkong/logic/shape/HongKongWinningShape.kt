package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.shape

import com.doublemoon1119.mahjongcraft.logic.base.Tile

/** 一種完整的食糊拆法。 */
sealed interface HongKongWinningShape {
    /**
     * 四副牌加一對眼。
     *
     * @property groups 四副順子、刻子與槓，先列已宣告的副露。
     * @property pair 眼的牌面。
     * @property completesPair 食糊的牌是否用來完成眼。
     */
    data class Grouped(
        val groups: List<HongKongHandGroup>,
        val pair: Tile,
        val completesPair: Boolean,
    ) : HongKongWinningShape

    /** 十三種一、九與字牌各一張，其中一種再多一張。 */
    data object ThirteenOrphans : HongKongWinningShape
}
