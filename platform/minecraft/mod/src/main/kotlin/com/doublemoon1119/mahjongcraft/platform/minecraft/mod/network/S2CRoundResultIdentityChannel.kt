package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network

import com.doublemoon1119.mahjongcraft.platform.minecraft.metadata.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ChannelDirection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ModPackets
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import io.netty.buffer.Unpooled
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientPacketListener
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.level.ServerPlayer
import kotlin.uuid.toJavaUuid
import kotlin.uuid.toKotlinUuid

/**
 * 伺服器→客戶端的局結算身分頻道：只有固定長度欄位（載入代數 `long`、場次 `UUID`、揭曉順序 `int`）。
 *
 * 同一條連線上緊接著送出局結算正文，客戶端把兩者配成一筆。
 *
 * @param id 模組命名空間內的頻道名稱。
 */
class S2CRoundResultIdentityChannel(id: String) {
    /** 收送封包使用的頻道識別碼。 */
    val channelId: ResourceLocation = resourceId(MinecraftModMetadata.MOD_ID, id).also { ModPackets.transport.declareChannel(it, ChannelDirection.TO_CLIENT) }

    /** 記錄丟棄的封包。 */
    private val logger = mahjongCraftLogger(S2CRoundResultIdentityChannel::class)

    /**
     * 編碼一筆局結算的身分。
     *
     * @param key 局結算的身分。
     * @return 封包內容。
     */
    fun encode(key: RoundResultKey): FriendlyByteBuf = encodeRoundResultIdentity(key)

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
     * 註冊客戶端接收器。同步讀取 buffer 後交回主執行緒，只在收包的連線仍是目前的連線時處理。格式不符的封包丟棄。
     *
     * @param handler 主執行緒上的接收處理，收到收包的連線與身分。
     */
    fun registerClientReceiver(handler: (ClientPacketListener, RoundResultKey) -> Unit) {
        ModPackets.clientTransport.registerClientReceiver(channelId) { connection, buf ->
            val key = try {
                readRoundResultIdentity(buf)
            } catch (error: RuntimeException) {
                // 長度不足時 Netty 丟出的是 RuntimeException。
                logger.debug("Dropped an unreadable message on {}", channelId, error)
                return@registerClientReceiver
            }
            if (key == null) {
                logger.debug("Dropped a malformed message on {}", channelId)
                return@registerClientReceiver
            }
            val client = Minecraft.getInstance()
            client.execute { if (client.connection === connection) handler(connection, key) }
        }
    }
}

/**
 * 編碼局結算身分頻道的封包內容。
 *
 * @param key 局結算的身分。
 * @return 封包內容。
 */
internal fun encodeRoundResultIdentity(key: RoundResultKey): FriendlyByteBuf = FriendlyByteBuf(Unpooled.buffer()).apply {
    writeLong(key.match.loadGeneration)
    writeUUID(key.match.matchId.toJavaUuid())
    writeInt(key.sequence)
}

/**
 * 讀出局結算身分。
 *
 * @param buf 封包內容。
 * @return 局結算身分。序號為負或後面還有多餘位元組時為 null。
 * @throws RuntimeException 內容長度不足時。
 */
internal fun readRoundResultIdentity(buf: FriendlyByteBuf): RoundResultKey? = RoundResultKey(
    match = ResultMatchKey(loadGeneration = buf.readLong(), matchId = buf.readUUID().toKotlinUuid()),
    sequence = buf.readInt(),
).takeIf { !buf.isReadable && it.sequence >= 0 }
