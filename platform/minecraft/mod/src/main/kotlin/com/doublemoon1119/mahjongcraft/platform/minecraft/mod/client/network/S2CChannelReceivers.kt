package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.network

import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientModPackets
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MAX_PAYLOAD_LENGTH
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MAX_STRING_PREFIX_BYTES
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.RejectedReply
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.S2CChannel
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.executeForConnection
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientPacketListener

/**
 * 註冊客戶端接收器。同步讀取 buffer 後交回主執行緒，連線已切換時不套用舊回覆。
 *
 * @param json 線路序列化設定。
 * @param handler 主執行緒上的接收處理。
 */
fun <T> S2CChannel<T>.registerClientReceiver(json: NetworkJson, handler: (T) -> Unit) = registerReceiver(json = json, onRejected = null) { _, value -> handler(value) }

/**
 * 註冊客戶端接收器，處理時一併收到收包的連線。同步讀取 buffer 後交回主執行緒，只在收包的連線仍是目前的連線時處理。
 *
 * @param json 線路序列化設定。
 * @param handler 主執行緒上的接收處理，收到收包的連線與資料。
 */
fun <T> S2CChannel<T>.registerConnectionReceiver(json: NetworkJson, handler: (ClientPacketListener, T) -> Unit) = registerReceiver(json = json, onRejected = null, handler = handler)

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
internal fun <T> S2CChannel<T>.registerClientReceiver(json: NetworkJson, onRejected: ((reply: RejectedReply?) -> Unit)?, handler: (T) -> Unit) = registerReceiver(json = json, onRejected = onRejected) { _, value -> handler(value) }

/**
 * 註冊客戶端接收器，處理時一併收到收包的連線。丟棄規則同 `registerClientReceiver`。
 *
 * @param json 線路序列化設定。
 * @param onRejected 回覆被丟棄時，在主執行緒上的處理。
 * @param handler 主執行緒上的接收處理，收到收包的連線與資料。
 */
private fun <T> S2CChannel<T>.registerReceiver(json: NetworkJson, onRejected: ((reply: RejectedReply?) -> Unit)?, handler: (ClientPacketListener, T) -> Unit) {
    ClientModPackets.transport.registerClientReceiver(channelId) { connection, buf ->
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
