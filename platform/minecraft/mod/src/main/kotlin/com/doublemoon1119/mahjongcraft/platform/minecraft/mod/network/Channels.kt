package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network

import com.doublemoon1119.mahjongcraft.flow.network.dto.rule.internal.NetworkJson
import com.doublemoon1119.mahjongcraft.platform.minecraft.metadata.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ChannelDirection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ModPackets
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import io.netty.buffer.Unpooled
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.KSerializer
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientPacketListener
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.ServerGamePacketListenerImpl
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/** JSON 字串走 [FriendlyByteBuf] 內建的 varint 長度前綴字串編碼，上限字元數。 */
internal const val MAX_PAYLOAD_LENGTH = 1 shl 20

/** FriendlyByteBuf 字串 varint 長度前綴的最大位元組數。 */
private const val MAX_STRING_PREFIX_BYTES = 5

/** 未指定頻道位元組上限時，沿用 Minecraft 字串上限所允許的最大 UTF-8 位元組數。 */
private const val DEFAULT_MAX_PAYLOAD_BYTES = MAX_PAYLOAD_LENGTH * 3

/** 伺服器→客戶端自訂資料封包內容的位元組上限，各載入器在建構封包時檢查。 */
internal const val MAX_CUSTOM_PAYLOAD_BYTES = 1 shl 20

/**
 * 依序寫入固定欄位與 JSON 字串，確認字串與整個封包內容都在上限內。
 *
 * @param encoded JSON 字串。
 * @param maxPayloadBytes JSON 的 UTF-8 位元組上限。null 只檢查字串字元上限與封包上限。
 * @param writeHeader 寫在 JSON 之前的固定欄位。
 * @return 封包內容。超過任一上限時為 null。
 */
internal fun boundedPayload(encoded: String, maxPayloadBytes: Int?, writeHeader: (FriendlyByteBuf) -> Unit = {}): FriendlyByteBuf? {
    if (encoded.length > MAX_PAYLOAD_LENGTH) return null
    if (maxPayloadBytes != null && encoded.toByteArray(Charsets.UTF_8).size > maxPayloadBytes) return null
    val buf = FriendlyByteBuf(Unpooled.buffer())
    writeHeader(buf)
    buf.writeUtf(encoded, MAX_PAYLOAD_LENGTH)
    return buf.takeIf { it.readableBytes() <= MAX_CUSTOM_PAYLOAD_BYTES }
}

/**
 * 以相容的字元與位元組上限安全解碼一份 C2S payload。
 * 無效內容直接拒絕。取消例外與致命錯誤維持外傳。UTF-8 讀取沿用原生字串的替換字元語意。
 *
 * @param T 解碼後的線路 DTO 型別。
 * @param buf 僅在接收回呼期間有效的封包 buffer。
 * @param json 線路序列化設定。
 * @param serializer 要求的 DTO 契約。
 * @param maxPayloadBytes 頻道明確指定的 JSON UTF-8 位元組上限。null 使用既有字串上限。
 * @return 成功解碼的結果。拒絕時為 null。結果本身可以合法攜帶 null DTO。
 */
internal fun <T> decodeC2SPayload(
    buf: FriendlyByteBuf,
    json: NetworkJson,
    serializer: KSerializer<T>,
    maxPayloadBytes: Int?,
): Result<T>? {
    val characterLimit = maxPayloadBytes ?: MAX_PAYLOAD_LENGTH
    val byteLimit = maxPayloadBytes ?: DEFAULT_MAX_PAYLOAD_BYTES
    val readableLimit = (byteLimit.toLong() + MAX_STRING_PREFIX_BYTES).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    if (buf.readableBytes() > readableLimit) return null
    return try {
        val encodedLength = buf.readVarInt()
        if (encodedLength < 0 || encodedLength > byteLimit || encodedLength > buf.readableBytes()) return null
        val raw = buf.toString(buf.readerIndex(), encodedLength, Charsets.UTF_8)
        buf.readerIndex(buf.readerIndex() + encodedLength)
        if (buf.isReadable || raw.length > characterLimit || raw.toByteArray(Charsets.UTF_8).size > byteLimit) return null
        Result.success(json.decodeFromString(serializer, raw))
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
}

/**
 * 解碼一份 C2S payload，只有完整通過驗證後才呼叫排程函式。
 *
 * @param T 解碼後的線路 DTO 型別。
 * @param buf 僅在接收回呼期間有效的封包 buffer。
 * @param json 線路序列化設定。
 * @param serializer 要求的 DTO 契約。
 * @param maxPayloadBytes 頻道明確指定的 JSON UTF-8 位元組上限。null 使用既有字串上限。
 * @param dispatch 驗證成功後負責排入伺服器主執行緒的函式。
 * @return 是否已將解碼結果交給排程函式。
 */
internal fun <T> decodeAndDispatchC2S(
    buf: FriendlyByteBuf,
    json: NetworkJson,
    serializer: KSerializer<T>,
    maxPayloadBytes: Int?,
    dispatch: (T) -> Unit,
): Boolean {
    val decoded = decodeC2SPayload(buf, json, serializer, maxPayloadBytes) ?: return false
    dispatch(decoded.getOrThrow())
    return true
}

/**
 * 在反序列化前驗證有界字串，拒絕過大、損壞或帶有額外內容的封包。
 *
 * @param buf 僅在接收回呼期間有效的封包 buffer。
 * @param json 線路序列化設定。
 * @param serializer 要求的 DTO 契約。
 * @param maxPayloadBytes JSON 的 UTF-8 位元組上限。
 * @param T 解碼後的線路 DTO 型別。
 * @return 完整且合法的 DTO。拒絕時為 null。
 */
internal fun <T> decodeBoundedPayload(
    buf: FriendlyByteBuf,
    json: NetworkJson,
    serializer: KSerializer<T>,
    maxPayloadBytes: Int,
): T? = decodeC2SPayload(buf, json, serializer, maxPayloadBytes)?.getOrNull()

/**
 * 伺服器→客戶端頻道：把 [T] 序列化成 JSON 字串，透過 [FriendlyByteBuf] 送給單一玩家。
 *
 * @param T 傳送的線路 DTO 型別。
 * @param id 模組命名空間內的頻道名稱。
 * @property serializer 線路資料的序列化契約。
 * @property maxPayloadBytes JSON UTF-8 位元組上限。null 保持既有頻道行為。
 */
class S2CChannel<T>(id: String, private val serializer: KSerializer<T>, private val maxPayloadBytes: Int? = null) {
    /** 收送封包使用的頻道識別碼。 */
    val channelId: ResourceLocation = resourceId(MinecraftModMetadata.MOD_ID, id).also { ModPackets.transport.declareChannel(it, ChannelDirection.TO_CLIENT) }

    /** 記錄丟棄過大或無法解碼的回應的 logger。 */
    private val logger = mahjongCraftLogger(S2CChannel::class)

    /** 這個頻道是否已以警告記錄過丟棄過大的回應。之後改用 debug，避免洗版。 */
    private val oversizedWarned = AtomicBoolean(false)

    /**
     * 編碼並傳送一份符合頻道限制的回應。
     *
     * @param player 回應的連線玩家。
     * @param json 線路序列化設定。
     * @param value 要傳送的線路資料。
     */
    fun sendTo(player: ServerPlayer, json: NetworkJson, value: T) {
        val buf = FriendlyByteBuf(Unpooled.buffer())
        val encoded = json.encodeToString(serializer, value)
        require(maxPayloadBytes == null || encoded.toByteArray(Charsets.UTF_8).size <= maxPayloadBytes) { "Channel response exceeds its payload limit" }
        buf.writeUtf(encoded, MAX_PAYLOAD_LENGTH)
        ModPackets.transport.sendToPlayer(player, channelId, buf)
    }

    /**
     * 編碼一份資料，確認符合頻道上限與封包上限，供呼叫端在同一段工作中與其他封包一起排出。
     *
     * @param json 線路序列化設定。
     * @param value 要傳送的線路資料。
     * @return 封包內容。超過任一上限時為 null。
     */
    fun encode(json: NetworkJson, value: T): FriendlyByteBuf? = boundedPayload(json.encodeToString(serializer, value), maxPayloadBytes)

    /**
     * 傳送以 [encode] 編碼的內容。
     *
     * @param player 收件玩家。
     * @param payload 封包內容。只能傳送一次。
     */
    fun send(player: ServerPlayer, payload: FriendlyByteBuf) {
        ModPackets.transport.sendToPlayer(player, channelId, payload)
    }

    /**
     * 註冊客戶端接收器。同步讀取 buffer 後交回主執行緒，連線已切換時不套用舊回覆。
     *
     * @param json 線路序列化設定。
     * @param handler 主執行緒上的接收處理。
     */
    fun registerClientReceiver(json: NetworkJson, handler: (T) -> Unit) = registerReceiver(json = json, onRejected = null) { _, value -> handler(value) }

    /**
     * 註冊客戶端接收器，處理時一併收到收包的連線。同步讀取 buffer 後交回主執行緒，只在收包的連線仍是目前的連線時處理。
     *
     * @param json 線路序列化設定。
     * @param handler 主執行緒上的接收處理，收到收包的連線與資料。
     */
    fun registerConnectionReceiver(json: NetworkJson, handler: (ClientPacketListener, T) -> Unit) = registerReceiver(json = json, onRejected = null, handler = handler)

    /**
     * 註冊客戶端接收器。同步讀取 buffer 後交回主執行緒，連線已切換時不套用舊回覆。
     *
     * 回覆過大、封包字串讀不出來或無法解碼時：
     * - 有 [onRejected] 時記錄警告並在主執行緒上呼叫它，附上從原始 JSON 讀出的最上層欄位，讓等待那一筆回覆的畫面
     *   立刻得知。讀不出欄位時（例如回覆大到沒有讀取、封包字串本身損壞，或內容不是 JSON 物件）傳入 null，由接收端決定
     *   如何處理。
     * - 沒有 [onRejected] 時，過大的回覆只記錄診斷，讀取與解碼失敗照常拋出。
     *
     * @param json 線路序列化設定。
     * @param onRejected 回覆被丟棄時，在主執行緒上的處理。參數是回覆的最上層欄位，讀不出來時為 null。
     * @param handler 主執行緒上的接收處理。
     */
    internal fun registerClientReceiver(json: NetworkJson, onRejected: ((reply: RejectedReply?) -> Unit)?, handler: (T) -> Unit) = registerReceiver(json = json, onRejected = onRejected) { _, value -> handler(value) }

    /**
     * 註冊客戶端接收器，處理時一併收到收包的連線。丟棄規則同 [registerClientReceiver]。
     *
     * @param json 線路序列化設定。
     * @param onRejected 回覆被丟棄時，在主執行緒上的處理。
     * @param handler 主執行緒上的接收處理，收到收包的連線與資料。
     */
    private fun registerReceiver(json: NetworkJson, onRejected: ((reply: RejectedReply?) -> Unit)?, handler: (ClientPacketListener, T) -> Unit) {
        ModPackets.clientTransport.registerClientReceiver(channelId) { connection, buf ->
            val client = Minecraft.getInstance()

            /** 在主執行緒上執行收包連線的工作，連線已切換時丟棄。 */
            fun onCurrentConnection(work: () -> Unit) = executeForConnection(connection = connection, execute = client::execute, currentConnection = { client.connection }, work = work)

            /** 在主執行緒上通知丟棄。連線已切換時不通知。 */
            fun reject(reply: RejectedReply?) {
                if (onRejected != null) onCurrentConnection { onRejected(reply) }
            }
            if (maxPayloadBytes != null && buf.readableBytes() > maxPayloadBytes + MAX_STRING_PREFIX_BYTES) {
                reportOversized(buf.readableBytes(), maxPayloadBytes)
                reject(null)
                return@registerClientReceiver
            }
            val raw = try {
                buf.readUtf(MAX_PAYLOAD_LENGTH)
            } catch (error: RuntimeException) {
                // 長度前綴與實際內容不符或編碼錯誤時，Netty 與 Minecraft 丟出的都是 RuntimeException。
                if (onRejected == null) throw error
                logger.warn("Dropped a message on {} whose string could not be read", channelId, error)
                reject(null)
                return@registerClientReceiver
            }
            if (maxPayloadBytes != null) {
                val rawBytes = raw.toByteArray(Charsets.UTF_8).size
                if (rawBytes > maxPayloadBytes) {
                    reportOversized(rawBytes, maxPayloadBytes)
                    reject(RejectedReply.parse(raw = raw, format = json))
                    return@registerClientReceiver
                }
            }
            onCurrentConnection {
                val value = try {
                    json.decodeFromString(serializer, raw)
                } catch (error: IllegalArgumentException) {
                    // kotlinx.serialization 的解碼失敗與 DTO 的建構檢查都是 IllegalArgumentException。
                    if (onRejected == null) throw error
                    logger.warn("Dropped a message on {} that could not be decoded", channelId, error)
                    onRejected(RejectedReply.parse(raw = raw, format = json))
                    return@onCurrentConnection
                }
                handler(connection, value)
            }
        }
    }

    /**
     * 記錄過大回應的診斷。每個頻道第一次以警告記錄，之後改用 debug。
     *
     * @param bytes 被拒絕內容的位元組數。
     * @param limit 頻道允許的最大位元組數。
     */
    private fun reportOversized(bytes: Int, limit: Int) {
        if (oversizedWarned.compareAndSet(false, true)) {
            logger.warn("Dropped an oversized message on {}: {} bytes exceeds the limit of {} bytes; later drops on this channel are logged at debug level", channelId, bytes, limit)
        } else {
            logger.debug("Dropped an oversized message on {}: {} bytes exceeds the limit of {} bytes", channelId, bytes, limit)
        }
    }
}

/**
 * 客戶端→伺服器頻道。
 *
 * - [registerServerReceiver] 的接收回呼依載入器在網路執行緒或伺服器主執行緒執行。
 * - 封包緩衝區在回呼結束後可能被釋放，必須同步讀完。
 * - 解碼後的資料交由伺服器主執行緒上的處理函式接收。
 * - 玩家身分一律取自收件的連線處理器，不信任封包內容宣稱的身分。
 * - 每個頻道都必須宣告 [rateLimit]，依收件連線計數，超過限制的要求在解碼前就被丟棄。
 *
 * @param T 傳送的線路 DTO 型別。
 * @param id 模組命名空間內的頻道名稱。
 * @property serializer 線路資料的序列化契約。
 * @param rateLimit 每條連線要求的頻率限制。
 * @property maxPayloadBytes 解碼前的 JSON UTF-8 位元組上限。null 時使用既有的字串字元上限，以及它最多三倍的 UTF-8 位元組限制。
 */
class C2SChannel<T>(
    id: String,
    private val serializer: KSerializer<T>,
    rateLimit: C2SRateLimit,
    private val maxPayloadBytes: Int? = null,
) {
    /** 各頻道拒絕無法解碼的要求時使用的 debug 診斷，不在一般日誌中逐筆警告。 */
    private val logger = mahjongCraftLogger(C2SChannel::class)

    /** 收送封包使用的頻道識別碼。 */
    val channelId: ResourceLocation = resourceId(MinecraftModMetadata.MOD_ID, id).also { ModPackets.transport.declareChannel(it, ChannelDirection.TO_SERVER) }

    /** 依 `rateLimit` 判斷要求是否接受。由接收端自行准入時為 null。 */
    private val limiter: ConnectionRequestRateLimiter? = (rateLimit as? C2SRateLimit.PerPlayer)?.let(::ConnectionRequestRateLimiter)

    /**
     * 從客戶端傳送一份符合頻道限制的要求。
     *
     * @param json 線路序列化設定。
     * @param value 要傳送的線路資料。
     */
    fun sendToServer(json: NetworkJson, value: T) {
        val buf = FriendlyByteBuf(Unpooled.buffer())
        val encoded = json.encodeToString(serializer, value)
        require(maxPayloadBytes == null || encoded.toByteArray(Charsets.UTF_8).size <= maxPayloadBytes) { "Channel request exceeds its payload limit" }
        buf.writeUtf(encoded, MAX_PAYLOAD_LENGTH)
        ModPackets.clientTransport.sendToServer(channelId, buf)
    }

    /**
     * 註冊伺服器接收器。
     *
     * - 收到封包時先記下收件連線當下的玩家 UUID（同一條連線上重生時不變），再以 [admit] 決定是否收：不收時直接丟棄，
     *   不計入頻率限制也不解碼。
     * - 收的封包依收件連線計數頻率限制，再驗證容量與完整內容，最後把 [admit] 回傳的處理排入主執行緒。
     * - 無效封包直接丟棄，不呼叫處理、不回覆或主動斷線。取消例外與致命錯誤外傳。
     *
     * @param json 線路序列化設定。
     * @param admit 收到封包時（依載入器在網路執行緒或主執行緒）呼叫，傳入伺服器、收件的連線處理器與收件時的玩家 UUID；回傳主執行緒上
     *   處理解碼後資料的函式，不收時回傳 null。只能讀取可跨執行緒讀的狀態，不讀玩家表。
     */
    fun registerServerReceiver(json: NetworkJson, admit: (MinecraftServer, ServerGamePacketListenerImpl, UUID) -> ((T) -> Unit)?) {
        ModPackets.transport.registerServerReceiver(channelId) { server, listener, buf ->
            val playerId = listener.player.uuid
            val handle = admit(server, listener, playerId) ?: return@registerServerReceiver
            val admission = limiter?.tryAcquire(listener)
            if (admission is RequestQuotaResult.Dropped) {
                if (admission.shouldLog) logger.debug("Dropped requests over the rate limit on {} from {}", channelId, playerId)
                return@registerServerReceiver
            }
            val accepted = decodeAndDispatchC2S(buf, json, serializer, maxPayloadBytes) { decoded ->
                server.execute { handle(decoded) }
            }
            if (!accepted) {
                logger.debug("Rejected malformed request on {}", channelId)
            }
        }
    }
}
