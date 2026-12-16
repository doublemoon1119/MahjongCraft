package com.doublemoon1119.mahjongcraft.format.protocol.message

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 一位觀察者在一個場地的視圖更新。
 *
 * - 一般更新：接收端只套用 [epoch] 等於目前同步輪次的更新，依到達順序整份替換其中帶來的元件；為 `null` 的元件維持原樣。
 * - [ObserverBaseDto.Removed]：不帶輪次，也不比對輪次。第一次同步輪次之前、輪次改變之後都有效。接收端清除以這個場地為範圍的本機
 *   資料；不以場地為範圍的資料維持各自的生命週期。
 *
 * @property venueId 場地 UUID 的字串表示。
 * @property epoch 送出時這條連線的同步輪次，見 [BeginEpochPayloadDto]。只有 [ObserverBaseDto.Removed] 為 `null`。
 * @property base 場地的基底：不可見、空場地、房間、對局或已移除，見 [ObserverBaseDto]。`null` 表示不變。
 * @property automaticControl 觀察者本人的自動操作設定。`null` 表示不變；[ObserverBaseDto.Removed] 一律為 `null`。
 */
@Serializable
@SerialName("observer_view_payload")
data class ObserverViewPayloadDto(
    val venueId: String,
    val epoch: Long?,
    val base: ObserverBaseDto?,
    val automaticControl: ObserverAutomaticControlDto?,
) {
    init {
        if (base == ObserverBaseDto.Removed) {
            require(epoch == null) { "A removed venue carries no epoch" }
            require(automaticControl == null) { "A removed venue carries no automatic control" }
        } else {
            require(epoch != null) { "A view update requires an epoch" }
        }
    }
}
