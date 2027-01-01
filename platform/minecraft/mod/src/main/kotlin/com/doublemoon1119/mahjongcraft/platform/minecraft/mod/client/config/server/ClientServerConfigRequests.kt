package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.server

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ServerConfigRequest
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ServerConfigResponse
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ServerConfigSetting
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/**
 * 送出伺服器設定的要求並配對回覆。一次只有一筆要求在途，只在客戶端主執行緒呼叫。
 *
 * @property send 把要求送到伺服器。
 * @property now 取得當下真實時間的單調時間來源。
 */
internal class ClientServerConfigRequests(
    private val send: (ServerConfigRequest) -> Unit,
    private val now: () -> Duration,
) {
    /** 記錄要求送不出去的 logger。 */
    private val logger = mahjongCraftLogger(ClientServerConfigRequests::class)

    /** 等待回覆的要求識別碼與送出時間。沒有時為 null。 */
    private var pending: Pair<String, Duration>? = null

    /** 已經收到、還沒取走的回覆。 */
    private var received: ServerConfigResponse? = null

    /** 是否正在等待回覆。 */
    val isPending: Boolean
        get() = pending != null

    /**
     * 送出要求，取代先前還在等待的要求。
     *
     * @param baseline 修改時根據的值。只讀取時為空。
     * @param changes 要改的值。只讀取時為空。
     * @param confirmed 是否已確認後果。
     */
    fun request(
        baseline: Map<ServerConfigSetting, String> = emptyMap(),
        changes: Map<ServerConfigSetting, String> = emptyMap(),
        confirmed: Boolean = false,
    ) {
        val requestId = Uuid.random().toString()
        received = null
        pending = requestId to now()
        try {
            send(
                ServerConfigRequest(
                    requestId = requestId,
                    baseline = baseline.mapKeys { it.key.id },
                    changes = changes.mapKeys { it.key.id },
                    confirmed = confirmed,
                ),
            )
        } catch (exception: IllegalStateException) {
            logger.warn("Unable to send a server config request", exception)
            pending = requestId to now() - TIMEOUT
        }
    }

    /**
     * 收到伺服器的回覆。不是目前要求的回覆略過。
     *
     * @param response 已解碼的回覆。
     */
    fun receive(response: ServerConfigResponse) {
        if (response.requestId != pending?.first) return
        pending = null
        received = response
    }

    /**
     * 取走目前要求的結果。
     *
     * @return 收到的回覆或等待逾時。還在等待，或沒有要求時為 null。
     */
    fun takeReply(): ServerConfigReply? {
        received?.let {
            received = null
            return ServerConfigReply.Received(it)
        }
        val sentAt = pending?.second ?: return null
        if (now() - sentAt < TIMEOUT) return null
        pending = null
        return ServerConfigReply.Missing
    }

    /** 連線切換或關閉畫面時放棄等待中的要求。 */
    fun clear() {
        pending = null
        received = null
    }

    private companion object {
        /** 等待回覆的時間上限。 */
        val TIMEOUT: Duration = 10.seconds
    }
}
