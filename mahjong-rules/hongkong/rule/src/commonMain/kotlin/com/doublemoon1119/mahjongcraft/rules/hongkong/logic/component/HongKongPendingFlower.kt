package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component

import kotlin.uuid.Uuid

/**
 * 已亮出花牌、尚未補牌的進度。等待玩家決定是否花糊時也用它接續。
 *
 * @property playerId 亮出花牌的玩家。
 * @property replacementsDue 這位玩家尚未補的張數。
 * @property round 目前補花的輪次，從 1 開始。
 */
data class HongKongPendingFlower(
    val playerId: Uuid,
    val replacementsDue: Int,
    val round: Int,
) {
    init {
        require(replacementsDue > 0) { "A pending flower must still need a replacement" }
        require(round >= 1) { "Replacement round must start at one" }
    }
}
