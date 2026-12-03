package com.doublemoon1119.mahjongcraft.logic.config

/**
 * 一炮多響時，依宣告榮和的人數決定結算方式的規則配置。
 *
 * 每位能和的玩家都可以選擇宣告或不和，選擇不和的人不算進人數。
 * 四人對局扣除放銃者後最多三人宣告，故只區分雙響（兩人）與三響（三人以上）。
 *
 * @property doubleRonResolution 恰有兩位玩家宣告榮和同一張牌時的結算方式。
 * @property tripleRonResolution 有三位以上玩家宣告榮和同一張牌時的結算方式。
 */
data class MultiRonPolicy(
    val doubleRonResolution: RonResolution,
    val tripleRonResolution: RonResolution,
)
