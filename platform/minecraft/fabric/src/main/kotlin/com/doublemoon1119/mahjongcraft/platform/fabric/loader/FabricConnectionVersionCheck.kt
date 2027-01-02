package com.doublemoon1119.mahjongcraft.platform.fabric.loader

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.version.ConnectionVersions
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import io.netty.buffer.Unpooled
import net.fabricmc.fabric.api.networking.v1.ServerLoginConnectionEvents
import net.fabricmc.fabric.api.networking.v1.ServerLoginNetworking
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.server.network.ServerLoginPacketListenerImpl
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.CompletableFuture

/**
 * 伺服器在登入時以 Fabric API 的登入查詢比對 MahjongCraft 版本，版本不同就拒絕連線。
 *
 * - 登入查詢開始時送出伺服器的版本，並讓登入等到這條連線判斷完成。Fabric 收到回覆時會先移除查詢再呼叫收件處理，
 *   不等待的話，伺服器可能在判斷完成前就讓玩家進入。
 * - 用戶端回覆後比對；版本相同時放行。版本不同時把雙方版本寫進伺服器記錄，這條連線的等待永遠不完成，伺服器即使在
 *   斷線前已開始處理這次登入，也不會讓玩家進入。
 * - 拒絕時先送出 [farewellChannelId] 查詢，收到它的回覆才以登入處理器斷線。登入查詢會同時送出好幾個，例如 Fabric API
 *   自己的。立刻斷線的話，用戶端回覆其他查詢時會寫入已關閉的連線，這個錯誤蓋掉拒絕的訊息，玩家只看到連線錯誤。
 *   用戶端當下回覆的查詢依序送回，所以收到這一則的回覆時，先前這類查詢都已回覆完；用戶端不認得這個查詢也照樣回覆。
 * - 已知限制：其他 mod 延後回覆自己的查詢，晚於這一則時，玩家仍可能只看到連線錯誤。拒絕照樣有效，伺服器記錄也寫有
 *   雙方版本。
 * - 進行中的查詢與拒絕以登入處理器為鍵保存，連線結束時移除。保存的傳送器會參照處理器，不能只靠弱鍵回收。
 * - 對方不認得這個查詢（沒有安裝本 mod）時照常登入。對方一直不回覆時，由原版的登入逾時處理。
 */
object FabricConnectionVersionCheck {
    /** 登入查詢的頻道。 */
    val channelId: Identifier = resourceId(MinecraftModMetadata.MOD_ID, "version_check")

    /** 拒絕後最後一則登入查詢的頻道；用戶端不必處理它。 */
    val farewellChannelId: Identifier = resourceId(MinecraftModMetadata.MOD_ID, "version_refused")

    /** 記錄拒絕的連線。 */
    private val logger = mahjongCraftLogger(FabricConnectionVersionCheck::class)

    /** 已送出查詢、還沒放行的連線。 */
    private val pending: MutableMap<ServerLoginPacketListenerImpl, PendingCheck> = Collections.synchronizedMap(WeakHashMap())

    /** 已決定拒絕、等著用戶端回覆最後一則查詢的連線，以及拒絕的訊息。 */
    private val refused: MutableMap<ServerLoginPacketListenerImpl, Component> = Collections.synchronizedMap(WeakHashMap())

    /**
     * 登記登入查詢與回覆的處理。
     *
     * @param serverVersion 伺服器的完整版本。
     */
    fun register(serverVersion: String) {
        ServerLoginConnectionEvents.QUERY_START.register { handler, _, sender, synchronizer ->
            val decided = CompletableFuture<Unit>()
            // 回覆的處理拿到的傳送器在各 Fabric API 版本的型別不同，因此沿用查詢開始時這一個。
            pending[handler] = PendingCheck(decided) { sender.sendPacket(farewellChannelId, FriendlyByteBuf(Unpooled.EMPTY_BUFFER)) }
            synchronizer.waitFor(decided)
            sender.sendPacket(channelId, FriendlyByteBuf(Unpooled.buffer()).also { ConnectionVersions.write(it, serverVersion) })
        }
        ServerLoginNetworking.registerGlobalReceiver(channelId) { _, handler, understood, buf, _, _ ->
            val check = pending.remove(handler)
            val refusal = if (understood) refusal(handler, serverVersion, ConnectionVersions.read(buf)) else null
            if (refusal == null) {
                check?.decided?.complete(Unit)
            } else {
                refused[handler] = refusal
                check?.sendFarewell?.invoke()
            }
        }
        ServerLoginNetworking.registerGlobalReceiver(farewellChannelId) { _, handler, _, _, _, _ ->
            refused.remove(handler)?.let(handler::disconnect)
        }
        ServerLoginConnectionEvents.DISCONNECT.register { handler, _ ->
            pending.remove(handler)
            refused.remove(handler)
        }
    }

    /**
     * 比對版本，不同時記錄拒絕。
     *
     * @param handler 這條連線的登入處理器。
     * @param serverVersion 伺服器的完整版本。
     * @param clientVersion 用戶端回報的完整版本；讀不出時為 null。
     * @return 可以放行時為 null；否則為拒絕的訊息。
     */
    private fun refusal(handler: ServerLoginPacketListenerImpl, serverVersion: String, clientVersion: String?): Component? {
        val refusal = ConnectionVersions.refusal(serverVersion, clientVersion) ?: return null
        logger.info(
            "Refused {}: MahjongCraft {} on the server, {} on the client",
            handler.userName,
            serverVersion,
            clientVersion ?: ConnectionVersions.UNREADABLE_VERSION,
        )
        return refusal
    }
}

/**
 * 一條連線的版本查詢。
 *
 * @property decided 放行時完成的等待。
 * @property sendFarewell 送出拒絕後最後一則查詢。
 */
private class PendingCheck(val decided: CompletableFuture<Unit>, val sendFarewell: () -> Unit)
