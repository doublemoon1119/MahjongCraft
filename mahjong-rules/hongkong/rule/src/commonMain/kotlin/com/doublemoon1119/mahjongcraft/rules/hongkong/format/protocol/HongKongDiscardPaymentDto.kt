package com.doublemoon1119.mahjongcraft.rules.hongkong.format.protocol

import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongDiscardPayment
import kotlinx.serialization.Serializable

/** [HongKongDiscardPayment] 的網路 DTO。 */
@Serializable
enum class HongKongDiscardPaymentDto {
    /** 出銃者一人付全部。 */
    DISCARDER_ONLY,

    /** 三家分攤。 */
    SHARED,
}
