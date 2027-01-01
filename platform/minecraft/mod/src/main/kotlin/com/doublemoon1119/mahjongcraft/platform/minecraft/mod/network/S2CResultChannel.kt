package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network

import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ChannelDirection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ModPackets
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import kotlinx.serialization.KSerializer
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.server.level.ServerPlayer
import kotlin.uuid.toJavaUuid
import kotlin.uuid.toKotlinUuid

/**
 * 伺服器→客戶端的結果頻道：先寫固定長度的場次身分（載入代數 `long`、場次 `UUID`），再寫 [T] 的 JSON 字串。
 *
 * @param T 正文的線路 DTO 型別。
 * @param id 模組命名空間內的頻道名稱。
 * @property serializer 正文的序列化契約。
 * @property maxPayloadBytes 正文 JSON 的 UTF-8 位元組上限。
 */
class S2CResultChannel<T>(id: String, internal val serializer: KSerializer<T>, internal val maxPayloadBytes: Int) {
    /** 收送封包使用的頻道識別碼。 */
    val channelId: Identifier = resourceId(MinecraftModMetadata.MOD_ID, id).also { ModPackets.transport.declareChannel(it, ChannelDirection.TO_CLIENT) }

    /** 記錄丟棄的封包。 */
    internal val logger = mahjongCraftLogger(S2CResultChannel::class)

    /**
     * 編碼一份結果，確認正文與整個封包內容都在上限內。
     *
     * @param json 線路序列化設定。
     * @param key 結果所屬的場次身分。
     * @param value 正文。
     * @return 封包內容。超過任一上限時為 null。
     */
    fun encode(json: NetworkJson, key: ResultMatchKey, value: T): FriendlyByteBuf? = encodeResultFrame(key, json.encodeToString(serializer, value), maxPayloadBytes)

    /**
     * 傳送以 [encode] 編碼的內容。
     *
     * @param player 收件玩家。
     * @param payload 封包內容。只能傳送一次。
     */
    fun send(player: ServerPlayer, payload: FriendlyByteBuf) {
        ModPackets.transport.sendToPlayer(player, channelId, payload)
    }
}

/**
 * 編碼結果頻道的封包內容：場次身分在前，正文 JSON 在後。
 *
 * @param key 結果所屬的場次身分。
 * @param encoded 正文 JSON。
 * @param maxPayloadBytes 正文 JSON 的 UTF-8 位元組上限。
 * @return 封包內容。正文或整個封包超過上限時為 null。
 */
internal fun encodeResultFrame(key: ResultMatchKey, encoded: String, maxPayloadBytes: Int): FriendlyByteBuf? = boundedPayload(encoded, maxPayloadBytes) { buf ->
    buf.writeLong(key.loadGeneration)
    buf.writeUUID(key.matchId.toJavaUuid())
}

/**
 * 讀出結果頻道的場次身分與正文 JSON，不解碼正文。
 *
 * @param buf 封包內容。
 * @param maxPayloadBytes 正文 JSON 的 UTF-8 位元組上限。
 * @return 場次身分與正文。整個封包或正文超過上限、或正文後還有多餘位元組時為 null。
 * @throws RuntimeException 內容長度不足或字串前綴損壞時。
 */
internal fun readResultFrame(buf: FriendlyByteBuf, maxPayloadBytes: Int): Pair<ResultMatchKey, String>? {
    if (buf.readableBytes() > MAX_CUSTOM_PAYLOAD_BYTES) return null
    val key = ResultMatchKey(loadGeneration = buf.readLong(), matchId = buf.readUUID().toKotlinUuid())
    val raw = buf.readUtf(MAX_PAYLOAD_LENGTH)
    return (key to raw).takeIf { !buf.isReadable && raw.toByteArray(Charsets.UTF_8).size <= maxPayloadBytes }
}
