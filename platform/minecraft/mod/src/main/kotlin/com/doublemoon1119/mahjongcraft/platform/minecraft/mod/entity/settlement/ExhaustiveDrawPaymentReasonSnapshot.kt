package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement

/**
 * 流局結算面板中，一位玩家因同一個原因收付的分數。
 *
 * @property reasonId 原因識別碼。
 * @property amount 這位玩家因這個原因增減的分數，收入為正、付出為負。
 */
data class ExhaustiveDrawPaymentReasonSnapshot(
    val reasonId: String,
    val amount: Int,
)
