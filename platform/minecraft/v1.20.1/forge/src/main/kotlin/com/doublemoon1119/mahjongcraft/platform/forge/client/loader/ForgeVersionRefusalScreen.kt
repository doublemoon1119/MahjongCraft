package com.doublemoon1119.mahjongcraft.platform.forge.client.loader

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.version.ConnectionVersions
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraftforge.network.ConnectionData.ModMismatchData

/**
 * 登入因 MahjongCraft 版本不同而中斷時，決定要顯示的內容。
 *
 * - Forge 直接連線時沒有伺服器的模組資料，它的模組不符畫面在伺服器版本一欄可能是空白。伺服器的頻道版本仍在這條
 *   連線的頻道資料中，由呼叫端從連線讀出後傳入。
 * - 只有本 mod 的頻道不符時，改用本 mod 的訊息，寫出伺服器需要的版本與用戶端的版本。
 * - 還有其他 mod 不符時保留 Forge 的畫面，讓它列出所有不符的 mod，只把本 mod 那一列的伺服器版本補上。
 */
internal object ForgeVersionRefusalScreen {
    /**
     * 判斷只有本 mod 不符時要顯示的訊息。
     *
     * @param mismatch 這條連線的 Forge 模組不符資料；不是因模組不符斷線時為 null。
     * @param serverChannels 這條連線收到的伺服器頻道與版本；沒有時為空。
     * @param clientVersion 用戶端的完整版本。
     * @return 只有本 mod 的頻道不符且知道伺服器版本時，為本 mod 的拒絕訊息；其他情況為 null。
     */
    fun reason(mismatch: ModMismatchData?, serverChannels: Map<ResourceLocation, String>, clientVersion: String): Component? {
        if (mismatch == null || !mismatch.mismatchedDataFromServer()) return null
        val channels = mismatch.mismatchedModData().keys
        if (channels.isEmpty() || !channels.all(::isOwnChannel)) return null
        val serverVersion = ownServerVersion(channels, serverChannels) ?: return null
        return ConnectionVersions.refusal(serverVersion, clientVersion)
    }

    /**
     * 其他 mod 也不符時，在 Forge 的資料中補上本 mod 各頻道的伺服器版本，讓 Forge 的畫面不留空白。
     *
     * @param mismatch 這條連線的 Forge 模組不符資料；不是因模組不符斷線時為 null。
     * @param serverChannels 這條連線收到的伺服器頻道與版本；沒有時為空。
     * @return 補上版本後的資料；不需要補時為 null。
     */
    fun withServerVersions(mismatch: ModMismatchData?, serverChannels: Map<ResourceLocation, String>): ModMismatchData? {
        if (mismatch == null || !mismatch.mismatchedDataFromServer()) return null
        val mismatched = mismatch.mismatchedModData()
        val filled = mismatched.mapValues { (channel, version) ->
            if (isOwnChannel(channel) && version.isEmpty()) serverChannels[channel] ?: version else version
        }
        if (filled == mismatched) return null
        return ModMismatchData(filled, mismatch.presentModData(), mismatch.mismatchedDataFromServer())
    }

    /**
     * 判斷頻道是否屬於本 mod。
     *
     * @param channel 頻道識別碼。
     * @return 屬於本 mod 時為 true。
     */
    private fun isOwnChannel(channel: ResourceLocation): Boolean = channel.namespace == MinecraftModMetadata.MOD_ID

    /**
     * 從伺服器的頻道版本取出本 mod 的版本。本 mod 所有頻道的版本都相同。
     *
     * @param channels 不符的本 mod 頻道。
     * @param serverChannels 伺服器的頻道與版本。
     * @return 伺服器的版本；找不到時為 null。
     */
    private fun ownServerVersion(channels: Set<ResourceLocation>, serverChannels: Map<ResourceLocation, String>): String? = channels.firstNotNullOfOrNull { serverChannels[it]?.takeIf(String::isNotEmpty) }
}
