package com.doublemoon1119.mahjongcraft.platform.minecraft.table.status

import com.doublemoon1119.mahjongcraft.logic.base.Wind
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 桌面局況面板上一家的資料。
 *
 * @property seatWind 這一家的風位。
 * @property score 目前分數。
 * @property isFinished 這一局是否已經先胡牌離場，例如四川麻將。面板把這一家畫得較暗。
 */
@Serializable
data class TableStatusSeat(
    @SerialName("wind") val seatWind: Wind,
    @SerialName("score") val score: Int,
    @SerialName("finished") val isFinished: Boolean = false,
)
