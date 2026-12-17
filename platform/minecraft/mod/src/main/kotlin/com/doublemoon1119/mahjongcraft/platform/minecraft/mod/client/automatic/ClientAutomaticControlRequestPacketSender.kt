package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.automatic

import com.doublemoon1119.mahjongcraft.flow.client.automatic.ClientAutomaticControlRequestSender
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.AutomaticControlResyncRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.AutomaticControlUpdateRequest
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.format.protocol.message.toDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.network.sendToServer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels

/**
 * 使用客戶端網路傳送本局自動操作的更新與重新同步請求。送不出去時記錄後丟出原本的例外。
 *
 * @property json 請求封包使用的序列化設定。
 */
class ClientAutomaticControlRequestPacketSender(
    private val json: NetworkJson,
) : ClientAutomaticControlRequestSender {
    /** 記錄送不出去的請求。 */
    private val logger = mahjongCraftLogger(ClientAutomaticControlRequestPacketSender::class)

    /** 將 [request] 編碼並送往伺服器。 */
    override fun send(request: AutomaticControlUpdateRequest) {
        try {
            MahjongChannels.automaticControlUpdate.sendToServer(json, request.toDto())
        } catch (exception: RuntimeException) {
            logger.warn(
                "Automatic control update could not be sent: requestId={}, gameId={}, expectedRevision={}",
                request.requestId,
                request.gameId,
                request.expectedRevision,
                exception,
            )
            throw exception
        }
    }

    /** 送出重新同步自動操作狀態的要求。 */
    override fun requestResync(request: AutomaticControlResyncRequest) {
        try {
            MahjongChannels.requestAutomaticControlSnapshot.sendToServer(json, request.toDto())
        } catch (exception: RuntimeException) {
            logger.warn("Automatic control resync could not be requested: requestId={}", request.requestId, exception)
            throw exception
        }
    }
}
