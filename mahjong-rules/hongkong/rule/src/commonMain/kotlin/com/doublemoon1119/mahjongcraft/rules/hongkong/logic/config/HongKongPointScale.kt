package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config

/** 番數增加時分數的倍率。4 番以下都是每番加倍。 */
enum class HongKongPointScale {
    /** 半辣上：超過 4 番後每兩番加倍。 */
    HalfSpicy,

    /** 辣辣上：每番加倍，直到上限。 */
    FullSpicy,
}
