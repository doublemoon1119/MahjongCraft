package com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config

/** 四川麻將開局時的玩法。 */
enum class SichuanVariant {
    /** 發完牌後每人拿出三張同花色的牌與別家交換，再定缺。 */
    THREE_TILE_EXCHANGE,

    /** 發完牌後每人打出三張同花色的牌，不補牌，手上剩 10 張。不能做七對，一定要定缺。 */
    DISCARD_THREE,

    /** 不換三張，只定缺。 */
    NO_EXCHANGE,
}
