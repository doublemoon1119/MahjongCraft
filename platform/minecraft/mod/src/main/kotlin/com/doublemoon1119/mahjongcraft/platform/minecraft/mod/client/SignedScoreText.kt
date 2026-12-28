package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client

/**
 * 帶正負號的分數文字。
 *
 * @param amount 增減或相差的分數。
 * @return 例如「+3200」、「−1000」，沒有差別時為「±0」。
 */
internal fun signedScoreText(amount: Long): String = when {
    amount > 0 -> "+$amount"
    amount < 0 -> "−${amount.toString().drop(1)}"
    else -> "±0"
}
