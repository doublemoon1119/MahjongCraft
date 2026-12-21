package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.version

import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component

/**
 * 連線時比對用戶端與伺服器的 MahjongCraft 版本。
 *
 * - 兩邊的版本去掉 `+` 之後的建置資訊後必須完全相同。
 * - 版本以 Minecraft 的字串格式傳送：位元組數加上 UTF-8 內容。寫入與讀取使用同一個上限：UTF-8 編碼後最多
 *   [MAX_VERSION_BYTES] 位元組。
 * - 讀不出版本的回覆視為版本不同。
 */
object ConnectionVersions {
    /** 傳送的版本字串以 UTF-8 編碼後最多的位元組數。 */
    const val MAX_VERSION_BYTES: Int = 64

    /** 讀不出用戶端版本時，拒絕訊息中顯示的版本。 */
    const val UNREADABLE_VERSION: String = "?"

    /** [MinecraftMessageKeys.VERSION_MISMATCH] 缺少翻譯時顯示的英文。 */
    private const val MISMATCH_FALLBACK: String = "This server needs MahjongCraft %s. You have %s."

    /**
     * 比對時使用的版本：去掉 `+` 之後的建置資訊。
     *
     * @param version 完整版本，例如 `0.4.0+1.21.1-fabric`。
     * @return 去掉建置資訊後的版本，例如 `0.4.0`。
     */
    fun comparable(version: String): String = version.substringBefore('+')

    /**
     * 判斷用戶端是否可以連線。
     *
     * @param serverVersion 伺服器的完整版本。
     * @param clientVersion 用戶端回報的完整版本；讀不出時為 null。
     * @return 可以連線時為 null；否則為顯示給玩家的拒絕訊息，含雙方的完整版本。
     */
    fun refusal(serverVersion: String, clientVersion: String?): Component? {
        if (clientVersion != null && comparable(clientVersion) == comparable(serverVersion)) return null
        return Component.translatableWithFallback(
            MinecraftMessageKeys.VERSION_MISMATCH,
            MISMATCH_FALLBACK,
            serverVersion,
            clientVersion ?: UNREADABLE_VERSION,
        )
    }

    /**
     * 寫入版本。
     *
     * @param buf 要寫入的緩衝區。
     * @param version 完整版本。
     * @throws IllegalArgumentException 版本編碼後超過 [MAX_VERSION_BYTES] 位元組。
     */
    fun write(buf: FriendlyByteBuf, version: String) {
        require(version.encodeToByteArray().size <= MAX_VERSION_BYTES) { "Version is longer than $MAX_VERSION_BYTES bytes: $version" }
        buf.writeUtf(version, MAX_VERSION_BYTES)
    }

    /**
     * 讀取版本。先檢查宣告的位元組數，再以嚴格的 UTF-8 解碼，不以替代字元掩蓋錯誤的位元組。
     *
     * @param buf 對方寫入的緩衝區。
     * @return 版本；內容不完整、超過位元組上限、不是有效的 UTF-8 或後面還有多餘的資料時為 null。
     */
    fun read(buf: FriendlyByteBuf): String? {
        val length = runCatching { buf.readVarInt() }.getOrNull() ?: return null
        if (length !in 0..MAX_VERSION_BYTES || length != buf.readableBytes()) return null
        val bytes = ByteArray(length).also { buf.readBytes(it) }
        return runCatching { bytes.decodeToString(throwOnInvalidSequence = true) }.getOrNull()
    }
}
