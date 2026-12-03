package com.doublemoon1119.mahjongcraft.flow.common.game.service

/** 一次呈現的預備，見 [GamePresentationPublisher.reserveOpening] 與 [GamePresentationPublisher.reserveRoundConclusion]。 */
fun interface PresentationReservation {
    /** 釋放這次預備。重複呼叫沒有作用，也不影響其他工作的忙碌標記。 */
    fun release()

    /** 預設的預備來源。 */
    companion object {
        /** 沒有任何作用的預備，供沒有呈現的平台使用。 */
        val NONE: PresentationReservation = PresentationReservation {}
    }
}
