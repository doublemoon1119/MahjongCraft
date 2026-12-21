package com.doublemoon1119.mahjongcraft.platform.forge.loader

import com.doublemoon1119.mahjongcraft.platform.forge.client.loader.ForgeVersionRefusalScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.version.ConnectionVersions
import net.minecraft.resources.ResourceLocation
import net.minecraftforge.network.NetworkRegistry
import net.minecraftforge.network.event.EventNetworkChannel
import java.util.concurrent.ConcurrentHashMap
import java.util.function.Predicate

/**
 * 本 mod 在 Forge 建立的封包頻道。
 *
 * - 頻道的協定版本是本 mod 的版本，不含 `+` 之後的建置資訊。雙方都安裝本 mod 而版本不同時，Forge 在連線時拒絕。
 *   斷線畫面由 [ForgeVersionRefusalScreen] 從這條連線的頻道資料取出伺服器的版本，顯示雙方的版本。
 * - 頻道接受沒有安裝本 mod 的對方，因此未安裝本 mod 的玩家也能進入伺服器，只是收不到本 mod 的封包。
 */
internal object ForgeNetworkChannels {
    /** 頻道的協定版本，第一次建立頻道時讀取。 */
    private val protocolVersion: String by lazy { protocolVersion(ForgeLoaderPlatform.modVersion) }

    /** 已建立的頻道。 */
    private val channels = ConcurrentHashMap<ResourceLocation, EventNetworkChannel>()

    /**
     * 建立頻道。同一個頻道只建立一次。
     *
     * @param channelId 頻道識別碼。
     */
    fun declare(channelId: ResourceLocation) {
        channels.computeIfAbsent(channelId) { id ->
            NetworkRegistry.newEventChannel(
                id,
                { protocolVersion },
                acceptedRemoteVersions(protocolVersion),
                acceptedRemoteVersions(protocolVersion),
            )
        }
    }

    /**
     * 取得已建立的頻道。
     *
     * @param channelId 頻道識別碼。
     * @return 頻道。
     * @throws IllegalStateException 頻道尚未建立。
     */
    fun channel(channelId: ResourceLocation): EventNetworkChannel = checkNotNull(channels[channelId]) { "Channel $channelId is not declared" }

    /**
     * 由 mod 版本得到頻道的協定版本。
     *
     * @param modVersion 本 mod 的完整版本。
     * @return 不含建置資訊的版本。
     */
    internal fun protocolVersion(modVersion: String): String = ConnectionVersions.comparable(modVersion)

    /**
     * 頻道接受的對方協定版本：與自己相同，或對方沒有這個頻道（沒有安裝本 mod 或原版）。
     *
     * @param protocolVersion 自己的協定版本。
     * @return 判斷對方版本是否接受的條件。
     */
    internal fun acceptedRemoteVersions(protocolVersion: String): Predicate<String> = NetworkRegistry.acceptMissingOr(protocolVersion)
}
