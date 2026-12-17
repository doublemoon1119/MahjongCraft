package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate

import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.S2CChannel
import kotlinx.serialization.Serializable
import net.minecraft.server.MinecraftServer
import org.koin.core.context.GlobalContext

/**
 * 世界凍結的通知：沒有原版凍結封包的版本以這個頻道告訴用戶端世界凍結或解除凍結。
 *
 * @property frozen 世界是否凍結。
 */
@Serializable
internal data class AutotestFreezeNotice(val frozen: Boolean)

/**
 * 送出 [AutotestFreezeNotice]。頻道在模組初始化時宣告，所有載入器在用戶端都登記接收器。
 *
 * 通知與其他封包走同一條連線，所以用戶端收到時，凍結之前送出的狀態都已先到。
 */
internal object AutotestFreezeNotices {
    /** 頻道。 */
    val channel = S2CChannel("autotest_freeze", AutotestFreezeNotice.serializer())

    /**
     * 通知每位在線玩家的用戶端。需要在伺服器主執行緒上呼叫。
     *
     * @param server 伺服器。
     * @param frozen 世界是否凍結。
     */
    fun broadcast(server: MinecraftServer, frozen: Boolean) {
        val json = GlobalContext.get().get<NetworkJson>()
        server.playerList.players.forEach { player -> channel.sendTo(player, json, AutotestFreezeNotice(frozen)) }
    }
}
