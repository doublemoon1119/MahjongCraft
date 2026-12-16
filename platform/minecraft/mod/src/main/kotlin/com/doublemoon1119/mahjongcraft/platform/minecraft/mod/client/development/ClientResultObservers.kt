package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.development

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.RoundResultKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.RoundResultPayloadDto
import net.minecraft.client.multiplayer.ClientPacketListener
import java.util.concurrent.CopyOnWriteArrayList

/** 登記的 [ClientResultObserver]，依登記順序通知。沒有登記時什麼都不做。 */
class ClientResultObservers : ClientResultObserver {
    /** 依登記順序通知的觀察者。 */
    private val observers = CopyOnWriteArrayList<ClientResultObserver>()

    /**
     * 登記一個觀察者。
     *
     * @param observer 要登記的觀察者。
     */
    fun register(observer: ClientResultObserver) {
        observers += observer
    }

    override fun roundIdentityReceived(connection: ClientPacketListener, key: RoundResultKey) = observers.forEach { it.roundIdentityReceived(connection, key) }

    override fun roundBodyReceived(connection: ClientPacketListener, key: RoundResultKey?, body: RoundResultPayloadDto) = observers.forEach {
        it.roundBodyReceived(connection, key, body)
    }

    override fun roundLineShown(connection: ClientPacketListener, key: RoundResultKey) = observers.forEach { it.roundLineShown(connection, key) }
}
