package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development

import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

/** 登記的 [ClientDisplayConfirmationObserver]，依登記順序通知。沒有登記時什麼都不做。 */
class ClientDisplayConfirmationObservers : ClientDisplayConfirmationObserver {
    /** 依登記順序通知的探針。 */
    private val observers = CopyOnWriteArrayList<ClientDisplayConfirmationObserver>()

    /**
     * 登記一個探針。
     *
     * @param observer 要登記的探針。
     */
    fun register(observer: ClientDisplayConfirmationObserver) {
        observers += observer
    }

    /**
     * 移除一個探針。
     *
     * @param observer 要移除的探針。
     */
    fun unregister(observer: ClientDisplayConfirmationObserver) {
        observers -= observer
    }

    override fun confirmationApplied(entityId: UUID, confirmed: Boolean) = observers.forEach { it.confirmationApplied(entityId, confirmed) }
}
