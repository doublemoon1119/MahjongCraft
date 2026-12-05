package com.doublemoon1119.mahjongcraft.platform.minecraft.decision

import kotlinx.serialization.Serializable

/**
 * `mahjongcraft:observer_decision` S2C 頻道的 payload：一位觀察者在一個場地的決策元件。
 *
 * 與觀察者視圖分開送出，接收端同樣只套用 [epoch] 等於目前同步輪次的更新。
 *
 * @property venueId 場地 UUID 的字串表示。
 * @property epoch 送出時這條連線的同步輪次。
 * @property decision 要替換的決策元件。
 */
@Serializable
data class ObserverDecisionPayloadDto(
    val venueId: String,
    val epoch: Long,
    val decision: ObserverDecisionDto,
)
