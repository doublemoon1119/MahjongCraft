package com.doublemoon1119.mahjongcraft.platform.minecraft.decision

import kotlinx.serialization.Serializable

/** 一位觀察者在一個場地的決策提示與倒數。接收端整份替換。 */
@Serializable
sealed interface ObserverDecisionDto {
    /** 沒有在計時等這位觀察者做決策。接收端停止顯示這個場地的提示與倒數。 */
    @Serializable
    data object None : ObserverDecisionDto

    /**
     * 對局正在計時等這位觀察者做決策。
     *
     * @property status 送出當下的剩餘時間與提示。
     */
    @Serializable
    data class Active(val status: DecisionTimerStatusDto) : ObserverDecisionDto
}
