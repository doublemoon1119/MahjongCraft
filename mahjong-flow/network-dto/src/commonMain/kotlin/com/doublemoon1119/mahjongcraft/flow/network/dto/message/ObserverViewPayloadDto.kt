package com.doublemoon1119.mahjongcraft.flow.network.dto.message

import kotlinx.serialization.Serializable

/**
 * 一位觀察者在一個場地的視圖更新。
 *
 * 接收端只套用 [epoch] 等於目前同步輪次的更新，依到達順序整份替換其中帶來的元件；為 `null` 的元件維持原樣。
 *
 * @property venueId 場地 UUID 的字串表示。
 * @property epoch 送出時這條連線的同步輪次，見 [BeginEpochPayloadDto]。
 * @property base 場地的房間或對局內容。`null` 表示不變。
 * @property automaticControl 觀察者本人的自動操作設定。`null` 表示不變。
 */
@Serializable
data class ObserverViewPayloadDto(
    val venueId: String,
    val epoch: Long,
    val base: ObserverBaseDto?,
    val automaticControl: ObserverAutomaticControlDto?,
)
