package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.component

import kotlin.uuid.Uuid

/**
 * 玩家可以不補花時，開局依序詢問各家的進度。
 *
 * @property round 目前的輪次，從 1 開始。
 * @property keptPlayerIds 已選擇把花牌留在手上、開局不再詢問的玩家。
 * @property deferredFlowerIds 這一輪才補到、等下一輪再詢問的花牌。
 */
data class GuobiaoOpeningFlowerProgress(
    val round: Int,
    val keptPlayerIds: Set<Uuid>,
    val deferredFlowerIds: Set<Uuid>,
) {
    init {
        require(round >= 1) { "Opening flower round must start at one" }
    }
}
