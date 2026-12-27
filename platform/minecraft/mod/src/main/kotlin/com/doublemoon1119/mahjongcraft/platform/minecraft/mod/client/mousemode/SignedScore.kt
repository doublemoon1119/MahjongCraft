package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

/**
 * 帶正負號的分數文字。
 *
 * @param amount 增減或相差的分數。
 * @return 例如「+3200」、「−1000」，沒有差別時為「±0」。
 */
internal fun signedScoreText(amount: Long): String = when {
    amount > 0 -> "+$amount"
    amount < 0 -> "−${-amount}"
    else -> "±0"
}

/**
 * 一家比自己多或少幾分。
 *
 * @param score 這一家的分數。
 * @param ownScore 自己的分數。
 * @return 比自己多時為正。
 */
internal fun scoreDifference(score: Int, ownScore: Int): Long = score.toLong() - ownScore
