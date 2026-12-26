package com.doublemoon1119.mahjongcraft.rules.hongkong.format.persistence

import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongDiscardPayment
import kotlinx.serialization.Serializable

/** [HongKongDiscardPayment] 的 persistence DTO。 */
@Serializable
enum class HongKongDiscardPaymentPersistenceDto {
    /** 出銃者一人付全部。 */
    DISCARDER_ONLY,

    /** 三家分攤。 */
    SHARED,
}
