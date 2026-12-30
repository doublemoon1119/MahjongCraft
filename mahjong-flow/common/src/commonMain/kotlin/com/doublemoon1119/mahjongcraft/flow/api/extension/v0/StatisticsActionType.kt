package com.doublemoon1119.mahjongcraft.flow.api.extension.v0

/** 玩家統計可以計算的動作種類。 */
enum class StatisticsActionType {
    /** 吃別人打出的牌。 */
    CHI,

    /** 碰別人打出的牌。 */
    PON,

    /** 以別人打出的牌組成的明槓。 */
    OPEN_KAN,

    /** 在自己的回合宣告的暗槓或加槓，包括之後被搶槓的加槓。 */
    SELF_KAN,

    /** 玩家在自己的回合宣告的規則擴充動作，例如日麻的立直。以擴充動作取走別人打出的牌時不列入。 */
    EXTENSION,
}
