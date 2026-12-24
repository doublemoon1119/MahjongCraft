package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.component

import kotlin.uuid.Uuid

/**
 * 摸牌後已亮出一張花牌、尚待補牌的進度。
 *
 * @property playerId 亮出花牌的玩家。
 */
data class GuobiaoPendingFlowerReplacement(val playerId: Uuid)
