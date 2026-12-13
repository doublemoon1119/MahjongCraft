package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development

import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.AdoptedHumanCommand
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.HumanCommandObserver
import java.util.concurrent.CopyOnWriteArrayList

/** 登記的 [HumanCommandObserver]，依登記順序逐一通知。沒有登記時不做任何事。 */
class HumanCommandObservers : HumanCommandObserver {
    /** 依登記順序通知的觀察者。 */
    private val observers = CopyOnWriteArrayList<HumanCommandObserver>()

    /**
     * 登記一個觀察者。
     *
     * @param observer 要登記的觀察者。
     */
    fun register(observer: HumanCommandObserver) {
        observers += observer
    }

    override fun onAdopted(command: AdoptedHumanCommand) {
        observers.forEach { it.onAdopted(command) }
    }
}
