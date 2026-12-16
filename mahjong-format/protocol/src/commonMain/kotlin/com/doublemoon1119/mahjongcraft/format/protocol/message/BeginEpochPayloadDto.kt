package com.doublemoon1119.mahjongcraft.format.protocol.message

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 開始一輪新的視圖同步。
 *
 * 接收端先清掉所有場地的視圖，之後只接受同一輪次的一般 [ObserverViewPayloadDto]；[ObserverBaseDto.Removed] 不受輪次限制。
 * 伺服器在連線初始化與權威狀態載入替換後送出。
 *
 * @property epoch 新的同步輪次。同一個伺服器工作階段內只會遞增。
 */
@Serializable
@SerialName("begin_epoch_payload")
data class BeginEpochPayloadDto(
    val epoch: Long,
)
