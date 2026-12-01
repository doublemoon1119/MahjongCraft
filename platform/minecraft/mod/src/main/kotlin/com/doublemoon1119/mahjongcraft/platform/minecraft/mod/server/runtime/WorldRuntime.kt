package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import net.minecraft.server.MinecraftServer
import java.util.concurrent.ConcurrentHashMap

/**
 * 一次開啟存檔的伺服器端執行環境。存檔包含它的所有維度。
 *
 * - 在伺服器建立維度之前建立，入口在執行時經由 [WorldRuntimeHolder] 取得它，再取用它的服務。
 * - 事件與封包的處理登記在這裡，不直接向載入器註冊。
 *
 * @property server 這次開啟的伺服器。
 * @property services 本體入口需要的伺服器端服務。
 * @property events 這個存檔的伺服器事件登記。
 * @property packets 這個存檔的客戶端→伺服器封包處理。
 */
@MahjongCraftInternalApi
class WorldRuntime(
    val server: MinecraftServer,
    val services: WorldEntryServices,
    val events: WorldServerEvents = WorldServerEvents(),
    val packets: WorldPacketHandlers = WorldPacketHandlers(),
) {
    /** 事件路由是否已經轉送過 started。只由 [WorldEventRouter] 設定。 */
    @Volatile
    internal var started: Boolean = false

    /** 事件路由是否已經轉送過 stopping。只由 [WorldEventRouter] 設定。 */
    @Volatile
    internal var stopping: Boolean = false

    /** 開發工具等附加的服務組。 */
    private val attachments = ConcurrentHashMap<WorldRuntimeAttachmentKey<*>, Any>()

    /**
     * 附加一組服務。同一個鍵只能附加一次。
     *
     * @param T 服務組型別。
     * @param key 服務組的鍵。
     * @param value 服務組。
     */
    fun <T : Any> attach(key: WorldRuntimeAttachmentKey<T>, value: T) {
        check(attachments.putIfAbsent(key, value) == null) { "$key is already attached to this world" }
    }

    /**
     * 取得附加的服務組。
     *
     * @param T 服務組型別。
     * @param key 服務組的鍵。
     * @return 附加的服務組；沒有附加時為 null。
     */
    fun <T : Any> attachment(key: WorldRuntimeAttachmentKey<T>): T? {
        @Suppress("UNCHECKED_CAST") // attach 以同一個鍵的型別放入。
        return attachments[key] as T?
    }
}
