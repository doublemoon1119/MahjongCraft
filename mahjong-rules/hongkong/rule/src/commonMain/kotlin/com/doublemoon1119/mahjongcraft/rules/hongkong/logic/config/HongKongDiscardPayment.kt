package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config

/** 食出銃時由誰付分。兩種付法合計的分數相同。 */
enum class HongKongDiscardPayment {
    /** 全銃：出銃者一人付全部。 */
    DiscarderOnly,

    /** 半銃：三家都付，出銃者付一半，其他兩家各付四分之一。 */
    Shared,
}
