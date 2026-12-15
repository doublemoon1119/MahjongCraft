package com.doublemoon1119.mahjongcraft.format.protocol.message

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 觀察者視圖中本人的自動操作設定。接收端整份替換。 */
@Serializable
@SerialName("observer_automatic_control")
sealed interface ObserverAutomaticControlDto {
    /** 觀察者在這個場地沒有可設定的自動操作，例如不是在場玩家或對局已結束。 */
    @Serializable
    @SerialName("none")
    data object None : ObserverAutomaticControlDto

    /**
     * 觀察者本人在這一場的自動操作設定。
     *
     * @property snapshot 本人的自動操作快照。
     */
    @Serializable
    @SerialName("active")
    data class Active(val snapshot: AutomaticControlSnapshotDto) : ObserverAutomaticControlDto
}
