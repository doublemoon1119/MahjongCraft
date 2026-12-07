package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network

import kotlin.uuid.Uuid

/**
 * 一場對局在一次載入中的身分。讀檔後同一場的結果重新編號，因此帶著載入代數。
 *
 * @property loadGeneration 伺服器權威狀態的載入代數。
 * @property matchId 場次。
 */
data class ResultMatchKey(val loadGeneration: Long, val matchId: Uuid)
