package com.doublemoon1119.mahjongcraft.platform.minecraft.dice

import kotlin.uuid.Uuid

/**
 * 已由伺服器決定的單顆正式骰子資料。
 *
 * @property point 最終朝上的點數。
 * @property animationSeed 確定性動畫使用的 seed。
 * @property entityId 呼叫者指定的骰子實體識別碼，之後以它移除這顆骰子。
 */
data class MahjongDicePresentation(
    val point: Int,
    val animationSeed: Long,
    val entityId: Uuid,
) {
    init {
        require(point in VALID_POINT_RANGE) { "Dice point must be between 1 and 6" }
    }

    /** 骰子點數合法範圍。 */
    private companion object {
        val VALID_POINT_RANGE: IntRange = 1..6
    }
}
