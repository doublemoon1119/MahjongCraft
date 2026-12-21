package com.doublemoon1119.mahjongcraft.platform.fabric.loader

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.version.ConnectionVersions
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs
import net.fabricmc.fabric.api.networking.v1.ServerLoginConnectionEvents
import net.fabricmc.fabric.api.networking.v1.ServerLoginNetworking
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.network.ServerLoginPacketListenerImpl
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.CompletableFuture

/**
 * 伺服器在登入時以 Fabric API 的登入查詢比對 MahjongCraft 版本，版本不同就拒絕連線。
 *
 * - 登入查詢開始時送出伺服器的版本，並讓登入等到這條連線判斷完成。Fabric 收到回覆時會先移除查詢再呼叫收件處理，
 *   不等待的話，伺服器可能在判斷完成前就讓玩家進入。
 * - 用戶端回覆後比對；版本相同時放行。版本不同時以登入處理器斷線，並把雙方版本寫進伺服器記錄；這條連線的等待永遠
 *   不完成，伺服器即使在斷線前已開始處理這次登入，也不會讓玩家進入。
 * - 等待以登入處理器為弱鍵保存，連線結束後隨處理器回收；斷線與查詢開始的先後不影響清理。
 * - 對方不認得這個查詢（沒有安裝本 mod）時照常登入。對方一直不回覆時，由原版的登入逾時處理。
 */
object FabricConnectionVersionCheck {
    /** 登入查詢的頻道。 */
    val channelId: ResourceLocation = resourceId(MinecraftModMetadata.MOD_ID, "version_check")

    /** 記錄拒絕的連線。 */
    private val logger = mahjongCraftLogger(FabricConnectionVersionCheck::class)

    /** 已送出查詢、還沒放行的連線，以及放行時要完成的等待。 */
    private val pending: MutableMap<ServerLoginPacketListenerImpl, CompletableFuture<Unit>> = Collections.synchronizedMap(WeakHashMap())

    /**
     * 登記登入查詢與回覆的處理。
     *
     * @param serverVersion 伺服器的完整版本。
     */
    fun register(serverVersion: String) {
        ServerLoginConnectionEvents.QUERY_START.register { handler, _, sender, synchronizer ->
            val decided = CompletableFuture<Unit>()
            pending[handler] = decided
            synchronizer.waitFor(decided)
            sender.sendPacket(channelId, PacketByteBufs.create().also { ConnectionVersions.write(it, serverVersion) })
        }
        ServerLoginNetworking.registerGlobalReceiver(channelId) { _, handler, understood, buf, _, _ ->
            val decided = pending.remove(handler)
            if (!understood || accepts(handler, serverVersion, ConnectionVersions.read(buf))) decided?.complete(Unit)
        }
    }

    /**
     * 比對版本，不同時拒絕連線。
     *
     * @param handler 這條連線的登入處理器。
     * @param serverVersion 伺服器的完整版本。
     * @param clientVersion 用戶端回報的完整版本；讀不出時為 null。
     * @return 可以放行時為 true；拒絕時已斷線並回傳 false。
     */
    private fun accepts(handler: ServerLoginPacketListenerImpl, serverVersion: String, clientVersion: String?): Boolean {
        val refusal = ConnectionVersions.refusal(serverVersion, clientVersion) ?: return true
        logger.info(
            "Refused {}: MahjongCraft {} on the server, {} on the client",
            handler.userName,
            serverVersion,
            clientVersion ?: ConnectionVersions.UNREADABLE_VERSION,
        )
        handler.disconnect(refusal)
        return false
    }
}
