package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.config

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.AppCoroutineScope
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ServerConfigRequest
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ServerConfigResponse
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ServerConfigResponseResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ServerConfigSetting
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.ClientRequestIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.WorldPacketHandlers
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.WorldReplyGate
import kotlinx.coroutines.launch
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer

/**
 * 處理設定畫面讀取與修改伺服器設定的要求。
 *
 * 收到要求與送出回覆時都檢查權限，沒有權限的玩家收不到任何設定。
 *
 * @property changes 讀取與修改設定。
 * @property scope 執行修改的協程作用域。
 * @property json 線路序列化設定。
 * @property replyGate 讓回覆只送給原要求的連線。
 */
internal class ServerConfigRequestService(
    private val changes: ServerConfigChangeService,
    private val scope: AppCoroutineScope,
    private val json: NetworkJson,
    private val replyGate: WorldReplyGate,
) {
    /**
     * 登記要求的處理。
     *
     * @param packets 這個存檔的客戶端→伺服器封包處理。
     */
    fun register(packets: WorldPacketHandlers) {
        packets.on(MahjongChannels.serverConfigRequest, ::receive)
    }

    /**
     * 處理一次要求。
     *
     * @param server 收到要求的伺服器。
     * @param player 要求的玩家。
     * @param request 要求。識別碼無效時不回覆。
     */
    private fun receive(server: MinecraftServer, player: ServerPlayer, request: ServerConfigRequest) {
        if (!ClientRequestIds.isValid(request.requestId)) return
        val accepted = when (val admission = admit(request, isPermitted = player.canManageServerConfig())) {
            is ServerConfigRequestAdmission.Replied -> return send(player, request, admission.result, admission.detail)
            is ServerConfigRequestAdmission.Change -> admission
        }
        val reply = replyGate.replyTo(player)
        val name = player.gameProfile.name
        scope.launch {
            val result = changes.change(server = server, requestedBy = name, baseline = accepted.baseline, changes = accepted.changes, confirmed = request.confirmed)
            reply.send { target -> send(target, request, result.responseResult(), (result as? ServerConfigChangeResult.Failed)?.message.orEmpty()) }
        }
    }

    /**
     * 決定一次要求是直接回覆還是修改設定。這裡不改變任何狀態。
     *
     * @param request 要求。
     * @param isPermitted 玩家目前是否可以調整設定。
     * @return 沒有權限、只讀取或內容無效時直接回覆；修改的每一項都必須附上修改時根據的值。
     */
    internal fun admit(request: ServerConfigRequest, isPermitted: Boolean): ServerConfigRequestAdmission {
        if (!isPermitted) return ServerConfigRequestAdmission.Replied(ServerConfigResponseResult.NO_PERMISSION)
        if (request.changes.isEmpty()) return ServerConfigRequestAdmission.Replied(ServerConfigResponseResult.ACCEPTED)
        // 根據的值原樣比對，不檢查是否可以輸入：設定檔可能列著伺服器不認識的規則。
        val baseline = request.baseline.entries.associate { (id, text) -> ServerConfigSetting.find(id) to text }
        val requested = parse(request.changes)
        return if (requested == null || !baseline.keys.containsAll(requested.keys)) {
            ServerConfigRequestAdmission.Replied(ServerConfigResponseResult.FAILED, "The request contains an unknown setting or value")
        } else {
            ServerConfigRequestAdmission.Change(baseline = baseline.filterKeys { it != null }.mapKeys { checkNotNull(it.key) }, changes = requested)
        }
    }

    /**
     * 讀取要求中的值。
     *
     * @param values 以設定識別碼為鍵的值。
     * @return 設定與標準的值。有不認識的設定或不接受的值時為 null。
     */
    private fun parse(values: Map<String, String>): Map<ServerConfigSetting, String>? = values.entries.associate { (id, text) ->
        val setting = ServerConfigSetting.find(id) ?: return null
        setting to (changes.parse(setting, text) ?: return null)
    }

    /**
     * 回覆處理結果與目前生效的設定。玩家沒有權限時只回覆沒有權限。
     *
     * @param player 要求的玩家。
     * @param request 要求。
     * @param result 處理結果。
     * @param detail 失敗的原因。
     */
    private fun send(player: ServerPlayer, request: ServerConfigRequest, result: ServerConfigResponseResult, detail: String = "") {
        val allowed = player.canManageServerConfig()
        MahjongChannels.serverConfigResponse.sendTo(
            player = player,
            json = json,
            value = ServerConfigResponse(
                requestId = request.requestId,
                result = if (allowed) result else ServerConfigResponseResult.NO_PERMISSION,
                values = if (allowed) ServerConfigSetting.valuesOf(changes.current).mapKeys { it.key.id } else emptyMap(),
                ruleModuleIds = if (allowed) changes.availableRuleModuleIds else emptyList(),
                detail = if (allowed) detail.take(MAX_DETAIL_LENGTH) else "",
            ),
        )
    }

    private companion object {
        /** 回覆中失敗原因的長度上限。 */
        const val MAX_DETAIL_LENGTH = 500
    }
}

/** 轉成回覆中的結果。 */
private fun ServerConfigChangeResult.responseResult(): ServerConfigResponseResult = when (this) {
    is ServerConfigChangeResult.Applied -> ServerConfigResponseResult.ACCEPTED
    ServerConfigChangeResult.Stale -> ServerConfigResponseResult.STALE
    ServerConfigChangeResult.FileChanged -> ServerConfigResponseResult.FILE_CHANGED
    is ServerConfigChangeResult.ConfirmationRequired -> ServerConfigResponseResult.CONFIRMATION_REQUIRED
    is ServerConfigChangeResult.Failed -> ServerConfigResponseResult.FAILED
}
