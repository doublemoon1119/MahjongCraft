package com.doublemoon1119.mahjongcraft.platform.fabric.client.loader

import com.doublemoon1119.mahjongcraft.platform.fabric.loader.FabricConnectionVersionCheck
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.ReportedClientVersion
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.version.ConnectionVersions
import io.netty.buffer.Unpooled
import net.fabricmc.fabric.api.client.networking.v1.ClientLoginNetworking
import net.minecraft.network.FriendlyByteBuf
import java.util.concurrent.CompletableFuture

/** 用戶端回覆伺服器的版本查詢，回報 [ReportedClientVersion] 的版本。比對與拒絕由伺服器決定。 */
object FabricClientConnectionVersionCheck {
    /**
     * 登記回覆。
     *
     * @param reported 要回報的版本。
     */
    fun register(reported: ReportedClientVersion) {
        ClientLoginNetworking.registerGlobalReceiver(FabricConnectionVersionCheck.channelId) { _, _, _, _ ->
            CompletableFuture.completedFuture(FriendlyByteBuf(Unpooled.buffer()).also { ConnectionVersions.write(it, reported.version) })
        }
    }
}
